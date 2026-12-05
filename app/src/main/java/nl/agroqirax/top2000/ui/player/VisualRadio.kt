package nl.agroqirax.top2000.ui.player

import androidx.compose.runtime.rememberUpdatedState
import android.content.Context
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
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.ui.compose.PlayerSurface
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import nl.agroqirax.top2000.AppContainer
import nl.agroqirax.top2000.R
import nl.agroqirax.top2000.container

/**
 * Visual radio in the player and living-room mode: NPO Radio 2's studio cameras with the radio sound.
 * Fetched only when someone taps Watch, and never played in the background: closing the player or
 * leaving the app switches to the audio stream. It takes audio focus, so the audio stream pauses.
 */
@Stable
class VisualRadioPlayer(
    private val context: Context,
    private val container: AppContainer,
    private val scope: CoroutineScope,
) {
    enum class Status { OFF, LOADING, PLAYING, FAILED }

    var status by mutableStateOf(Status.OFF)
        private set

    var player by mutableStateOf<ExoPlayer?>(null)
        private set

    private var job: Job? = null

    private val listener = object : Player.Listener {
        override fun onRenderedFirstFrame() {
            status = Status.PLAYING
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            // Something else (most likely our own audio stream, from the mini player) took the
            // audio focus: close the video.
            if (!playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS) stop()
        }

        override fun onPlayerError(error: PlaybackException) {
            release()
            status = Status.FAILED
            scope.launch { container.visualRadio.invalidate() }
        }
    }

    val active: Boolean get() = status == Status.LOADING || status == Status.PLAYING

    fun start() {
        if (active) return
        status = Status.LOADING
        job = scope.launch {
            val url = runCatching { container.visualRadio.streamUrl() }.getOrNull()
            if (url == null) {
                status = Status.FAILED
                return@launch
            }
            val p = build()
            player = p
            p.setMediaItem(MediaItem.Builder().setUri(url).setMimeType(MimeTypes.APPLICATION_M3U8).build())
            p.prepare()
            p.play()
        }
    }

    fun stop() {
        release()
        status = Status.OFF
    }

    private fun release() {
        job?.cancel()
        job = null
        player?.release()
        player = null
    }

    private fun build(): ExoPlayer {
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(AppContainer.USER_AGENT)
            .setAllowCrossProtocolRedirects(true)
        // 720p is plenty for a studio camera seen across the room, and saves data.
        val tracks = DefaultTrackSelector(context).apply {
            setParameters(buildUponParameters().setMaxVideoSize(1280, 720))
        }
        return ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(http))
            .setTrackSelector(tracks)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
            .also { it.addListener(listener) }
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
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { if (video.active) leave() }
    return video
}

/** The video in a 16:9 frame, with a loading indicator until the first frame and a message on failure. */
@Composable
fun VisualRadioFrame(video: VisualRadioPlayer, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(24.dp))
            .background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        // A TextureView, unlike a SurfaceView, follows the rounded clip and the player's animations.
        video.player?.let { PlayerSurface(it, Modifier.fillMaxSize(), surfaceType = SURFACE_TYPE_TEXTURE_VIEW) }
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
