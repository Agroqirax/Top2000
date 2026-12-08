package nl.agroqirax.top2000.ui.player

import androidx.annotation.OptIn
import androidx.compose.runtime.rememberUpdatedState
import android.content.Context
import android.os.SystemClock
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
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.ui.compose.PlayerSurface
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import nl.agroqirax.top2000.AppContainer
import nl.agroqirax.top2000.R
import nl.agroqirax.top2000.container
import nl.agroqirax.top2000.data.live.PlaybackStatus
import nl.agroqirax.top2000.data.prefs.VideoQuality
import kotlin.math.abs

/**
 * Visual radio in the player and living-room mode: NPO Radio 2's studio cameras with the radio sound.
 * Fetched only when someone taps Watch, and never played in the background: closing the player or
 * leaving the app switches to the audio stream. It takes audio focus, so the audio stream pauses.
 *
 * NPO offers 480p to 1080p. The player picks the smallest that still fills the frame on screen
 * (so a phone gets 720p, a TV 1080p), then steps down if the connection can't keep up; the
 * data saver setting caps it at 480p.
 *
 * While it plays it tells [nl.agroqirax.top2000.data.live.NowPlayingRepository.videoLatency] how
 * far behind the broadcast the picture is (NPO's playlist stamps each segment with the broadcast
 * time), so the lyrics can follow along.
 *
 * Play/pause pauses the video rather than closing it, so playing again goes on with the video. Like
 * the audio stream, once it has fallen [STALE_AFTER_MS] behind (paused, a stall, a phone call) it
 * jumps back to live when it plays again.
 */
