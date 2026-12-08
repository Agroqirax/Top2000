package nl.agroqirax.top2000.core.live

/**
 * How far the app runs behind the broadcast: one fixed delay for everything live.
 *
 * The audio and the visual radio are both NPO's HLS streams from the same encoder (their segments
 * carry the same timestamps), and both players hold [PLAYER_MS] behind those timestamps. So what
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

    /** What the listener hears is this far behind NPO's clock. */
    const val LISTENER_MS = STAMPS_BEHIND_NPO_MS + PLAYER_MS

    /**
     * A player that has fallen further than this behind [PLAYER_MS] (paused, a stall, a call) jumps
     * back to it when it plays again; smaller drifts it makes up by playing a little faster.
     */
    const val REJOIN_AFTER_MS = 3_000L
}
