package nl.agroqirax.top2000.ui.player

import androidx.annotation.OptIn
import androidx.compose.runtime.rememberUpdatedState
import android.content.Context
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.activity.compose.LocalActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import nl.agroqirax.top2000.ui.components.isTv
import androidx.media3.ui.compose.PlayerSurface
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import nl.agroqirax.top2000.AppContainer
import nl.agroqirax.top2000.R
import nl.agroqirax.top2000.container
import nl.agroqirax.top2000.core.live.LiveDelay
import nl.agroqirax.top2000.data.live.PlaybackStatus
import nl.agroqirax.top2000.data.prefs.VideoQuality
import nl.agroqirax.top2000.playback.HANDOVER_SETTLE_MS
import nl.agroqirax.top2000.playback.HANDOVER_TIMEOUT_MS
import nl.agroqirax.top2000.playback.LiveJoin
import nl.agroqirax.top2000.playback.PlayerVolume
import nl.agroqirax.top2000.playback.awaitPlaying

/**
 * Visual radio in the player and living-room mode: NPO Radio 2's studio cameras with the radio sound.
 * Fetched only when someone taps Watch, and never played in the background: leaving the player
 * or the app switches to the audio stream. It takes audio focus, so the audio stream pauses.
 *
 * Switching between the two doesn't drop the sound: the video starts muted, without the audio focus,
 * and only takes the sound over (pausing the audio stream) once it plays; switching back, the
 * video's sound carries on out of sight until the audio stream plays (see [switchToAudio]).
 *
 * NPO offers 480p to 1080p. The player picks the smallest that still fills the frame on screen
 * (so a phone gets 720p, a TV 1080p), then steps down if the connection can't keep up; the
 * data saver setting caps it at 480p.
 *
 * Changing that setting while it plays works the same way: the new quality connects muted, and then
 * takes over (see [changeQuality]).
 *
 * It plays the same moment of the broadcast as the audio stream (see [LiveJoin]), so switching
 * between them carries on where the other was, and the lyrics don't skip.
 *
 * Play/pause pauses the video rather than closing it, so playing again goes on with the video. Like
 * the audio stream, once it has fallen behind (paused, a stall, a phone call) it jumps to where the
 * broadcast is now when it plays again.
 */