@Stable
@OptIn(UnstableApi::class)
class VisualRadioPlayer(
    private val context: Context,
    private val container: AppContainer,
    private val scope: CoroutineScope,
) {
    enum class Status { OFF, LOADING, PLAYING, PAUSED, FAILED }

    var status by mutableStateOf(Status.OFF)
        private set

    var player by mutableStateOf<ExoPlayer?>(null)
        private set

    private var job: Job? = null
    private var latencyJob: Job? = null
    private val window = Timeline.Window()
    private var tracks: DefaultTrackSelector? = null

    /** The frame's size in pixels, once laid out. */
    private var viewport: Pair<Int, Int>? = null
    private var quality = VideoQuality.AUTO
    private var pausedAt = 0L

    /**
     * The live offset (how far the picture is behind the broadcast) just after joining live; how
     * much it has grown since is how far the video fell behind. Unset until it first plays.
     */
    private var joinedOffset = C.TIME_UNSET

    init {
        scope.launch {
            container.settings.settings.map { it.videoQuality }.distinctUntilChanged().collect {
                quality = it
                applyLimits()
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
            latencyJob?.cancel()
            latencyJob = null
            val p = player
            if (isPlaying && p != null) {
                // Playing again by itself: a call ended, or a stall cleared.
                if ((behindMs(p) ?: 0) > STALE_AFTER_MS) rejoin(p)
                // Re-measured now and then: the player drifts a little to keep its distance to live.
                latencyJob = scope.launch {
                    while (true) {
                        measureLatency()
                        delay(LATENCY_INTERVAL_MS)
                    }
                }
            } else {
                container.nowPlaying.videoLatency.value = null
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
                // Paused (or stalled) for so long that NPO no longer has that part of the stream.
                rejoin(p)
                p.prepare()
                return
            }
            release()
            status = Status.FAILED
            scope.launch { container.visualRadio.invalidate() }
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
        job = scope.launch {
            val url = runCatching { container.visualRadio.streamUrl() }.getOrNull()
            if (url == null) {
                status = Status.FAILED
                return@launch
            }
            quality = container.settings.settings.first().videoQuality
            val p = build()
            player = p
            p.setMediaItem(MediaItem.Builder().setUri(url).setMimeType(MimeTypes.APPLICATION_M3U8).build())
            p.prepare()
            p.play()
        }
    }

    /** Play/pause while [on]. */
    fun toggle() {
        if (active) pause() else start()
    }

    fun pause() {
        if (!active) return
        player?.pause()
        markPaused()
    }

    private fun markPaused() {
        status = Status.PAUSED
        pausedAt = SystemClock.elapsedRealtime()
    }

    private fun resume() {
        val p = player ?: return start()
        val behind = behindMs(p) ?: (SystemClock.elapsedRealtime() - pausedAt)
        if (behind > STALE_AFTER_MS) rejoin(p)
        status = Status.PLAYING
        p.play()
    }

    /** How far the video fell behind since joining live; null when the stream gives no live offset. */
    private fun behindMs(p: Player): Long? {
        val offset = p.currentLiveOffset
        if (offset == C.TIME_UNSET || joinedOffset == C.TIME_UNSET) return null
        return offset - joinedOffset
    }

    /** Back to live; the offset there is measured again with the latency. */
    private fun rejoin(p: Player) {
        joinedOffset = C.TIME_UNSET
        p.seekToDefaultPosition()
    }

    fun stop() {
        release()
        status = Status.OFF
        // The next time starts from the frame it's shown in then.
        viewport = null
    }

    /**
     * The video's frame was laid out at this size: pick the quality to match. It only grows while
     * the video plays: a quality change makes the player drop what it buffered (a stutter and a
     * moment of silence), and the frame shrinks and grows again whenever the player's tabs open
     * and close (the compact player's frame is small).
     */
    fun setViewport(width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        val grown = viewport?.let { (w, h) -> maxOf(w, width) to maxOf(h, height) } ?: (width to height)
        if (viewport == grown) return
        viewport = grown
        applyLimits()
    }

    private fun applyLimits() {
        val t = tracks ?: return
        t.setParameters(
            t.buildUponParameters().apply {
                viewport?.let { (w, h) -> setViewportSize(w, h, false) }
                setMaxVideoSize(Int.MAX_VALUE, quality.maxHeight)
            },
        )
    }

    /** Wall-clock time minus the broadcast time on screen; skipped when the stream has no timestamps. */
    private fun measureLatency() {
        val p = player ?: return
        if (joinedOffset == C.TIME_UNSET) joinedOffset = p.currentLiveOffset
        val timeline = p.currentTimeline
        if (timeline.isEmpty) return
        timeline.getWindow(p.currentMediaItemIndex, window)
        if (window.windowStartTimeMs == C.TIME_UNSET) return
        val latency = System.currentTimeMillis() - (window.windowStartTimeMs + p.currentPosition)
        val last = container.nowPlaying.videoLatency.value
        if (last == null || abs(last - latency) >= LATENCY_JITTER_MS) container.nowPlaying.videoLatency.value = latency
    }

    private fun release() {
        job?.cancel()
        job = null
        latencyJob?.cancel()
        latencyJob = null
        container.nowPlaying.videoLatency.value = null
        player?.release()
        player = null
        tracks = null
        joinedOffset = C.TIME_UNSET
    }

    private fun build(): ExoPlayer {
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(AppContainer.USER_AGENT)
            .setAllowCrossProtocolRedirects(true)
        // Until the frame is laid out, the selector falls back to the screen's size.
        val selector = DefaultTrackSelector(context)
        tracks = selector
        applyLimits()
        return ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(http))
            .setTrackSelector(selector)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
            .also { it.addListener(listener) }
    }

    private companion object {
        const val LATENCY_INTERVAL_MS = 5_000L

        /** Fallen further behind than this, playing again jumps back to live (as the audio stream does). */
        const val STALE_AFTER_MS = 10_000L

        /** Smaller changes are measuring noise: not worth moving the lyrics for. */
        const val LATENCY_JITTER_MS = 200L
    }
}

/** Keeps the visual radio playing while the screen is recreated, e.g. on rotation. */
class VisualRadioViewModel(context: Context, container: AppContainer) : ViewModel() {
    val video = VisualRadioPlayer(context, container, viewModelScope)

    override fun onCleared() = video.stop()
}

/**
 * The visual radio player, kept across rotations. When the app is left (paused) or this leaves
 * the screen for good while it plays, [onHandOver] runs first (to switch to the audio stream:
 * that can only reliably start while the app is still on screen), then the video stops. A
 * rotation doesn't count as leaving: the video just carries on.
 */
@Composable
fun rememberVisualRadio(onHandOver: () -> Unit): VisualRadioPlayer {
    val context = LocalContext.current.applicationContext
    val activity = LocalActivity.current
    val video = viewModel { VisualRadioViewModel(context, context.container) }.video
    val handOver by rememberUpdatedState(onHandOver)
    fun leave() {
        if (activity?.isChangingConfigurations == true) return
        if (video.active) handOver()
        video.stop()
    }
    DisposableEffect(video) { onDispose { leave() } }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { if (video.on) leave() }
    return video
}

private val DRAWN_ELSEWHERE = setOf(VisualRadioPlayer.Status.PLAYING, VisualRadioPlayer.Status.PAUSED)

/**
 * The video in a 16:9 frame, with a loading indicator until the first frame and a message on
 * failure. Without [surface] the frame stays empty: the phone player draws the video itself, over
 * its two frames (big and compact), so it can move between them without a moment of black.
 */
@Composable
@OptIn(UnstableApi::class)
fun VisualRadioFrame(video: VisualRadioPlayer, modifier: Modifier = Modifier, surface: Boolean = true) {
    Box(
        modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .onSizeChanged { if (surface) video.setViewport(it.width, it.height) }
            .clip(RoundedCornerShape(24.dp))
            // Drawn elsewhere while playing: see-through, so the moving video leaves no black box
            // behind but whatever the frame sits on. Black for the spinner and the error message.
            .background(if (!surface && video.status in DRAWN_ELSEWHERE) Color.Transparent else Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        // A TextureView, unlike a SurfaceView, follows the rounded clip and the player's animations.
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
