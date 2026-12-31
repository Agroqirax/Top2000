package nl.agroqirax.top2000.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.suspendCancellableCoroutine
import nl.agroqirax.top2000.core.live.LiveDelay
import kotlin.coroutines.resume

/**
 * Keeps a player of NPO's live HLS (the audio or the visual radio) [LiveDelay.PLAYER_MS] behind
 * the stream's timestamps, less [lateMs] (how much later that stream's sound is than the audio
 * stream's: [LiveDelay.VIDEO_LATE_MS] for the visual radio), so both play the same moment of the broadcast and switching between
 * them carries on where the other was.
 *
 * Media3 joins a live stream at the start of the segment that holds its target offset: up to a
 * segment further back (7.68 s for the audio, 5.76 s for the video), which it then makes up only
 * slowly by playing a little faster. So once the stream's times are known after (re)connecting,
 * this seeks to the exact moment, and [rejoin] does the same after a pause or a stall.
 *
 * [player] must be the ExoPlayer itself, not a wrapper that changes positions or commands.
 */
@OptIn(UnstableApi::class)
class LiveJoin(private val player: Player, lateMs: Long = 0) {
    private val targetMs = LiveDelay.PLAYER_MS - lateMs
    private val window = Timeline.Window()
    private var joinPending = true

    init {
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_IDLE) joinPending = true
            }

            override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                if (joinPending && rejoin()) joinPending = false
            }
        })
    }

    /** How far (ms) behind its place it plays (or would play on); null before the stream's times are known. */
    fun lagMs(): Long? = player.currentLiveOffset.takeIf { it != C.TIME_UNSET }?.minus(targetMs)

    /** Fallen too far behind to make up by playing faster: paused, a stall, a call. */
    val stale: Boolean get() = (lagMs() ?: 0) > LiveDelay.REJOIN_AFTER_MS

    /** Seeks to the moment it should play now; false while the stream's times aren't known. */
    fun rejoin(): Boolean {
        val timeline = player.currentTimeline
        if (timeline.isEmpty) return false
        timeline.getWindow(player.currentMediaItemIndex, window)
        val start = window.windowStartTimeMs
        val length = window.durationMs
        if (!window.isLive() || start == C.TIME_UNSET || length == C.TIME_UNSET) return false
        // Media3 measures live offsets against this same clock (streams without their own).
        val target = System.currentTimeMillis() - targetMs - start
        player.seekTo(target.coerceIn(0, length))
        return true
    }

    companion object {
        /**
         * For a live HLS media item: hold the same delay as [LiveJoin] whatever the playlist suggests, and
         * after a stall catch up to it rather than settle for a longer delay.
         */
        fun configuration(lateMs: Long = 0): MediaItem.LiveConfiguration = MediaItem.LiveConfiguration.Builder()
            .setTargetOffsetMs(LiveDelay.PLAYER_MS - lateMs)
            .setMinOffsetMs(LiveDelay.PLAYER_MS - lateMs)
            .setMaxOffsetMs(LiveDelay.PLAYER_MS - lateMs)
            .build()
    }
}

/**
 * For a player that connects muted while another one is still heard: true once it plays, false when
 * it fails to.
 */
suspend fun Player.awaitPlaying(): Boolean {
    if (isPlaying) return true
    return suspendCancellableCoroutine { cont ->
        addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) finish(true)
            }

            override fun onPlayerError(error: PlaybackException) = finish(false)

            private fun finish(plays: Boolean) {
                removeListener(this)
                if (cont.isActive) cont.resume(plays)
            }
        })
    }
}

/** How long a player connecting muted gets to play before it's given up on. */
const val HANDOVER_TIMEOUT_MS = 15_000L

/** Between a muted player playing and taking over the sound: its audio output needs a moment to start. */
const val HANDOVER_SETTLE_MS = 300L
