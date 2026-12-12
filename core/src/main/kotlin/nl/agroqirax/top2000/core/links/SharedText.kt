package nl.agroqirax.top2000.core.links

import nl.agroqirax.top2000.core.importer.ImportedSong
import nl.agroqirax.top2000.core.importer.PlaylistTable
import java.net.URI

/** What text shared to the app (Android's share sheet) is about. */
sealed interface Shared {
    /** An nporadio2.nl or npo.nl page the app shows too: as if the link were tapped. */
    data class Npo(val link: DeepLink, val url: String) : Shared

    /**
     * A link into a music app. [hints] are what the text around it says the song is ("… by …"),
     * for when the service can't be asked; for an artist's link, the guesses without an artist.
     */
    data class Service(val link: ServiceLink, val url: String, val hints: List<ImportedSong>) : Shared

    /** No link, one line: a song by name ("Queen - Bohemian Rhapsody"); [guesses] best first. */
    data class Song(val text: String, val guesses: List<ImportedSong>) : Shared

    /** No link, several lines: a list of songs, to import like a file. */
    data class Playlist(val text: String) : Shared

    /** A link the app can do nothing with ([url]), or nothing at all. */
    data class Unsupported(val url: String?) : Shared
}

object SharedText {
    private val URL = Regex("""(?:https?://|spotify:)[^\s<>"]+""", RegexOption.IGNORE_CASE)
    private val URL_END = Regex("""[).,!?'’”»\]]+$""")

    /**
     * [text] is the share's text, [subject] its subject: browsers put the page's title there, which
     * helps with a song's link. The first link the app knows wins; links to elsewhere are ignored
     * when there's one it knows.
     */
    fun read(text: String?, subject: String? = null): Shared {
        val body = text?.trim().orEmpty()
        val urls = URL.findAll(body).map { it.value.replace(URL_END, "") }.toList()
        if (urls.isEmpty()) {
            val lines = body.lines().map { it.trim() }.filter { it.isNotEmpty() }
            return when {
                lines.size > 1 -> Shared.Playlist(body)
                lines.size == 1 -> Shared.Song(lines[0], guesses(lines[0])).takeIf { it.guesses.isNotEmpty() } ?: Shared.Unsupported(null)
                else -> Shared.Unsupported(null)
            }
        }
        for (url in urls) {
            npo(url)?.let { return Shared.Npo(it, url) }
            ServiceLinks.parse(url)?.let { link ->
                val words = listOfNotNull(body.replace(URL, " "), subject).joinToString("\n")
                return Shared.Service(link, url, guesses(words))
            }
        }
        return Shared.Unsupported(urls.first())
    }

    private fun npo(url: String): DeepLink? {
        val uri = runCatching { URI(url) }.getOrNull() ?: return null
        return DeepLinks.parse(uri.host, uri.rawPath)
    }

    private val LEADS = Regex(
        """^(?:I used Shazam to discover|Ik heb Shazam gebruikt om|Listen to|Luister naar|Check out|Bekijk|Now playing:?|Nu op:?)\s+""",
        RegexOption.IGNORE_CASE,
    )
    private val TAILS = Regex(
        """\s*(?:(?:\s[-|–—]\s*|\s(?:on|op)\s+)(?:YouTube Music|YouTube|Spotify|Apple Music|Deezer|TIDAL|Shazam|SoundCloud|Amazon Music)|\ste ontdekken)\s*[.!]?\s*$""",
        RegexOption.IGNORE_CASE,
    )
    private val QUOTES = Regex("""["“”‘’'«»]""")
    private val BY = Regex("""\s+(?:by|van)\s+""", RegexOption.IGNORE_CASE)

    /**
     * Songs [text] may name, best first: "Title by Artist", "'Title' van Artist op Apple Music",
     * "Artist - Title" (the matcher also tries the other way round), or just a title. Each line
     * apart, as a share's text and subject are.
     */
    fun guesses(text: String): List<ImportedSong> = text.lines().flatMap { line ->
        var s = line.trim()
        while (true) {
            val cut = s.replace(LEADS, "").replace(TAILS, "").trim().trimEnd('.', '!', ':')
            if (cut == s) break
            s = cut
        }
        s = s.replace(QUOTES, "").trim()
        if (s.isEmpty()) return@flatMap emptyList()
        buildList {
            // At the last "by": titles have it ("Stand by Me"), artists hardly ever.
            BY.findAll(s).lastOrNull()?.let { m ->
                val title = s.substring(0, m.range.first).trim()
                val artist = s.substring(m.range.last + 1).trim()
                if (title.isNotEmpty() && artist.isNotEmpty()) add(ImportedSong(artist, title))
            }
            PlaylistTable.dashSplit(s)?.let(::add)
            add(ImportedSong("", s))
        }
    }.distinct()
}
