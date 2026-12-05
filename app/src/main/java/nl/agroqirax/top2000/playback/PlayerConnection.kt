package nl.agroqirax.top2000.playback

import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.delay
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
    private companion object {
        /** A widget click runs in a broadcast receiver, which has about 10 s in total. */
        const val START_TIMEOUT_MS = 8_000L
        const val FOREGROUND_SETTLE_MS = 500L
    }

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

    /**
     * For widget clicks: connects, toggles and lets go, all before returning.
     *
     * When starting, the connection is held until the stream really plays. This controller may be
     * the service's only client, and Media3 moves the service to the foreground only once the
     * player is playing. Letting go before that unbinds the service, and Android destroys it, and
     * the stream with it.
     */
    suspend fun toggleAndRelease() = withContext(Dispatchers.Main) {
        // A MediaController may only be used on the thread it was built for (here the main one);
        // Glance runs action callbacks on a background thread, where every call threw.
        val f = MediaController.Builder(context, SessionToken(context, ComponentName(context, PlaybackService::class.java))).buildAsync()
        try {
            val controller = suspendCancellableCoroutine { cont ->
                f.addListener({ runCatching(f::get).fold(cont::resume) { cont.resumeWithException(it) } }, ContextCompat.getMainExecutor(context))
            }
            if (controller.playWhenReady) {
                controller.pause()
                return@withContext
            }
            controller.play()
            withTimeoutOrNull(START_TIMEOUT_MS) { awaitPlaying(controller) }
            // isPlaying is reported just before Media3 posts the notification and goes foreground.
            delay(FOREGROUND_SETTLE_MS)
        } finally {
            MediaController.releaseFuture(f)
        }
    }

    /** Returns once [controller] plays, or fails to (an error or a stop also count as done). */
    private suspend fun awaitPlaying(controller: MediaController) = suspendCancellableCoroutine { cont ->
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                val done = player.isPlaying || player.playerError != null || !player.playWhenReady
                if (done && cont.isActive) {
                    player.removeListener(this)
                    cont.resume(Unit)
                }
            }
        }
        if (controller.isPlaying) {
            cont.resume(Unit)
        } else {
            controller.addListener(listener)
            cont.invokeOnCancellation { ContextCompat.getMainExecutor(context).execute { controller.removeListener(listener) } }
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
