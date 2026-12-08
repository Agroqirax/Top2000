package nl.agroqirax.top2000.core.schedule

import nl.agroqirax.top2000.core.npo.AMSTERDAM
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import nl.agroqirax.top2000.core.schedule.NewYear.Stage

class NewYearTest {
    private fun at(h: Int, m: Int, s: Int = 0, ms: Int = 0, day: Int = 31): Long =
        LocalDateTime.of(2025, 12, day, h, m, s).atZone(AMSTERDAM).toInstant().toEpochMilli() + ms

    private val midnight = LocalDateTime.of(2026, 1, 1, 0, 0).atZone(AMSTERDAM).toInstant().toEpochMilli()

    @Test
    fun midnightIsAmsterdams() {
        assertEquals(midnight, NewYear.midnightMillis(2025))
    }

    @Test
    fun waitsForNumberOneToEnd() {
        // 2025: #1 planned at 23:51:03, ends 23:57 by the plan.
        assertNull(NewYear.stage(at(23, 56), 2025))
        assertEquals(Stage.Waiting(2026, 3 * 60_000L), NewYear.stage(at(23, 57), 2025))
        // NPO says #1 runs late (it started 23:53 in 2025): no countdown over its last minutes.
        val end = at(23, 58, 55)
        assertNull(NewYear.stage(at(23, 58), 2025, numberOneEndMillis = end))
        assertEquals(Stage.Waiting(2026, 65_000L), NewYear.stage(end, 2025, numberOneEndMillis = end))
    }

    @Test
    fun countsTheLastTenSecondsWhateverPlays() {
        val stillPlaying = midnight + 60_000
        assertEquals(Stage.Final(2026, 10), NewYear.stage(midnight - 10_000, 2025, stillPlaying))
        assertEquals(Stage.Final(2026, 10), NewYear.stage(midnight - 9_001, 2025, stillPlaying))
        assertEquals(Stage.Final(2026, 9), NewYear.stage(midnight - 9_000, 2025, stillPlaying))
        assertEquals(Stage.Final(2026, 1), NewYear.stage(midnight - 1, 2025, stillPlaying))
        assertEquals(Stage.Waiting(2026, 10_001), NewYear.stage(midnight - 10_001, 2025))
    }

    @Test
    fun celebratesForTenMinutes() {
        assertEquals(Stage.Celebrate(2026, 0), NewYear.stage(midnight, 2025))
        assertEquals(Stage.Celebrate(2026, 61_000), NewYear.stage(midnight + 61_000, 2025))
        assertNull(NewYear.stage(midnight + NewYear.CELEBRATE_MS, 2025))
        assertNull(NewYear.stage(at(12, 0), 2025))
        assertNull(NewYear.stage(at(23, 30), 2025))
    }

    @Test
    fun ticksOnWholeSecondsNearMidnight() {
        assertEquals(250, NewYear.nextChangeMs(midnight - 3_250, midnight))
        assertEquals(1000, NewYear.nextChangeMs(midnight - 3_000, midnight))
        assertEquals(400, NewYear.nextChangeMs(midnight + 600, midnight))
        assertEquals(60_000, NewYear.nextChangeMs(at(12, 0), midnight))
        // Lands no later than the start of the countdown window.
        assertEquals(30_000, NewYear.nextChangeMs(midnight - NewYear.WAITING_MS - 30_000, midnight))
    }

    @Test
    fun anyMidnightForATryOut() {
        val pretend = at(15, 0, day = 8)
        assertEquals(Stage.Waiting(2027, 60_000), NewYear.stageAt(pretend - 60_000, pretend, 2027))
        assertEquals(Stage.Final(2027, 3), NewYear.stageAt(pretend - 2_500, pretend, 2027))
        assertEquals(Stage.Celebrate(2027, 5_000), NewYear.stageAt(pretend + 5_000, pretend, 2027))
    }

    @Test
    fun onlyEditionsEndingAtMidnight() {
        val plannedNumberOne = at(23, 51, 3) / 1000
        assertTrue(NewYear.endsAtMidnight(Schedule(longArrayOf(plannedNumberOne, plannedNumberOne - 400)), 2025))
        assertFalse(NewYear.endsAtMidnight(Schedule(longArrayOf(at(20, 0) / 1000)), 2025))
        assertFalse(NewYear.endsAtMidnight(Schedule(LongArray(2)), 2025))
    }
}
