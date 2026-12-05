package nl.agroqirax.top2000.ui.song

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import kotlinx.coroutines.delay
import nl.agroqirax.top2000.AppContainer
import nl.agroqirax.top2000.R
import nl.agroqirax.top2000.ui.components.AppIcon

/**
 * Plays a song's 30-second preview (an mp3 on NPO's or Spotify's servers), apart from the live
 * stream. It takes audio focus, so a playing stream pauses; it never runs in the background.
 */
@Stable
class PreviewPlayer(private val context: Context) {
    private var exo: ExoPlayer? = null

    /** Playing or about to (buffering). */
    var playing by mutableStateOf(false)
        private set

    /** 0..1 through the clip. */
    var progress by mutableFloatStateOf(0f)
        private set

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            playing = player.playWhenReady && player.playbackState != Player.STATE_ENDED && player.playbackState != Player.STATE_IDLE
            if (player.playbackState == Player.STATE_ENDED) progress = 0f
        }

        override fun onPlayerError(error: PlaybackException) {
            Toast.makeText(context, R.string.preview_failed, Toast.LENGTH_SHORT).show()
        }
    }

    fun toggle(url: String) {
        val player = exo ?: build().also { exo = it }
        if (playing) {
            player.pause()
            return
        }
        val sameClip = player.currentMediaItem?.localConfiguration?.uri?.toString() == url
        if (!sameClip || player.playbackState == Player.STATE_IDLE || player.playbackState == Player.STATE_ENDED) {
            player.setMediaItem(MediaItem.fromUri(url))
            player.prepare()
        }
        player.play()
    }

    fun pause() {
        exo?.pause()
    }

    fun release() {
        exo?.release()
        exo = null
        playing = false
        progress = 0f
    }

    /** Reads the position while playing; the clip is short, so 10 updates a second is plenty. */
    suspend fun trackProgress() {
        while (true) {
            exo?.let { p ->
                val duration = p.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: CLIP_MS
                progress = (p.currentPosition.toFloat() / duration).coerceIn(0f, 1f)
            }
            delay(100)
        }
    }

    private fun build(): ExoPlayer {
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(AppContainer.USER_AGENT)
            .setAllowCrossProtocolRedirects(true)
        return ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(http))
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
            .also { it.addListener(listener) }
    }

    private companion object {
        const val CLIP_MS = 30_000L
    }
}

/** A preview player tied to the screen: paused when the app leaves the foreground, released with the screen. */
@Composable
fun rememberPreviewPlayer(): PreviewPlayer {
    val context = LocalContext.current.applicationContext
    val preview = remember { PreviewPlayer(context) }
    DisposableEffect(preview) { onDispose { preview.release() } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { preview.pause() }
    if (preview.playing) LaunchedEffect(preview) { preview.trackProgress() }
    return preview
}

/** Round play/pause button with a ring that fills over the 30 seconds. */
@Composable
fun PreviewButton(preview: PreviewPlayer, url: String, modifier: Modifier = Modifier) {
    Box(modifier, contentAlignment = Alignment.Center) {
        if (preview.playing || preview.progress > 0f) {
            CircularProgressIndicator(
                progress = { preview.progress },
                modifier = Modifier.size(60.dp),
                strokeWidth = 3.dp,
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            )
        }
        FilledIconButton(onClick = { preview.toggle(url) }, shape = CircleShape, modifier = Modifier.size(52.dp)) {
            AppIcon(
                if (preview.playing) R.drawable.ic_pause else R.drawable.ic_play,
                stringResource(if (preview.playing) R.string.preview_pause else R.string.preview_play),
            )
        }
    }
}
