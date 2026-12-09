package nl.agroqirax.top2000.core.npo

/**
 * Cover URLs in NPO's data point at ~500–1000 px images. List rows only need ~150 px, and all
 * three CDNs in the data can serve smaller variants, which cuts the download ~7×. Only two sizes
 * are used so each cover is cached at most twice.
 *
 * Programme photos (radioimages.npox.nl) are landscape (1200×800 at `width=1200`, the originals
 * often larger) and shown cropped square, so they're sized by height instead: a square of `px`
 * needs `height=px`. Three sizes: list rows, the notification and the big player. Never one
 * smaller than shown: a photo scaled up looks soft, unlike a cover (where a bit is fine, so the
 * list rows can share one). The CDN doesn't scale past the original, so the largest is all of it.
 */
object CoverUrls {
    const val SMALL_PX = 160
    private const val SPOTIFY_640 = "ab67616d0000b273"
    private const val SPOTIFY_300 = "ab67616d00001e02"
    private val sizeParam = Regex("([?&])(width|height)=\\d+")
    private val deezerSize = Regex("/\\d{3,4}x\\d{3,4}-")
    private val photoSizes = intArrayOf(SMALL_PX, 600, 1200)

    /** The URL to load for an image displayed at [px] pixels (the larger side). */
    fun forSize(url: String, px: Int): String {
        if ("radioimages.npox.nl/" in url) return photoForSize(url, px)
        if (px > SMALL_PX * 1.25) return url
        return when {
            "b-cdn.net/" in url -> url.replace(sizeParam) { "${it.groupValues[1]}${it.groupValues[2]}=$SMALL_PX" }
            "i.scdn.co/image/" in url -> url.replace(SPOTIFY_640, SPOTIFY_300)
            "dzcdn.net/images/" in url -> url.replace(deezerSize, "/250x250-")
            else -> url
        }
    }

    private fun photoForSize(url: String, px: Int): String {
        val height = photoSizes.firstOrNull { px <= it } ?: photoSizes.last()
        // Drop the width NPO put there (and any height), then ask for the height.
        val bare = url.replace(sizeParam) { if (it.groupValues[1] == "?") "?" else "" }.replace("?&", "?").removeSuffix("?")
        return bare + (if ('?' in bare) "&" else "?") + "height=$height"
    }
}
