package nl.agroqirax.top2000.core.npo

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SongPageTest {
    private fun fixture(name: String) = javaClass.getResource("/fixtures/$name")!!.readText()

    @Test
    fun readsTrackExtras() {
        // www.nporadio2.nl/muziek/nummers/0f4a6491-…/bohemian-rhapsody, Dec 2026 (trimmed to its data).
        val details = SongPage.parse(fixture("songpage-bohemian-rhapsody.html"))!!
        assertEquals("fJ9rUzIMcZQ", details.youtubeId)
        assertNull(details.spotifyUrl)
        assertTrue(details.summary!!.startsWith("Queen is in 1975"))
    }

    @Test
    fun unexpectedPagesGiveNull() {
        assertNull(SongPage.parse("<html><body>Er ging iets mis</body></html>"))
        assertNull(SongPage.parse("""<script id="__NEXT_DATA__" type="application/json">{"props":{}}</script>"""))
    }
}
