package nl.agroqirax.top2000.core.npo

/**
 * Cover URLs in NPO's data point at ~500–1000 px images. List rows only need ~150 px, and all
 * three CDNs in the data can serve smaller variants, which cuts the download ~7×. Only two sizes
 * are used so each cover is cached at most twice.
 */
object CoverUrls {
    const val SMALL_PX = 160
    private const val SPOTIFY_640 = "ab67616d0000b273"
    private const val SPOTIFY_300 = "ab67616d00001e02"
    private val bunnySize = Regex("([?&])(width|height)=\\d+")
    private val deezerSize = Regex("/\\d{3,4}x\\d{3,4}-")

    /** The URL to load for an image displayed at [px] pixels (the larger side). */
    fun forSize(url: String, px: Int): String {
        if (px > SMALL_PX * 1.25) return url
        return when {
            "b-cdn.net/" in url -> url.replace(bunnySize) { "${it.groupValues[1]}${it.groupValues[2]}=$SMALL_PX" }
            "i.scdn.co/image/" in url -> url.replace(SPOTIFY_640, SPOTIFY_300)
            "dzcdn.net/images/" in url -> url.replace(deezerSize, "/250x250-")
            else -> url
        }
    }
}
