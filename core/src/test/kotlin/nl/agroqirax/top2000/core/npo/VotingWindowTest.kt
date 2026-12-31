package nl.agroqirax.top2000.core.npo

import nl.agroqirax.top2000.core.npo.VotingWindow.Notice
import java.time.Instant
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class VotingWindowTest {
    private fun at(time: String) = Instant.parse(time).epochSecond

    /** The part that matters of npo.nl/luister/stem/npo-radio-2-top-2000-2026, 2026-12-31. */
    private fun page(closes: String = "\"2026-12-07T15:00:00.000000Z\"") =
        """<script>self.__next_f.push([1,"1f:[\"$\",\"$94\",null,{\"roundData\":{\"name\":\"NPO Radio 2 Top 2000\",\"slug\":\"npo-radio-2-top-2000-2026\",\"publishedAt\":\"2026-11-30T07:34"])</script>""" +
            """<script>self.__next_f.push([1,":00.000000Z\",\"votingUnpublishedAt\":${closes.replace("\"", "\\\"")},\"${'$'}\":{\"meta\":{}}}}]"])</script>"""

    private val window = VotingWindow(at("2026-11-30T07:34:00Z"), at("2026-12-07T15:00:00Z"))

    @Test
    fun `reads the voting page`() {
        assertEquals(window, VotingWindow.parse(page(), 2026))
        assertNull(VotingWindow.parse(page(), 2027), "another year's")
        assertNull(VotingWindow.parse(page(closes = "null"), 2026))
        assertNull(VotingWindow.parse("<html></html>", 2026))
    }

    @Test
    fun `tells when it opens and the morning before it closes`() {
        assertNull(window.noticeAt(at("2026-11-30T07:33:59Z")))
        assertEquals(Notice.OPEN, window.noticeAt(at("2026-11-30T07:34:00Z")))
        assertEquals(Notice.OPEN, window.noticeAt(at("2026-12-06T08:59:59Z")))
        assertEquals(Notice.ENDS_SOON, window.noticeAt(at("2026-12-06T09:00:00Z")))
        assertNull(window.noticeAt(at("2026-12-07T15:00:00Z")))
    }

    @Test
    fun `plans the next notice`() {
        assertEquals(window.opens, window.nextAfter(at("2026-11-28T00:00:00Z")))
        assertEquals(window.remindAt, window.nextAfter(window.opens))
        assertNull(window.nextAfter(window.remindAt))
    }

    @Test
    fun `asks NPO only around the end of November`() {
        val dates = listOf("2027-07-01", "2027-11-21", "2027-11-22", "2027-12-10", "2027-12-11", "2028-01-01")
        assertEquals(listOf(false, false, true, true, false, false), dates.map { VotingWindow.mayBeAnnounced(LocalDate.parse(it)) })
    }
}
