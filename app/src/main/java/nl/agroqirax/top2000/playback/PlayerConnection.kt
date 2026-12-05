package nl.agroqirax.top2000.playback

import android.content.ComponentName
import android.content.Context
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** App-side remote control for [PlaybackService]; state comes from NowPlayingRepository. */
class PlayerConnection(private val context: Context) {
    private var future: ListenableFuture<MediaController>? = null

    fun connect() {
        if (future == null) {
            future = MediaController.Builder(context, SessionToken(context, ComponentName(context, PlaybackService::class.java)))
                .buildAsync()
        }
    }

    fun disconnect() {
        future?.let(MediaController::releaseFuture)
        future = null
    }

    /** For widget clicks: connects, toggles and lets go, all before returning. */
    suspend fun toggleAndRelease() {
        val f = MediaController.Builder(context, SessionToken(context, ComponentName(context, PlaybackService::class.java))).buildAsync()
        try {
            val controller = suspendCancellableCoroutine { cont ->
                f.addListener({ runCatching(f::get).fold(cont::resume) { cont.resumeWithException(it) } }, ContextCompat.getMainExecutor(context))
            }
            if (controller.playWhenReady) controller.pause() else controller.play()
        } finally {
            MediaController.releaseFuture(f)
        }
    }

    fun toggle() = withController { c ->
        if (c.playWhenReady) c.pause() else c.play()
    }

    fun play() = withController { it.play() }

    fun stop() = withController { it.pause() }

    private fun withController(block: (Player) -> Unit) {
        connect()
        val f = future ?: return
        f.addListener(
            {
                try {
                    block(f.get())
                } catch (e: Exception) {
                    Log.w("PlayerConnection", "Controller unavailable", e)
                }
            },
            ContextCompat.getMainExecutor(context),
        )
    }
}
