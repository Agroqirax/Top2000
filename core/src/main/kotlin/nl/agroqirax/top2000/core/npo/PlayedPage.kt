package nl.agroqirax.top2000.core.npo

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import nl.agroqirax.top2000.core.live.Play
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** One page of NPO Radio 2's played list: [plays] newest first, page [page] of [pages]. */
data class PlayedPage(val plays: List<Play>, val page: Int, val pages: Int)

/**
 * NPO Radio 2's played list (`/gedraaid`), the page behind "Gedraaid", an hour at a time: the
 * whole day's list is numbered from the newest song, so its pages shift with every song played,
 * while a past hour's pages stay as they are. 12 plays a page, newest first.
 *
 * Its plays are the miniplayer's ([Play.playId] and [Play.npoId] match), but start to the minute
 * only, with no end.
 */
object PlayedPages {
    private val NEXT_DATA = Regex("""<script id="__NEXT_DATA__" type="application/json"[^>]*>(.*?)</script>""", RegexOption.DOT_MATCHES_ALL)
    private val SONG_PATH = Regex("""^/muziek/nummers/([0-9a-fA-F-]{36})/""")
    private val DATE = DateTimeFormatter.ofPattern("dd-MM-yyyy")

    /** The path of [page] (from 1) of the songs played on [date] from [hour]:00 to the next hour, Amsterdam time. */
    fun path(date: LocalDate, hour: Int, page: Int): String {
        require(hour in 0..23 && page >= 1)
        return "/gedraaid/${date.format(DATE)}?time=${hour}_${hour + 1}" + if (page > 1) "&page=$page" else ""
    }

    /** Null when the page doesn't carry the Next.js data we expect (site redesign, error page). */
    fun parse(html: String, date: LocalDate): PlayedPage? {
        val json = NEXT_DATA.find(html)?.groupValues?.get(1) ?: return null
        val props = runCatching {
            NpoJson.parseToJsonElement(json).jsonObject["props"]?.jsonObject?.get("pageProps") as? JsonObject
        }.getOrNull() ?: return null
        val list = props["trackPlays"] as? JsonArray ?: return null
        val plays = list.mapNotNull { element ->
            val p = element as? JsonObject ?: return@mapNotNull null
            fun text(key: String) = (p[key] as? JsonPrimitive)?.contentOrNull?.trim()?.ifEmpty { null }
            val time = text("time")?.let { runCatching { LocalTime.parse(it) }.getOrNull() } ?: return@mapNotNull null
            Play(
                npoId = text("href")?.let { SONG_PATH.find(it)?.groupValues?.get(1) },
                artist = text("artist").orEmpty(),
                title = text("track").orEmpty(),
                coverUrl = text("imageUrl"),
                start = date.atTime(time).atZone(AMSTERDAM).toEpochSecond(),
                end = null,
                chartSlug = null,
                chartPosition = null,
                playId = text("id"),
            )
        }.sortedByDescending { it.start }
        val pagination = props["pagination"] as? JsonObject
        fun number(key: String) = (pagination?.get(key) as? JsonPrimitive)?.intOrNull
        val page = number("currentPage") ?: 1
        return PlayedPage(plays, page, maxOf(number("maxPage") ?: page, page))
    }
}
