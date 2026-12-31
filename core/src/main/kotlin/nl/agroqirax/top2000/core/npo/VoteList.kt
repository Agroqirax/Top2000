package nl.agroqirax.top2000.core.npo

import kotlinx.serialization.Serializable

/**
 * A shared Top 2000 vote list ("stemlijst"), from npo.nl/luister/stem/{round}/inzending/{id}.
 * [voter] is the first name the voter gave, as NPO shows it on the page.
 */
data class VoteList(val voter: String?, val songs: List<VotedSong>)

/** A song as NPO's voting site spells it (the same names as the charts), with its own cover. */
data class VotedSong(val artist: String, val title: String, val coverUrl: String?)

/**
 * Reads a vote list from its web page. NPO's voting site has no public API: the page is a Next.js
 * app that carries its data as React Server Components "flight" text, split over
 * `self.__next_f.push([1,"…"])` scripts. Joined, that text holds the list as JSON props:
 * `{"tracks":[{"artist":…,"title":…,"image":{"default":…}}]}` and `{"userName":…}`.
 */
object VoteListPage {
    private const val CHUNK_START = "self.__next_f.push([1,"

    fun parse(html: String): VoteList? {
        val flight = flightText(html)
        val tracksAt = flight.indexOf("{\"tracks\":[")
        if (tracksAt < 0) return null
        val json = jsonObjectAt(flight, tracksAt) ?: return null
        val songs = NpoJson.decodeFromString<Props>(json).tracks
            .filter { it.artist.isNotBlank() && it.title.isNotBlank() }
            .map { VotedSong(it.artist.trim(), it.title.trim(), it.image?.default) }
        if (songs.isEmpty()) return null
        return VoteList(voter(flight), songs)
    }

    @Serializable
    private class Props(val tracks: List<Track> = emptyList())

    @Serializable
    private class Track(val artist: String = "", val title: String = "", val image: Image? = null)

    @Serializable
    private class Image(val default: String? = null)

    /** The script chunks' strings, decoded and joined (a JSON value may span two chunks). */
    internal fun flightText(html: String): String = buildString {
        var from = 0
        while (true) {
            val start = html.indexOf(CHUNK_START, from)
            if (start < 0) break
            val literal = stringLiteralAt(html, start + CHUNK_START.length) ?: break
            append(NpoJson.decodeFromString<String>(literal))
            from = start + CHUNK_START.length + literal.length
        }
    }

    /** "$undefined" and other "$…" values are references, not names. */
    private fun voter(flight: String): String? {
        val key = "\"userName\":"
        val at = flight.indexOf(key)
        if (at < 0) return null
        val literal = stringLiteralAt(flight, at + key.length) ?: return null
        return NpoJson.decodeFromString<String>(literal).trim().takeIf { it.isNotEmpty() && !it.startsWith("$") }
    }

    /** The quoted string (with its quotes) starting at [at], or null if there is none. */
    private fun stringLiteralAt(text: String, at: Int): String? {
        if (text.getOrNull(at) != '"') return null
        var i = at + 1
        while (i < text.length) {
            when (text[i]) {
                '\\' -> i += 2
                '"' -> return text.substring(at, i + 1)
                else -> i++
            }
        }
        return null
    }

    /** The JSON object starting at [at], found by matching braces outside strings. */
    internal fun jsonObjectAt(text: String, at: Int): String? {
        var depth = 0
        var i = at
        while (i < text.length) {
            when (text[i]) {
                '"' -> i += (stringLiteralAt(text, i) ?: return null).length - 1
                '{', '[' -> depth++
                '}', ']' -> if (--depth == 0) return text.substring(at, i + 1)
            }
            i++
        }
        return null
    }
}
