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
            summary = text("summary"),
        )
    }
}