@Stable
@OptIn(UnstableApi::class)
class VisualRadioPlayer(
    private val context: Context,
    private val container: AppContainer,
    private val scope: CoroutineScope,
) {
    enum class Status { OFF, LOADING, PLAYING, PAUSED, FAILED }

    private val tv = context.isTv()

    var status by mutableStateOf(Status.OFF)
        private set

    var player by mutableStateOf<ExoPlayer?>(null)
        private set

    private var job: Job? = null

    /** The video has the sound and the audio focus, rather than playing muted until it's ready. */
    private var hasSound = false

    /** A video being switched away from, still heard until the audio stream plays. */
    private var leaving: ExoPlayer? = null
    private var leavingJob: Job? = null
    private var join: LiveJoin? = null
    private var volume: PlayerVolume? = null
    private var tracks: DefaultTrackSelector? = null

    /** A change of quality on its way (see [changeQuality]). */
    private var switching: Job? = null

    /** The frame's size in pixels, once laid out. */
    private var viewport: Pair<Int, Int>? = null
    private var quality = VideoQuality.AUTO

    init {
        scope.launch {
            container.settings.settings.map { it.videoQuality }.distinctUntilChanged().collect {
                quality = it
                changeQuality()
            }
        }
        scope.launch {
            // The audio stream started while the video was paused (from the notification, say):
            // the listener chose audio, so the video closes.
            container.nowPlaying.playback.collect { if (it == PlaybackStatus.PLAYING && status == Status.PAUSED) stop() }
        }
    }

    private val listener = object : Player.Listener {
        override fun onRenderedFirstFrame() {
            if (status == Status.LOADING) status = Status.PLAYING
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            container.nowPlaying.videoPlaying.value = isPlaying
            val p = player
            if (isPlaying && p != null) {
                if (!hasSound) takeSound(p)
                // Playing again by itself: a call ended, or a stall cleared.
                join?.takeIf { it.stale }?.rejoin()
            }
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            // Paused by something else: another app took the audio focus, or the headphones came
            // out. If it was our own audio stream, the collector in init closes the video next.
            if (!playWhenReady && active) markPaused()
        }

        override fun onPlayerError(error: PlaybackException) {
            val p = player
            if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW && p != null) {
                // Paused (or stalled) for so long that NPO no longer has that part of the stream:
                // joins where the broadcast is now (see LiveJoin).
                p.prepare()
                return
            }
            release()
            status = Status.FAILED
            scope.launch { container.liveStreams.invalidate() }
        }
    }

    /** Playing, or about to. */
    val active: Boolean get() = status == Status.LOADING || status == Status.PLAYING

    /** Watching: [active] or paused. The player shows the video rather than the cover. */
    val on: Boolean get() = active || status == Status.PAUSED

    fun start() {
        if (status == Status.PAUSED) return resume()
        if (active) return
        status = Status.LOADING
        hasSound = false
        job = scope.launch {
            val url = runCatching { container.liveStreams.videoUrl() }.getOrNull()
            if (url == null) {
                status = Status.FAILED
                return@launch
            }
            quality = container.settings.settings.first().videoQuality
            use(connect(url))
        }
    }

    /**
     * Applies [quality]. Changing it on a playing video makes the player drop what it buffered: a
     * stutter and a silence. So then a second one connects muted and takes over once it plays; if
     * it can't, the playing one is changed after all.
     */
    private fun changeQuality() {
        switching?.cancel()
        if (status != Status.PLAYING || !hasSound) return applyLimits()
        switching = scope.launch {
            var next: Connection? = null
            var tookOver = false
            try {
                next = container.liveStreams.videoUrl()?.let(::connect)
                if (next != null && withTimeoutOrNull(HANDOVER_TIMEOUT_MS) { next.exo.awaitPlaying() } == true) {
                    delay(HANDOVER_SETTLE_MS)
                    val old = player
                    old?.removeListener(listener)
                    tookOver = true
                    use(next)
                    takeSound(next.exo)
                    old?.release()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("VisualRadio", "Changing the quality failed", e)
            } finally {
                if (!tookOver) {
                    next?.exo?.release()
                    applyLimits()
                }
            }
        }
    }

    /** Makes [c] the video that's shown and controlled. */
    private fun use(c: Connection) {
        player = c.exo
        join = c.join
        volume = c.volume
        tracks = c.tracks
        // The frame may have been laid out, or grown, since it was made.
        applyLimits()
        c.exo.addListener(listener)
    }

    /** Play/pause while [on]. */
    fun toggle() {
        if (active) pause() else start()
    }

    fun pause() {
        if (!active) return
        // Still muted: what's heard is the audio stream, so that pauses too.
        if (!hasSound && container.nowPlaying.playback.value != PlaybackStatus.STOPPED) container.player.stop()
        player?.pause()
        markPaused()
    }

    private fun markPaused() {
        switching?.cancel()
        status = Status.PAUSED
    }

    private fun resume() {
        val p = player ?: return start()
        join?.takeIf { it.stale }?.rejoin()
        status = Status.PLAYING
        p.play()
    }

    fun stop() {
        release()
        status = Status.OFF
        // The next time starts from the frame it's shown in then.
        viewport = null
    }

    /**
     * Closes the video and, if it was playing, switches to the audio stream with [playAudio]. The
     * video's sound carries on, out of sight, until the audio stream plays (at most
     * [HANDOVER_TIMEOUT_MS]), so there's no silence while that connects. Both play the same moment
     * of the broadcast (see [LiveJoin]), so the sound carries on where it was.
     */
    fun switchToAudio(playAudio: () -> Unit) {
        val p = player
        if (!active) return stop()
        if (p == null || !hasSound) {
            // Not heard yet: the audio stream still plays (or never did).
            stop()
            playAudio()
            return
        }
        finishLeaving()
        p.removeListener(listener)
        // Not paused when the audio stream takes the audio focus.
        p.setAudioAttributes(attributes, false)
        leaving = p
        // Off the screen, but not released: release() leaves it alone once it's no longer [player].
        player = null
        stop()
        leavingJob = scope.launch {
            try {
                withTimeoutOrNull(HANDOVER_TIMEOUT_MS) {
                    container.nowPlaying.playback.first { it == PlaybackStatus.PLAYING }
                }
            } finally {
                finishLeaving()
            }
        }
        playAudio()
    }

    /** Stops everything, also a video still heard after [switchToAudio]. */
    fun close() {
        stop()
        finishLeaving()
    }

    /** Unmutes the video and takes the audio focus, which pauses the audio stream. */
    private fun takeSound(p: ExoPlayer) {
        hasSound = true
        // Switched back to the video before the audio stream took over: this has the sound now.
        finishLeaving()
        volume?.on = true
        p.setAudioAttributes(attributes, true)
    }

    private fun finishLeaving() {
        val p = leaving ?: return
        leaving = null
        leavingJob?.cancel()
        leavingJob = null
        p.release()
        container.nowPlaying.videoPlaying.value = player?.isPlaying == true
    }

    /**
     * The video's frame was laid out at this size: pick the quality to match. It only grows while
     * the video plays: a quality change makes the player drop what it buffered (a stutter and a
     * moment of silence), and the frame shrinks and grows again whenever the full-screen lyrics
     * open and close (the compact player's frame is small).
     *
     * Not on a TV: there a frame of a few hundred pixels is still large on the wall (and the TV
     * scales the box's picture up further), and data is rarely metered. The selector keeps to its
     * default, the screen's size, as the connection allows.
     */
    fun setViewport(width: Int, height: Int) {
        if (width <= 0 || height <= 0 || tv) return
        val grown = viewport?.let { (w, h) -> maxOf(w, width) to maxOf(h, height) } ?: (width to height)
        if (viewport == grown) return
        viewport = grown
        applyLimits()
    }

    private fun applyLimits() {
        tracks?.let(::applyLimits)
    }

    private fun applyLimits(t: DefaultTrackSelector) {
        t.setParameters(
            t.buildUponParameters().apply {
                viewport?.let { (w, h) -> setViewportSize(w, h, false) }
                setMaxVideoSize(Int.MAX_VALUE, quality.maxHeight)
            },
        )
    }

    private fun release() {
        job?.cancel()
        job = null
        switching?.cancel()
        switching = null
        if (player != null) {
            container.nowPlaying.videoPlaying.value = false
        }
        player?.release()
        player = null
        join = null
        volume = null
        tracks = null
    }

    /** One connection to the stream: its player with what steers it. */
    private class Connection(val exo: ExoPlayer, val join: LiveJoin, val volume: PlayerVolume, val tracks: DefaultTrackSelector)

    /** Starts playing [url], muted and without the audio focus until [takeSound]. */
    private fun connect(url: String): Connection {
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(AppContainer.USER_AGENT)
            .setAllowCrossProtocolRedirects(true)
        // Until the frame is laid out, the selector falls back to the screen's size.
        val selector = DefaultTrackSelector(context)
        applyLimits(selector)
        val exo = ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(container.adMute.listenTo(http, LiveDelay.VIDEO_LATE_MS)))
            .setTrackSelector(selector)
            .setAudioAttributes(attributes, false)
            .setHandleAudioBecomingNoisy(true)
            .build()
        val volume = PlayerVolume(exo, scope, container.adMute, LiveDelay.VIDEO_LATE_MS)
        val join = LiveJoin(exo, LiveDelay.VIDEO_LATE_MS)
        exo.setMediaItem(
            MediaItem.Builder().setUri(url).setMimeType(MimeTypes.APPLICATION_M3U8).setLiveConfiguration(LiveJoin.configuration(LiveDelay.VIDEO_LATE_MS)).build(),
        )
        exo.prepare()
        exo.play()
        return Connection(exo, join, volume, selector)
    }

    private companion object {
        val attributes: AudioAttributes =
            AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build()
    }
}

