package nl.agroqirax.top2000.core.links

/** nporadio2.nl pages the app can show. Everything else stays in the browser. */
sealed interface DeepLink {
    /** `/top2000`: the newest list. */
    data object List : DeepLink

    /** `/top2000/statistieken`, or `/stijgers-en-dalers/{year}` for one edition. */
    data class Stats(val year: Int?) : DeepLink

    /** `/top2000/statistieken/door-de-jaren-heen/{artist}/{song}`: slug "artist/song". */
    data class Song(val slug: String) : DeepLink

    /** `/top2000/statistieken/populaire-artiesten/{artist}/{year}`: the artist part of song slugs. */
    data class Artist(val slug: String) : DeepLink

    /**
     * `/muziek/nummers/{id}/{title}`: NPO's page for any song Radio 2 plays, by its NPO id. Only
     * songs that were in a Top 2000 are in the app.
     */
    data class NpoSong(val npoId: String) : DeepLink
}

/**
 * Maps nporadio2.nl URLs to app screens. The manifest only claims the paths handled here. Every
 * path under `/top2000/` maps to *some* screen. Song pages (`/muziek/nummers/`) exist for every
 * song on Radio 2, so the app hands songs it doesn't know, and malformed links, back to the
 * browser.
 */
object DeepLinks {
    val HOSTS = setOf("www.nporadio2.nl", "nporadio2.nl")

    private val slugPart = Regex("[a-z0-9][a-z0-9-]*")
    private val uuid = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")

    fun parse(host: String?, path: String?): DeepLink? {
        if (host?.lowercase() !in HOSTS || path == null) return null
        val s = path.lowercase().trim('/').split('/').filter { it.isNotEmpty() }
        if (s.getOrNull(0) == "muziek" && s.getOrNull(1) == "nummers") {
            return s.getOrNull(2)?.takeIf(uuid::matches)?.let { DeepLink.NpoSong(it) }
        }
        if (s.firstOrNull() != "top2000") return null
        if (s.size == 1) return DeepLink.List
        if (s[1] != "statistieken") return null
        if (s.size == 2) return DeepLink.Stats(null)
        val args = s.drop(3)
        fun slug(i: Int) = args.getOrNull(i)?.takeIf(slugPart::matches)
        return when (s[2]) {
            "door-de-jaren-heen" -> {
                val artist = slug(0)
                val song = slug(1)
                when {
                    artist != null && song != null -> DeepLink.Song("$artist/$song")
                    artist != null -> DeepLink.Artist(artist)
                    else -> DeepLink.Stats(null)
                }
            }
            "populaire-artiesten" -> slug(0)?.let { DeepLink.Artist(it) } ?: DeepLink.Stats(null)
            "stijgers-en-dalers" -> DeepLink.Stats(args.firstOrNull()?.toIntOrNull()?.takeIf { it in 1999..2999 })
            else -> null
        }
    }

    /** Words of a slug for a search fallback: "queen/bohemian-rhapsody" → "queen bohemian rhapsody". */
    fun slugWords(slug: String): String = slug.replace('/', ' ').replace('-', ' ')
}
