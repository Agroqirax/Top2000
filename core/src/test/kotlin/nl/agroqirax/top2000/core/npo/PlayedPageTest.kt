package nl.agroqirax.top2000.core.npo

import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PlayedPageTest {
    private fun fixture(name: String) = javaClass.getResource("/fixtures/$name")!!.readText()
    private val date = LocalDate.of(2026, 12, 14)

    @Test
    fun readsPlays() {
        // www.nporadio2.nl/gedraaid/14-12-2026?time=23_24, Dec 2026 (trimmed to its data; the third
        // play's link and cover blanked to test those).
        val page = PlayedPages.parse(fixture("gedraaid-2026-12-14-23h.html"), date)!!
        assertEquals(1, page.page)
        assertEquals(2, page.pages)
        assertEquals(listOf("Son Mieux", "The Kinks", "Tlc"), page.plays.map { it.artist })
        val first = page.plays.first()
        assertEquals("Feels Pt. 2", first.title)
        assertEquals("019d8325-dc7d-708b-9f51-4de693003c8f", first.npoId)
        assertEquals("01a276c3-07ce-70c6-a75c-2a92bd86d44b", first.playId)
        assertEquals(LocalDateTime.of(2026, 12, 14, 23, 53).atZone(AMSTERDAM).toEpochSecond(), first.start)
        assertNull(first.end)
        val last = page.plays.last()
        assertNull(last.npoId)
        assertNull(last.coverUrl)
    }

    @Test
    fun unexpectedPagesGiveNull() {
        assertNull(PlayedPages.parse("<html><body>Er ging iets mis</body></html>", date))
        assertNull(PlayedPages.parse("""<script id="__NEXT_DATA__" type="application/json">{"props":{"pageProps":{}}}</script>""", date))
    }

    @Test
    fun emptyHour() {
        val html = """<script id="__NEXT_DATA__" type="application/json">{"props":{"pageProps":{"trackPlays":[],"pagination":{"currentPage":1,"maxPage":0}}}}</script>"""
        assertEquals(PlayedPage(emptyList(), 1, 1), PlayedPages.parse(html, date))
    }

    @Test
    fun paths() {
        assertEquals("/gedraaid/14-12-2026?time=23_24", PlayedPages.path(date, 23, 1))
        assertEquals("/gedraaid/05-01-2027?time=0_1&page=2", PlayedPages.path(LocalDate.of(2027, 1, 5), 0, 2))
    }
}
