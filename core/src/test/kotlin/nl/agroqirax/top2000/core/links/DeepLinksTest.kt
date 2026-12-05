package nl.agroqirax.top2000.core.links

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DeepLinksTest {
    private fun parse(path: String, host: String = "www.nporadio2.nl") = DeepLinks.parse(host, path)

    @Test
    fun linksFromTheStatisticsPage() {
        // As linked from www.nporadio2.nl/top2000/statistieken (Dec 2026).
        assertEquals(DeepLink.List, parse("/top2000"))
        assertEquals(DeepLink.List, parse("/top2000/", host = "nporadio2.nl"))
        assertEquals(DeepLink.Stats(null), parse("/top2000/statistieken"))
        assertEquals(DeepLink.Song("andre-hazes/n-beetje-verliefd"), parse("/top2000/statistieken/door-de-jaren-heen/andre-hazes/n-beetje-verliefd"))
        assertEquals(DeepLink.Artist("queen"), parse("/top2000/statistieken/populaire-artiesten/queen/2025"))
        assertEquals(DeepLink.Stats(2025), parse("/top2000/statistieken/stijgers-en-dalers/2025"))
    }

    @Test
    fun claimedPrefixesAlwaysLeadSomewhere() {
        assertEquals(DeepLink.Artist("queen"), parse("/top2000/statistieken/door-de-jaren-heen/queen"))
        assertEquals(DeepLink.Artist("queen"), parse("/top2000/statistieken/populaire-artiesten/queen"))
        assertEquals(DeepLink.Stats(null), parse("/top2000/statistieken/populaire-artiesten/"))
        assertEquals(DeepLink.Stats(null), parse("/top2000/statistieken/stijgers-en-dalers/"))
        assertEquals(DeepLink.Stats(null), parse("/top2000/statistieken/door-de-jaren-heen/%20weird"))
    }

    @Test
    fun everythingElseIsLeftToTheBrowser() {
        assertNull(parse("/top2000/veelgestelde-vragen"))
        assertNull(parse("/top2000/statistieken/locaties/hilversum/Noord-Holland/2025"))
        assertNull(parse("/top2000/statistieken/leeftijden/0-15"))
        assertNull(parse("/nieuws/top2000/9ede0497/pubquiz"))
        assertNull(parse("/top2000", host = "evil.example"))
    }

    @Test
    fun slugWords() {
        assertEquals("queen bohemian rhapsody", DeepLinks.slugWords("queen/bohemian-rhapsody"))
    }
}
