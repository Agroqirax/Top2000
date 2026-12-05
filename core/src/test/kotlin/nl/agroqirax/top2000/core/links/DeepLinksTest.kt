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
    fun songPages() {
        // A chart entry's detailUrl.
        val bohemian = DeepLink.NpoSong("0f4a6491-8557-451b-80cb-1f3a67978bbe")
        assertEquals(bohemian, parse("/muziek/nummers/0f4a6491-8557-451b-80cb-1f3a67978bbe/bohemian-rhapsody"))
        assertEquals(bohemian, parse("/muziek/nummers/0F4A6491-8557-451B-80CB-1F3A67978BBE/", host = "nporadio2.nl"))
        assertEquals(bohemian, parse("/muziek/nummers/0f4a6491-8557-451b-80cb-1f3a67978bbe"))
        // Claimed, but not a song: the app hands these back to the browser.
        assertNull(parse("/muziek/nummers/"))
        assertNull(parse("/muziek/nummers/bohemian-rhapsody"))
        assertNull(parse("/muziek/nummers/0f4a6491-8557-451b-80cb/bohemian-rhapsody"))
    }

    @Test
    fun voteLists() {
        val votes = DeepLink.Votes("npo-radio-2-top-2000-2026", "0193a1b2-c3d4-7e5f-8a6b-7c8d9e0f1a2b")
        assertEquals(votes, parse("/luister/stem/npo-radio-2-top-2000-2026/inzending/0193a1b2-c3d4-7e5f-8a6b-7c8d9e0f1a2b", host = "npo.nl"))
        assertEquals(votes, parse("/luister/stem/npo-radio-2-top-2000-2026/inzending/0193A1B2-C3D4-7E5F-8A6B-7C8D9E0F1A2B/", host = "www.npo.nl"))
        assertEquals(2026, votes.year)
        assertEquals("https://npo.nl/luister/stem/npo-radio-2-top-2000-2026/inzending/0193a1b2-c3d4-7e5f-8a6b-7c8d9e0f1a2b", votes.url)
        // The voting page itself, other polls, and Top 2000 paths on the wrong site.
        assertNull(parse("/luister/stem/npo-radio-2-top-2000-2026", host = "npo.nl"))
        assertNull(parse("/luister/stem/npo-3fm-megahit-2026/inzending/0193a1b2-c3d4-7e5f-8a6b-7c8d9e0f1a2b", host = "npo.nl"))
        assertNull(parse("/luister/stem/npo-radio-2-top-2000-2026/inzending/not-an-id", host = "npo.nl"))
        assertNull(parse("/top2000", host = "npo.nl"))
        assertNull(parse("/luister/stem/npo-radio-2-top-2000-2026/inzending/0193a1b2-c3d4-7e5f-8a6b-7c8d9e0f1a2b"))
    }

    @Test
    fun everythingElseIsLeftToTheBrowser() {
        assertNull(parse("/top2000/veelgestelde-vragen"))
        assertNull(parse("/top2000/statistieken/locaties/hilversum/Noord-Holland/2025"))
        assertNull(parse("/top2000/statistieken/leeftijden/0-15"))
        assertNull(parse("/nieuws/top2000/9ede0497/pubquiz"))
        assertNull(parse("/muziek/artiesten/queen"))
        assertNull(parse("/top2000", host = "evil.example"))
    }

    @Test
    fun slugWords() {
        assertEquals("queen bohemian rhapsody", DeepLinks.slugWords("queen/bohemian-rhapsody"))
    }
}
