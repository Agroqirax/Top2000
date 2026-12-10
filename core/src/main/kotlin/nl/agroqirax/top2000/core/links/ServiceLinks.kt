package nl.agroqirax.top2000.core.links

import java.net.URI
import java.net.URLDecoder

/** Music apps whose song links, shared to the app, it can look up. */
enum class MusicService(val label: String) {
    YOUTUBE("YouTube"),
    SPOTIFY("Spotify"),
    APPLE_MUSIC("Apple Music"),
    DEEZER("Deezer"),
    TIDAL("TIDAL"),
    SHAZAM("Shazam"),
}

/** A link into a [MusicService]. */
sealed interface ServiceLink {
    val service: MusicService

    /**
     * One song, by its [id] there. [region] is the store in an Apple Music link ("nl"): a song
     * may only be in some stores. For Shazam [id] is "track/{id}" or "song/{id}", its two kinds.
     */
    data class Track(override val service: MusicService, val id: String, val region: String? = null) : ServiceLink

    /** A short link (spotify.link, link.deezer.com) that has to be followed to see what it is. */
    data class Short(override val service: MusicService, val url: String) : ServiceLink

    /** An album, playlist, artist, … : not one song. */
    data class NotASong(override val service: MusicService) : ServiceLink
}

/** Reads song links of the [MusicService]s, the way their apps share them. */
object ServiceLinks {
    private val YOUTUBE_ID = Regex("[A-Za-z0-9_-]{11}")
    private val SPOTIFY_ID = Regex("[A-Za-z0-9]{22}")
    private val NUMBER = Regex("[0-9]+")
    private val REGION = Regex("[a-z]{2}")

    fun parse(url: String): ServiceLink? {
        if (url.startsWith("spotify:", ignoreCase = true)) return spotify(url.split(':').drop(1))
        val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return null
        if (uri.scheme?.lowercase() !in setOf("http", "https")) return null
        val host = uri.host?.lowercase()?.removePrefix("www.")?.removePrefix("m.") ?: return null
        val path = uri.rawPath.orEmpty().split('/').filter { it.isNotEmpty() }
        val query = params(uri.rawQuery)
        return when (host) {
            "youtube.com", "music.youtube.com" -> youtube(path, query)
            "youtu.be" -> path.firstOrNull()?.takeIf(YOUTUBE_ID::matches)
                ?.let { ServiceLink.Track(MusicService.YOUTUBE, it) } ?: ServiceLink.NotASong(MusicService.YOUTUBE)
            // "/intl-nl/track/…" in links shared from some countries.
            "open.spotify.com", "play.spotify.com" -> spotify(path.dropWhile { it.startsWith("intl-") })
            "spotify.link", "spotify.app.link" -> ServiceLink.Short(MusicService.SPOTIFY, url)
            "music.apple.com", "itunes.apple.com", "geo.music.apple.com" -> apple(path, query)
            "deezer.com" -> numbered(MusicService.DEEZER, path.dropWhile { REGION.matches(it) }, "track")
            "link.deezer.com", "deezer.page.link", "dzr.page.link" -> ServiceLink.Short(MusicService.DEEZER, url)
            "tidal.com", "listen.tidal.com" -> numbered(MusicService.TIDAL, path.dropWhile { it == "browse" }, "track")
            "tidal.link" -> ServiceLink.Short(MusicService.TIDAL, url)
            "shazam.com" -> shazam(path)
            else -> null
        }
    }

    private fun youtube(path: List<String>, query: Map<String, String>): ServiceLink {
        val id = when (path.firstOrNull()) {
            "watch" -> query["v"]
            "shorts", "live", "embed", "v" -> path.getOrNull(1)
            else -> null
        }
        return id?.takeIf(YOUTUBE_ID::matches)?.let { ServiceLink.Track(MusicService.YOUTUBE, it) }
            ?: ServiceLink.NotASong(MusicService.YOUTUBE)
    }

    private fun spotify(path: List<String>): ServiceLink =
        if (path.getOrNull(0) == "track" && path.size >= 2 && SPOTIFY_ID.matches(path[1])) {
            ServiceLink.Track(MusicService.SPOTIFY, path[1])
        } else {
            ServiceLink.NotASong(MusicService.SPOTIFY)
        }

    /** `/nl/album/{name}/{album}?i={song}`, or `/nl/song/{name}/{song}`. */
    private fun apple(path: List<String>, query: Map<String, String>): ServiceLink {
        val region = path.firstOrNull()?.takeIf(REGION::matches)
        val rest = if (region != null) path.drop(1) else path
        val id = when (rest.firstOrNull()) {
            "album" -> query["i"]
            "song" -> rest.lastOrNull()
            else -> null
        }
        return id?.takeIf(NUMBER::matches)?.let { ServiceLink.Track(MusicService.APPLE_MUSIC, it, region) }
            ?: ServiceLink.NotASong(MusicService.APPLE_MUSIC)
    }

    /** `/{kind}/{number}`, as Deezer and TIDAL have them. */
    private fun numbered(service: MusicService, path: List<String>, kind: String): ServiceLink =
        if (path.getOrNull(0) == kind && path.getOrNull(1)?.let(NUMBER::matches) == true) {
            ServiceLink.Track(service, path[1])
        } else {
            ServiceLink.NotASong(service)
        }

    /** `/track/{id}/{name}` or `/song/{id}/{name}`, maybe after a language ("/nl-nl/…"). */
    private fun shazam(path: List<String>): ServiceLink {
        val at = path.indexOfFirst { it == "track" || it == "song" }
        val id = path.getOrNull(at + 1)?.takeIf { at >= 0 && NUMBER.matches(it) }
        return id?.let { ServiceLink.Track(MusicService.SHAZAM, "${path[at]}/$it") } ?: ServiceLink.NotASong(MusicService.SHAZAM)
    }

    private fun params(raw: String?): Map<String, String> =
        raw.orEmpty().split('&').mapNotNull { part ->
            val eq = part.indexOf('=')
            if (eq <= 0) null else part.substring(0, eq) to runCatching { URLDecoder.decode(part.substring(eq + 1), "UTF-8") }.getOrDefault("")
        }.toMap()
}
