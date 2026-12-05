package nl.agroqirax.top2000.core.links

/** nporadio2.nl and npo.nl pages the app can show. Everything else stays in the browser. */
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

    /** npo.nl `/luister/stem/{round}/inzending/{id}`: a shared Top 2000 vote list. */
    data class Votes(val round: String, val id: String) : DeepLink {
        /** The page to read: built from the parts, so the app only ever asks npo.nl. */
        val url: String get() = "https://npo.nl/luister/stem/$round/inzending/$id"

        /** The edition voted for: "npo-radio-2-top-2000-2026" → 2026. */
        val year: Int? get() = round.takeLast(4).toIntOrNull()?.takeIf { it in 1999..2999 }
    }
}

/**
 * Maps nporadio2.nl URLs to app screens. The manifest only claims the paths handled here. Every
 * path under `/top2000/` maps to *some* screen. Song pages (`/muziek/nummers/`) exist for every
 * song on Radio 2, so the app hands songs it doesn't know, and malformed links, back to the
 * browser.
 */
object DeepLinks {
    val HOSTS = setOf("www.nporadio2.nl", "nporadio2.nl")

    /** NPO's main site: only its Top 2000 vote lists are claimed. */
    val NPO_HOSTS = setOf("npo.nl", "www.npo.nl")

    private val slugPart = Regex("[a-z0-9][a-z0-9-]*")
    private val uuid = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")

    fun parse(host: String?, path: String?): DeepLink? {
        val h = host?.lowercase() ?: return null
        if (path == null || (h !in HOSTS && h !in NPO_HOSTS)) return null
        val s = path.lowercase().trim('/').split('/').filter { it.isNotEmpty() }
        if (h in NPO_HOSTS) return votes(s)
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

    /** `luister/stem/npo-radio-2-top-2000-2026/inzending/{id}`; other polls stay in the browser. */
    private fun votes(s: List<String>): DeepLink? {
        if (s.size != 5 || s[0] != "luister" || s[1] != "stem" || s[3] != "inzending") return null
        val round = s[2].takeIf { it.startsWith("npo-radio-2-top-2000") && slugPart.matches(it) } ?: return null
        return s[4].takeIf(uuid::matches)?.let { DeepLink.Votes(round, it) }
    }

    /** Words of a slug for a search fallback: "queen/bohemian-rhapsody" → "queen bohemian rhapsody". */
    fun slugWords(slug: String): String = slug.replace('/', ' ').replace('-', ' ')
}