/** Keeps the visual radio playing while the screen is recreated, e.g. on rotation. */
class VisualRadioViewModel(context: Context, container: AppContainer) : ViewModel() {
    val video = VisualRadioPlayer(context, container, viewModelScope)

    override fun onCleared() = video.close()
}

/**
 * The visual radio player, kept across rotations. When the app is left (paused) or this leaves
 * the screen for good while it plays, [onHandOver] runs first (to switch to the audio stream:
 * that can only reliably start while the app is still on screen), then the video closes, its sound
 * carrying on until the audio stream plays. A rotation doesn't count as leaving: the video just
 * carries on.
 */
@Composable
fun rememberVisualRadio(onHandOver: () -> Unit): VisualRadioPlayer {
    val context = LocalContext.current.applicationContext
    val activity = LocalActivity.current
    val video = viewModel { VisualRadioViewModel(context, context.container) }.video
    val handOver by rememberUpdatedState(onHandOver)
    fun leave() {
        if (activity?.isChangingConfigurations == true) return
        video.switchToAudio { handOver() }
    }
    DisposableEffect(video) { onDispose { leave() } }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { if (video.on) leave() }
    return video
}

/**
 * The video in a 16:9 frame, with a loading indicator until the first frame and a message on
 * failure. Without [surface] the frame stays empty: the full-screen lyrics over it show the video,
 * which can only be drawn in one place at a time.
 */
@Composable
@OptIn(UnstableApi::class)
fun VisualRadioFrame(video: VisualRadioPlayer, modifier: Modifier = Modifier, surface: Boolean = true, corner: Dp = 24.dp) {
    Box(
        modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .onSizeChanged { if (surface) video.setViewport(it.width, it.height) }
            .clip(RoundedCornerShape(corner))
            .background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        // A TextureView, unlike a SurfaceView, follows the rounded clip and the page as it scrolls.
        if (surface) video.player?.let { PlayerSurface(it, Modifier.fillMaxSize(), surfaceType = SURFACE_TYPE_TEXTURE_VIEW) }
        when (video.status) {
            VisualRadioPlayer.Status.LOADING -> LoadingIndicator(color = Color.White)
            VisualRadioPlayer.Status.FAILED -> Text(
                stringResource(R.string.visual_radio_unavailable),
                color = Color.White,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(24.dp),
            )
            else -> Unit
        }
    }
}
