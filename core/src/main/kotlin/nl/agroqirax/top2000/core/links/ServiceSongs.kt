package nl.agroqirax.top2000.core.links

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import nl.agroqirax.top2000.core.importer.ImportedSong
import nl.agroqirax.top2000.core.importer.PlaylistTable.Companion.dashSplit
import nl.agroqirax.top2000.core.npo.NpoJson
import nl.agroqirax.top2000.core.npo.SongPage
import java.net.URLEncoder

/**
 * Which song a [ServiceLink.Track] is: one request to the service itself, each time with an open
 * endpoint that needs no key (YouTube's oEmbed, Deezer's and Apple's search APIs) or the song's
 * web page (Spotify, TIDAL, Shazam), whose `og:` tags name it.
 */
object ServiceSongs {
    /** The one URL to ask; the answer goes to [songs]. */
    fun url(track: ServiceLink.Track): String = when (track.service) {
        MusicService.YOUTUBE -> "https://www.youtube.com/oembed?format=json&url=" +
            URLEncoder.encode("https://www.youtube.com/watch?v=${track.id}", "UTF-8")
        MusicService.SPOTIFY -> "https://open.spotify.com/track/${track.id}"
        MusicService.APPLE_MUSIC -> "https://itunes.apple.com/lookup?id=${track.id}" + (track.region?.let { "&country=$it" } ?: "")
        MusicService.DEEZER -> "https://api.deezer.com/track/${track.id}"
        MusicService.TIDAL -> "https://tidal.com/browse/track/${track.id}"
        MusicService.SHAZAM -> "https://www.shazam.com/${track.id}"
    }

    /** What the answer from [url] says the song is: guesses, best first; empty when it doesn't say. */
    fun songs(service: MusicService, body: String): List<ImportedSong> = runCatching {
        when (service) {
            MusicService.YOUTUBE -> youtube(json(body))
            MusicService.SPOTIFY -> spotify(body)
            MusicService.APPLE_MUSIC -> apple(json(body))
            MusicService.DEEZER -> deezer(json(body))
            MusicService.TIDAL -> tidal(body)
            MusicService.SHAZAM -> shazam(body)
        }
    }.getOrDefault(emptyList()).filter { it.title.isNotBlank() }.distinct()

    /** "Queen - Topic" channels are YouTube Music's songs; other videos mostly say "Artist - Title". */
    private fun youtube(o: JsonObject): List<ImportedSong> {
        val title = o.text("title") ?: return emptyList()
        val channel = o.text("author_name").orEmpty()
        if (channel.endsWith(TOPIC)) return listOf(ImportedSong(channelArtist(channel), title))
        return buildList {
            dashSplit(title)?.let(::add)
            add(ImportedSong(channelArtist(channel), title))
        }
    }

    /** The artist a YouTube channel's name is: "Queen - Topic", "QueenVEVO", "Queen Official" → "Queen". */
    fun channelArtist(channel: String): String = CHANNEL_SUFFIX.replace(channel.removeSuffix(TOPIC), "").trim()

    /** og:title "Bohemian Rhapsody - Remastered 2011", og:description "Queen · A Night At The Opera · Song · 1975". */
    private fun spotify(html: String): List<ImportedSong> {
        val tags = meta(html)
        val title = tags["og:title"] ?: return emptyList()
        val artist = tags["og:description"]?.substringBefore(" · ")?.trim().orEmpty()
        return listOf(ImportedSong(artist, title))
    }

    private fun apple(o: JsonObject): List<ImportedSong> =
        (o["results"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
            .filter { it.text("wrapperType") == "track" }
            .mapNotNull { r -> r.text("trackName")?.let { ImportedSong(r.text("artistName").orEmpty(), it) } }
            .take(1)

    private fun deezer(o: JsonObject): List<ImportedSong> {
        val title = o.text("title") ?: return emptyList()
        val artist = (o["artist"] as? JsonObject)?.text("name").orEmpty()
        return listOf(ImportedSong(artist, title))
    }

    /** `<title>` "One More Time by Daft Punk on TIDAL", og:title "Daft Punk - One More Time". */
    private fun tidal(html: String): List<ImportedSong> = buildList {
        TIDAL_TITLE.find(pageTitle(html).orEmpty())?.let { add(ImportedSong(it.groupValues[2], it.groupValues[1])) }
        meta(html)["og:title"]?.let(::dashSplit)?.let(::add)
    }

    /** og:description "Listen to Loser by Tame Impala. See lyrics…", og:title "Loser - Tame Impala: Song Lyrics…". */
    private fun shazam(html: String): List<ImportedSong> = buildList {
        val tags = meta(html)
        tags["og:description"]?.let(SHAZAM_DESCRIPTION::find)?.let { add(ImportedSong(it.groupValues[2], it.groupValues[1])) }
        tags["og:title"]?.replace(SHAZAM_TITLE_TAIL, "")?.let(::dashSplit)?.let { add(ImportedSong(it.title, it.artist)) }
    }

    private const val TOPIC = " - Topic"
    private val CHANNEL_SUFFIX = Regex("""\s*(?:VEVO|Official|Official Channel|Music)\s*$""", RegexOption.IGNORE_CASE)
    private val TIDAL_TITLE = Regex("""^(.+) by (.+?) on TIDAL$""")
    private val SHAZAM_DESCRIPTION = Regex("""^Listen to (.+) by (.+?)\. See lyrics""")
    private val SHAZAM_TITLE_TAIL = Regex(""":\s*Song Lyrics.*$""")
    private fun json(body: String): JsonObject = NpoJson.parseToJsonElement(body) as JsonObject

    private fun JsonObject.text(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull?.trim()?.ifEmpty { null }

    private val META = Regex("""<meta\s[^>]*>""", RegexOption.IGNORE_CASE)
    private val ATTRIBUTE = Regex("""([a-zA-Z:-]+)\s*=\s*(?:"([^"]*)"|'([^']*)')""")
    private val TITLE = Regex("""<title[^>]*>([^<]*)</title>""", RegexOption.IGNORE_CASE)

    /** `<meta property|name=… content=…>` by name, in either attribute order, entities decoded. */
    fun meta(html: String): Map<String, String> {
        val tags = HashMap<String, String>()
        for (tag in META.findAll(html)) {
            val attributes = ATTRIBUTE.findAll(tag.value).associate { m ->
                m.groupValues[1].lowercase() to (m.groups[2]?.value ?: m.groups[3]?.value.orEmpty())
            }
            val name = attributes["property"] ?: attributes["name"] ?: continue
            val content = attributes["content"] ?: continue
            tags.putIfAbsent(name.lowercase(), SongPage.plainText(content))
        }
        return tags
    }

    private fun pageTitle(html: String): String? = TITLE.find(html)?.groupValues?.get(1)?.let(SongPage::plainText)
}
