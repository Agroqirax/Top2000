package nl.agroqirax.top2000.core.npo

import kotlin.test.Test
import kotlin.test.assertEquals

class CoverUrlsTest {
    private val bunny = "https://npo-artistdb.b-cdn.net/images/c1fd__Bohemian-Rhapsody.jpg?aspect_ratio=501%3A500&width=500&height=500"

    @Test
    fun smallBunnyImagesAreResizedByTheCdn() {
        assertEquals(
            "https://npo-artistdb.b-cdn.net/images/c1fd__Bohemian-Rhapsody.jpg?aspect_ratio=501%3A500&width=160&height=160",
            CoverUrls.forSize(bunny, 144),
        )
    }

    @Test
    fun largeImagesAreUntouched() {
        assertEquals(bunny, CoverUrls.forSize(bunny, 400))
    }

    @Test
    fun spotifyAndDeezerUseTheirSmallerVariants() {
        assertEquals(
            "https://i.scdn.co/image/ab67616d00001e024a96f1991f80e2f1e68d9fbf",
            CoverUrls.forSize("https://i.scdn.co/image/ab67616d0000b2734a96f1991f80e2f1e68d9fbf", 144),
        )
        assertEquals(
            "https://e-cdns-images.dzcdn.net/images/cover/0c5f/250x250-000000-80-0-0.jpg",
            CoverUrls.forSize("https://e-cdns-images.dzcdn.net/images/cover/0c5f/1000x1000-000000-80-0-0.jpg", 144),
        )
    }
}
