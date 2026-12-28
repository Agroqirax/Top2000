package nl.agroqirax.top2000.core.npo

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

/** Extras from an NPO song page (`/muziek/nummers/{uuid}/{slug}`) that the chart API lacks. */
data class SongPageDetails(
    val youtubeId: String?,
    val spotifyUrl: String?,
    /** Dutch background story, plain text. */
    val summary: String?,
)

object SongPage {
    private val NEXT_DATA = Regex("""<script id="__NEXT_DATA__" type="application/json"[^>]*>(.*?)</script>""", RegexOption.DOT_MATCHES_ALL)
    private val YOUTUBE_ID = Regex("[A-Za-z0-9_-]{11}")

    /** Null when the page doesn't carry the Next.js data we expect (site redesign, error page). */
    fun parse(html: String): SongPageDetails? {
        val json = NEXT_DATA.find(html)?.groupValues?.get(1) ?: return null
        val track = runCatching {
            NpoJson.parseToJsonElement(json).jsonObject["props"]?.jsonObject
                ?.get("pageProps")?.jsonObject
                ?.get("track") as? JsonObject
        }.getOrNull() ?: return null
        fun text(key: String) = (track[key] as? JsonPrimitive)?.contentOrNull?.trim()?.ifEmpty { null }
        return SongPageDetails(
            youtubeId = text("youtubeId")?.takeIf(YOUTUBE_ID::matches),
            spotifyUrl = text("spotifyUrl")?.takeIf { it.startsWith("https://open.spotify.com/") },
            summary = text("summary")?.let(::story),
        )
    }

    private val BREAK = Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE)
    private val BLOCK_END = Regex("""</(p|div|li|h[1-6])\s*>""", RegexOption.IGNORE_CASE)
    // A letter after `<` so a plain "1 < 2" survives.
    private val TAG = Regex("""</?[a-zA-Z][^>]*>""")
    private val ENTITY = Regex("""&(#[0-9]+|#[xX][0-9a-fA-F]+|[a-zA-Z]+);""")
    private val NAMED = mapOf("amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to " ")
    private val SPACES = Regex("""[ \t\u00A0]+""")
    private val BLANK_LINES = Regex("""\n\s*\n\s*""")

    /** Some songs have "." or "--" for a story; a real one is at least a sentence. */
    private const val MIN_STORY = 40

    /** A song's story as plain text, or null if there's nothing in it worth showing. */
    fun story(raw: String): String? = plainText(raw).takeIf { it.length >= MIN_STORY }

    /**
     * Some stories come as HTML (`<p>…</p>`): keep the paragraph breaks, drop the tags and
     * decode entities. Plain text passes through unchanged, so it's safe to run twice.
     */
    fun plainText(story: String): String = story
        .replace(BREAK, "\n")
        .replace(BLOCK_END, "\n\n")
        .replace(TAG, "")
        .replace(ENTITY) { m ->
            val e = m.groupValues[1]
            when {
                e.startsWith("#x", ignoreCase = true) -> e.drop(2).toIntOrNull(16)?.let(::codePoint)
                e.startsWith("#") -> e.drop(1).toIntOrNull()?.let(::codePoint)
                else -> NAMED[e.lowercase()]
            } ?: m.value
        }
        .replace(SPACES, " ")
        .lines().joinToString("\n") { it.trim() }
        .replace(BLANK_LINES, "\n\n")
        .trim()

    private fun codePoint(cp: Int) = runCatching { String(Character.toChars(cp)) }.getOrNull()
}
