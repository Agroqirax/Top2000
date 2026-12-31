package nl.agroqirax.top2000.core.ads

/** A jingle heard in the broadcast at [at]: epoch ms on NPO's clock, where it starts. */
data class Jingle(val kind: Kind, val at: Long) {
    enum class Kind {
        /** The ads start. */
        OPEN,

        /** The ads are over. */
        CLOSE,
    }
}

/** What the radio is silent for. */
enum class Muted { ADS, NEWS }

/**
 * When to be silent for the ads around the hour, from the jingles before and after them.
 *
 * NPO Radio 2 has ads, the news and ads again (measured 2026-12-30, 21:00 to 0:00, and 2026-12-31,
 * 11:00 to 13:00): the first ads start 1:20 to 4:55 before the hour and end within half a minute of
 * it; the second ones start 2:01 to 2:20 after it and end 3:45 to 6:40 after it. That varies too much
 * to go by the clock, so the clock only says when to listen. After the midnight news there were no ads.
 *
 * All times are epoch ms on NPO's clock.
 */
object AdBreaks {
    /** Around the hour, when there may be ads. */
    private const val FROM = -8 * 60_000L
    private const val UNTIL = 10 * 60_000L
    private const val HOUR = 60 * 60_000L

    /** Jingles before this are of the ads before the news, those after it of the ads after. */
    private const val NEWS = 60_000L

    /** The sponsor announcement before the first jingle, the same length every hour. */
    private const val SPONSOR_BEFORE = 8_400L

    /** From the start of the last jingle to the end of the sponsor announcement after it. */
    private const val SPONSOR_AFTER = 6_600L

    /** The news follows the jingle, about 3.5 s long: the sound comes back over the end of it. */
    private const val INTO_NEWS = 1_500L

    /** The end of the news when no ads follow it: a little after they would have started. */
    private const val NEWS_END = 2 * 60_000L + 45_000L

    /**
     * Longer than this, their last jingle must have been missed. The longest measured took 4:38 (in
     * the daytime; 2:49 in the evening). Usually a new song ends the silence before it.
     */
    private const val LONGEST = 6 * 60_000L

    /** Whether there may be ads at [at]. */
    fun near(at: Long): Boolean = sinceHour(at) in FROM..UNTIL

    /**
     * What to be silent for at [at], if anything: the ads and, with [news], the news between them.
     *
     * @param jingles those found so far, also ahead of [at].
     * @param songs when songs started. Only used while the jingle after the ads hasn't been found:
     *   a song means they're over.
     */
    fun mutedAt(at: Long, jingles: List<Jingle>, songs: List<Long>, news: Boolean): Muted? {
        val since = sinceHour(at)
        if (since !in FROM..UNTIL) return null
        val hour = at - since
        val (before, after) = jingles.filter { it.at - hour in FROM..UNTIL }.sortedBy { it.at }.partition { it.at < hour + NEWS }
        val first = Break.of(before)
        val second = Break.of(after)
        val quiet = buildList {
            first?.let { add(Quiet(Muted.ADS, it.start(SPONSOR_BEFORE), it.close?.plus(INTO_NEWS), it.latestEnd)) }
            second?.let { add(Quiet(Muted.ADS, it.start(0), it.close?.plus(SPONSOR_AFTER), it.latestEnd)) }
            if (news && first != null) {
                // From the first ads up to the second ones, or to where those would have been.
                val from = first.close ?: first.start(0)
                add(Quiet(Muted.NEWS, from, second?.start(0), hour + NEWS_END))
            }
        }
        return quiet.firstOrNull { q ->
            when {
                at < q.from -> false
                q.end != null -> at < q.end
                else -> at < q.latestEnd && songs.none { it > q.from && it <= at }
            }
        }?.what
    }

    /** [end] is null until it's known; then [latestEnd] counts. */
    private class Quiet(val what: Muted, val from: Long, val end: Long?, val latestEnd: Long)

    private class Break(val open: Long?, val close: Long?) {
        /** Without the first jingle (missed, or tuned in later), any time before the last one is in the ads. */
        fun start(lead: Long): Long = open?.minus(lead) ?: (close!! - LONGEST)
        val latestEnd: Long get() = (open ?: close!!) + LONGEST

        companion object {
            fun of(jingles: List<Jingle>): Break? {
                val open = jingles.firstOrNull { it.kind == Jingle.Kind.OPEN }?.at
                val close = jingles.lastOrNull { it.kind == Jingle.Kind.CLOSE && (open == null || it.at > open) }?.at
                return if (open == null && close == null) null else Break(open, close)
            }
        }
    }

    /** From the nearest whole hour to [at], negative before it. */
    private fun sinceHour(at: Long): Long = Math.floorMod(at - FROM, HOUR) + FROM
}
