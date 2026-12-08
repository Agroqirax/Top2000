package nl.agroqirax.top2000.core.schedule

import nl.agroqirax.top2000.core.npo.AMSTERDAM
import java.time.LocalDate

/**
 * The end of the Top 2000 is the end of the year: #1 finishes a few minutes before midnight, then
 * the presenters count down. This tells what to show then, by the moment of the broadcast the
 * listener hears (the clock minus how far their stream is behind).
 */
object NewYear {
    sealed interface Stage {
        /** #1 is over; [remainingMs] to midnight. */
        data class Waiting(val year: Int, val remainingMs: Long) : Stage

        /** The last seconds: [count] is 10 … 1. */
        data class Final(val year: Int, val count: Int) : Stage

        /** It's [year], since [sinceMs]. */
        data class Celebrate(val year: Int, val sinceMs: Long) : Stage
    }

    /** The countdown shows at most this long before midnight (once #1 has finished). */
    const val WAITING_MS = 15 * 60_000L
    const val FINAL_MS = 10_000L
    const val CELEBRATE_MS = 10 * 60_000L

    /**
     * When #1 ends if nothing says otherwise: the show plans the hour's last song to end at :57
     * (in every edition since 2022), the presenters fill the rest.
     */
    const val PLANNED_END_BEFORE_MS = 3 * 60_000L

    /** Midnight (epoch ms) that ends the broadcast of [editionYear]'s Top 2000. */
    fun midnightMillis(editionYear: Int): Long =
        LocalDate.of(editionYear + 1, 1, 1).atStartOfDay(AMSTERDAM).toEpochSecond() * 1000

    /** Whether [schedule] (of [editionYear]) ends at the turn of the year: its last song starts in the hour before. */
    fun endsAtMidnight(schedule: Schedule, editionYear: Int): Boolean {
        val last = schedule.lastStart ?: return false
        val before = midnightMillis(editionYear) - last * 1000
        return before in 0..3_600_000L
    }

    /**
     * What to show at [heardMillis], the moment of the broadcast the listener hears.
     *
     * @param numberOneEndMillis when #1 ends (or ended) in the broadcast, if NPO said so; otherwise
     *   the plan's end is assumed: [PLANNED_END_BEFORE_MS] before midnight.
     * @return null when it's not the time for any of it.
     */
    fun stage(heardMillis: Long, editionYear: Int, numberOneEndMillis: Long? = null): Stage? =
        stageAt(heardMillis, midnightMillis(editionYear), editionYear + 1, numberOneEndMillis)

    /** [stage] towards any [midnight] (epoch ms) that starts [year]: also to try it out. */
    fun stageAt(heardMillis: Long, midnight: Long, year: Int, numberOneEndMillis: Long? = null): Stage? {
        val left = midnight - heardMillis
        return when {
            left in 1..FINAL_MS -> Stage.Final(year, ((left + 999) / 1000).toInt())
            left in 1..WAITING_MS -> {
                val songEnd = numberOneEndMillis ?: (midnight - PLANNED_END_BEFORE_MS)
                if (heardMillis >= songEnd) Stage.Waiting(year, left) else null
            }
            left <= 0 && -left < CELEBRATE_MS -> Stage.Celebrate(year, -left)
            else -> null
        }
    }

    /** How long until [stage] may change, for a timer: at the next whole second near midnight. */
    fun nextChangeMs(heardMillis: Long, midnight: Long): Long {
        val left = midnight - heardMillis
        if (left > WAITING_MS) return minOf(left - WAITING_MS, 60_000L)
        if (left < -CELEBRATE_MS) return 60_000L
        return Math.floorMod(left, 1000L).let { if (it == 0L) 1000L else it }
    }
}
