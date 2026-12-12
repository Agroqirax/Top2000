package nl.agroqirax.top2000.core.links

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import nl.agroqirax.top2000.core.npo.NpoJson
import nl.agroqirax.top2000.core.npo.SongPage

/**
 * Who a [ServiceLink.Artist] is, the way [ServiceSongs] finds a song: one request, to Deezer's or
 * Apple's API (also for Shazam, whose artist ids are Apple's: its pages are rendered in the browser
 * and name no one), the artist's web page (Spotify, TIDAL), whose og:title is their name, or a
 * YouTube channel's feed, which names the channel (its page asks Europeans for consent first).
 */
object ServiceArtists {
    /** The one URL to ask; the answer goes to [name]. */
    fun url(artist: ServiceLink.Artist): String = when (artist.service) {
        MusicService.SPOTIFY -> "https://open.spotify.com/artist/${artist.id}"
        MusicService.APPLE_MUSIC, MusicService.SHAZAM ->
            "https://itunes.apple.com/lookup?id=${artist.id}" + (artist.region?.let { "&country=$it" } ?: "")
        MusicService.DEEZER -> "https://api.deezer.com/artist/${artist.id}"
        MusicService.TIDAL -> "https://tidal.com/browse/artist/${artist.id}"
        MusicService.YOUTUBE -> "https://www.youtube.com/feeds/videos.xml?channel_id=${artist.id}"
    }

    /** The artist's name in the answer from [url], or null when it doesn't say. */
    fun name(service: MusicService, body: String): String? = runCatching {
        when (service) {
            MusicService.SPOTIFY, MusicService.TIDAL -> ServiceSongs.meta(body)["og:title"]
            MusicService.APPLE_MUSIC, MusicService.SHAZAM -> ((json(body)["results"] as? JsonArray).orEmpty())
                .mapNotNull { it as? JsonObject }
                .firstOrNull { it.text("wrapperType") == "artist" }?.text("artistName")
            MusicService.DEEZER -> json(body).text("name")
            MusicService.YOUTUBE -> FEED_AUTHOR.find(body)?.groupValues?.get(1)?.let(SongPage::plainText)?.let(ServiceSongs::channelArtist)
        }
    }.getOrNull()?.trim()?.ifEmpty { null }

    /** The feed's own author, before its videos'. */
    private val FEED_AUTHOR = Regex("""<author>\s*<name>([^<]*)</name>""")

    private fun json(body: String): JsonObject = NpoJson.parseToJsonElement(body) as JsonObject

    private fun JsonObject.text(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull?.trim()?.ifEmpty { null }
}
