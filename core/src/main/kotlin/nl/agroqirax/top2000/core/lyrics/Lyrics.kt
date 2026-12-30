package nl.agroqirax.top2000.core.lyrics

import kotlinx.serialization.Serializable
import kotlin.math.abs

/** One line of lyrics; times in milliseconds from the start of the song (0 for unsynced lyrics). */
data class LyricLine(val startMs: Long, val endMs: Long?, val text: String)

data class Lyrics(val lines: List<LyricLine>, val synced: Boolean) {
    /** Index of the line being sung at [positionMs], or -1 before the first line. */
    fun lineAt(positionMs: Long): Int {
        if (!synced) return -1
        var lo = 0
        var hi = lines.size - 1
        var found = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (lines[mid].startMs <= positionMs) {
                found = mid; lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return found
    }
}

/** LRC: `[mm:ss.xx]text`, possibly several time tags per line, plus `[offset:±ms]`. */
object Lrc {
    private val TAG = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
    private val OFFSET = Regex("""\[offset:\s*([+-]?\d+)\s*]""", RegexOption.IGNORE_CASE)

    fun parse(text: String): List<LyricLine> {
        // A positive offset means the lyrics come earlier.
        val offset = OFFSET.find(text)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        val lines = ArrayList<LyricLine>()
        for (raw in text.lineSequence()) {
            var rest = raw.trim()
            val times = ArrayList<Long>()
            while (true) {
                val m = TAG.matchAt(rest, 0) ?: break
                val (min, sec, frac) = m.destructured
                val ms = when (frac.length) {
                    0 -> 0
                    1 -> frac.toLong() * 100
                    2 -> frac.toLong() * 10
                    else -> frac.toLong()
                }
                times += min.toLong() * 60_000 + sec.toLong() * 1000 + ms - offset
                rest = rest.substring(m.range.last + 1)
            }
            times.forEach { lines += LyricLine(it.coerceAtLeast(0), null, rest.trim()) }
        }
        return lines.sortedBy { it.startMs }.withEnds()
    }
}

private fun List<LyricLine>.withEnds(): List<LyricLine> =
    mapIndexed { i, line -> if (line.endMs == null) line.copy(endMs = getOrNull(i + 1)?.startMs) else line }

/** From this long on an empty line is an instrumental part, rather than a breath between two lines. */
const val MIN_PAUSE_MS = 3_000L

/**
 * Empty lines mark instrumental parts, but many lyrics also have them for pauses of half a second.
 * Those under [MIN_PAUSE_MS] go, and the line before stays the current one; several in a row count
 * as one pause. One at the very end has no length and stays.
 */
fun List<LyricLine>.withoutShortPauses(): List<LyricLine> {
    val merged = filterIndexed { i, line -> line.text.isNotBlank() || i == 0 || this[i - 1].text.isNotBlank() }
        .map { it.copy(endMs = null) }
        .withEnds()
    return merged.filter { it.text.isNotBlank() || it.endMs == null || it.endMs - it.startMs >= MIN_PAUSE_MS }
}

@Serializable
data class LrclibTrack(
    val id: Long,
    val trackName: String? = null,
    val artistName: String? = null,
    val albumName: String? = null,
    val duration: Double? = null,
    val instrumental: Boolean = false,
    val plainLyrics: String? = null,
    val syncedLyrics: String? = null,
)

object LyricsPicker {
    /** LRCLIB's own matching window for `duration`. */
    private const val TOLERANCE_S = 3.0

    /**
     * The synced version whose length is closest to what's on air: radio edits, album versions
     * and live recordings differ by more than lyrics timing can absorb. Without a known length,
     * the first (most relevant) synced result.
     */
    fun pickLrclib(results: List<LrclibTrack>, durationS: Double?): LrclibTrack? {
        val synced = results.filter { !it.syncedLyrics.isNullOrBlank() && !it.instrumental }
        if (durationS == null) return synced.firstOrNull()
        return synced.filter { it.duration != null && abs(it.duration - durationS) <= TOLERANCE_S }
            .minByOrNull { abs(it.duration!! - durationS) }
    }

    private val BRACKETS = Regex("""\s*[(\[][^)\]]*[)\]]""")

    /**
     * The title without bracketed parts, to retry with when the full title finds nothing: NPO adds
     * "(Albumversie)" or "(Live)", which LRCLIB's quoted title search then never matches.
     * Null when there is nothing to strip, or nothing would be left.
     */
    fun fallbackTitle(title: String): String? =
        title.replace(BRACKETS, " ").replace(Regex("""\s+"""), " ").trim()
            .takeIf { it.isNotEmpty() && it != title.trim() }

    fun fromLrclib(track: LrclibTrack): Lyrics? {
        track.syncedLyrics?.takeIf { it.isNotBlank() }?.let { lrc ->
            val lines = Lrc.parse(lrc).withoutShortPauses()
            if (lines.isNotEmpty()) return Lyrics(lines, synced = true)
        }
        return track.plainLyrics?.takeIf { it.isNotBlank() }?.let { plain ->
            Lyrics(plain.lines().map { LyricLine(0, null, it.trim()) }, synced = false)
        }
    }
}
