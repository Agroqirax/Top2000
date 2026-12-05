package nl.agroqirax.top2000.core

import nl.agroqirax.top2000.core.npo.EditionSlugs
import nl.agroqirax.top2000.core.npo.parseNpoLocalTime
import nl.agroqirax.top2000.core.schedule.LiveAnchor
import nl.agroqirax.top2000.core.schedule.Schedule
import nl.agroqirax.top2000.core.schedule.SchedulePredictor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SchedulePredictorTest {
    // Three songs in the 13:00 hour, then the first song of 14:00 (planned times, epoch seconds).
    private val t1300 = parseNpoLocalTime("2025-12-27 13:45:00")!!
    private val planned = LongArray(2000).also {
        it[1216 - 1] = t1300                 // 13:45:00
        it[1215 - 1] = t1300 + 290           // 13:49:50
        it[1214 - 1] = t1300 + 532           // 13:53:52
        it[1213 - 1] = parseNpoLocalTime("2025-12-27 14:05:00")!!
    }
    private val schedule = Schedule(planned)

    @Test
    fun `broadcast order runs from high to low positions`() {
        assertEquals(listOf(1216, 1215, 1214, 1213), schedule.order.toList())
        assertEquals(1213, schedule.next(1214))
    }

    @Test
    fun `drift applies within the anchor hour only`() {
        // Archived miniplayer: #1214 actually started 13:51:01, planned 13:53:52 → 171 s early.
        val anchor = LiveAnchor(1214, parseNpoLocalTime("2025-12-27 13:51:01")!!)
        val p = SchedulePredictor(schedule, anchor)
        assertEquals(-171, p.drift)
        assertEquals(anchor.actualStart, p.expectedStart(1214))
        assertEquals(planned[1213 - 1], p.expectedStart(1213)) // next hour: back on plan
        assertEquals(planned[1216 - 1], p.expectedStart(1216)) // before the anchor: plan
    }

    @Test
    fun `position at time follows the plan`() {
        val p = SchedulePredictor(schedule)
        assertNull(p.positionAt(t1300 - 1))
        assertEquals(1216, p.positionAt(t1300 + 10))
        assertEquals(1214, p.positionAt(t1300 + 600))
    }

    @Test
    fun `slugs and history urls parse`() {
        assertEquals(2023, EditionSlugs.yearOf("top-2000-van-2023-12-25"))
        assertEquals(2026, EditionSlugs.yearOf(EditionSlugs.guess(2026)))
        assertEquals("queen/bohemian-rhapsody", EditionSlugs.historySlug("/top2000/statistieken/door-de-jaren-heen/queen/bohemian-rhapsody"))
        val html = """<select><option value="npo-radio-2-top-2000-van-2026-12-25" selected="">2026</option><option value="top-2000-van-1999-12-25">1999</option></select>"""
        assertEquals(listOf("npo-radio-2-top-2000-van-2026-12-25", "top-2000-van-1999-12-25"), EditionSlugs.parseDropdown(html))
    }
}
