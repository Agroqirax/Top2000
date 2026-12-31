package nl.agroqirax.top2000.core.live

/**
 * How far the app runs behind the broadcast: one fixed delay for everything live.
 *
 * The audio and the visual radio are both NPO's HLS streams. The audio player holds [PLAYER_MS]
 * behind its stream's timestamps, and the video player [VIDEO_LATE_MS] less, as the sound in that
 * stream is that much later at the same timestamp. So both play the same moment, and what
 * the listener hears is always [LISTENER_MS] behind NPO's own clock, whether they listen, watch,
 * switch between the two, pause, or neither plays: the song on screen, its progress, the lyrics and
 * the New Year countdown all follow that clock and carry on regardless.
 *
 * The delay is long on purpose. It gives the players a buffer of 15 s or more against dropouts, and
 * NPO's miniplayer, which lists a new song 0–35 s after it starts (its answers are cached for 30 s),
 * has usually caught up by the time the listener hears the song start.
 */
object LiveDelay {
    /**
     * The streams' timestamps (EXT-X-PROGRAM-DATE-TIME) run this far behind NPO's clock (the times
     * in the miniplayer, the news at the hour). Measured 2026-12-08: the HLS audio matched the
     * Icecast stream's live edge 0.25 s after its timestamps, and that edge is 4.3 s behind the
     * studio (the 15:00 news).
     */
    const val STAMPS_BEHIND_NPO_MS = 4_000L

    /**
     * The players' target live offset: wall-clock time minus the timestamp of what plays. NPO's
     * segments are 7.68 s (audio) and 5.76 s (video) and appear ~2 s after their end, so about
     * 16 s or more stays buffered.
     */
    const val PLAYER_MS = 26_000L

    /**
     * How much later the visual radio's sound is than the audio stream's at the same timestamp.
     * NPO's doing, and it may change with their encoder: measured 2026-12-31 by matching the sound
     * of both, 1.14 s at eight moments over 3.5 hours.
     */
    const val VIDEO_LATE_MS = 1_140L

    /** What the listener hears is this far behind NPO's clock. */
    const val LISTENER_MS = STAMPS_BEHIND_NPO_MS + PLAYER_MS

    /**
     * A player that has fallen further than this behind [PLAYER_MS] (paused, a stall, a call) jumps
     * back to it when it plays again; smaller drifts it makes up by playing a little faster.
     */
    const val REJOIN_AFTER_MS = 3_000L
}
