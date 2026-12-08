package nl.agroqirax.top2000.core.covers

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import nl.agroqirax.top2000.core.npo.NpoJson
import nl.agroqirax.top2000.core.text.TextNormalizer
import java.net.URLEncoder

/**
 * A song's cover from Deezer's public search (no key), for songs NPO has none for: one request
 * per song, [searchUrl], then [pick] from the answer.
 *
 * A plain "artist title" search: Deezer's `artist:"…" track:"…"` filters miss well-known songs.
 */
object DeezerCovers {
    private val BRACKETS = Regex("""\s*[(\[{][^)\]}]*[)\]}]""")

    /** "Another Brick in the Wall, Pt. 2": the part NPO leaves out. */
    private val PART = Regex(""",?\s+(?:pt\.?|part)\s*\w+\s*$""", RegexOption.IGNORE_CASE)

    /** Albums that collect hits rather than being the song's own. */
    private val COMPILATION = Regex(
        """\b(?:best|hits|greatest|essential|collection|gold|definitive|anthology|ultimate|top 2000|now that)\b""",
        RegexOption.IGNORE_CASE,
    )

    /** Without what's in brackets: NPO's "(Albumversie)" isn't in Deezer's titles. */
    fun searchUrl(artist: String, title: String): String {
        val query = "$artist ${title.replace(BRACKETS, " ").trim()}".replace(Regex("""\s+"""), " ")
        // The Charset overload is newer than Android 13: the name works everywhere.
        return "https://api.deezer.com/search?q=${URLEncoder.encode(query, "UTF-8")}&limit=15"
    }

    /**
     * The largest cover of the best match in a search answer, null when nothing is the song (same
     * artist, same title but for brackets and versions). Of the matches, Deezer's ranking decides,
     * but the original version on a regular album first. Throws when Deezer answers with an error
     * (it says "over quota" that way, with HTTP 200).
     */
    fun pick(body: String, artist: String, title: String): String? {
        val answer = NpoJson.decodeFromString<DeezerSearch>(body)
        answer.error?.let { throw IllegalStateException("Deezer: ${it.message ?: it.type}") }
        val wanted = TextNormalizer.title(title)
        val artists = TextNormalizer.artistParts(artist).toSet() + TextNormalizer.artist(artist)
        val matches = answer.data.filter { t ->
            TextNormalizer.title((t.titleShort ?: t.title).replace(PART, "")) == wanted &&
                TextNormalizer.artist(t.artist?.name.orEmpty()).let { name -> artists.any { it.isNotEmpty() && " $name ".contains(" $it ") } }
        }
        val best = matches.firstOrNull { it.titleVersion.isNullOrBlank() && !COMPILATION.containsMatchIn(it.album?.title.orEmpty()) }
            ?: matches.firstOrNull { it.titleVersion.isNullOrBlank() }
            ?: matches.firstOrNull()
        return best?.album?.let { it.coverXl ?: it.coverBig ?: it.coverMedium }
    }
}

@Serializable
data class DeezerSearch(val data: List<DeezerTrack> = emptyList(), val error: DeezerError? = null)

@Serializable
data class DeezerError(val type: String? = null, val message: String? = null)

@Serializable
data class DeezerTrack(
    val title: String = "",
    @SerialName("title_short") val titleShort: String? = null,
    @SerialName("title_version") val titleVersion: String? = null,
    val artist: DeezerName? = null,
    val album: DeezerAlbum? = null,
)

@Serializable
data class DeezerName(val name: String? = null)

@Serializable
data class DeezerAlbum(
    val title: String? = null,
    @SerialName("cover_medium") val coverMedium: String? = null,
    @SerialName("cover_big") val coverBig: String? = null,
    @SerialName("cover_xl") val coverXl: String? = null,
)
