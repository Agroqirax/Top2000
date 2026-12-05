package nl.agroqirax.top2000.core.lyrics

import kotlinx.serialization.Serializable
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource
import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.abs

/** One line of lyrics; times in milliseconds from the start of the song (0 for unsynced lyrics). */
data class LyricLine(val startMs: Long, val endMs: Long?, val text: String)

enum class LyricsSource { LRCLIB, UNISON }

data class Lyrics(
    val lines: List<LyricLine>,
    val synced: Boolean,
    val source: LyricsSource,
    /** Unison asks to credit the submitter, and links to the song page by video id. */
    val submitter: String? = null,
    val submitterId: String? = null,
    val videoId: String? = null,
) {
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

/** TTML as served by Unison: `<p begin end>` per line, `<span>` per word. */
object Ttml {
    fun parse(xml: String): List<LyricLine> {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            // No DTDs or external entities: the XML comes from the network.
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            isExpandEntityReferences = false
        }
        val doc = factory.newDocumentBuilder().parse(InputSource(StringReader(xml)))
        val ps = doc.getElementsByTagNameNS("*", "p")
        val lines = ArrayList<LyricLine>()
        for (i in 0 until ps.length) {
            val p = ps.item(i) as Element
            val text = textOf(p).replace(WHITESPACE, " ").trim()
            if (text.isEmpty()) continue
            val begin = time(p.getAttribute("begin")) ?: continue
            lines += LyricLine(begin, time(p.getAttribute("end")), text)
        }
        return lines.sortedBy { it.startMs }
    }

    /** Text of [node], leaving out background-vocal and translation spans' markup but keeping their words. */
    private fun textOf(node: Node): String = buildString {
        val children = node.childNodes
        for (i in 0 until children.length) {
            val child = children.item(i)
            when (child.nodeType) {
                Node.TEXT_NODE, Node.CDATA_SECTION_NODE -> append(child.nodeValue)
                Node.ELEMENT_NODE -> append(textOf(child))
            }
        }
    }

    private val WHITESPACE = Regex("\\s+")

    /** "00:01:02.345", "01:02.345", "62.345", "62.345s" or "62345ms". */
    fun time(value: String?): Long? {
        val v = value?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (v.endsWith("ms")) return v.dropLast(2).toDoubleOrNull()?.toLong()
        if (v.endsWith("s")) return v.dropLast(1).toDoubleOrNull()?.let { (it * 1000).toLong() }
        val parts = v.split(':')
        val seconds = parts.last().toDoubleOrNull() ?: return null
        val minutes = parts.getOrNull(parts.size - 2)?.toLongOrNull() ?: 0
        val hours = parts.getOrNull(parts.size - 3)?.toLongOrNull() ?: 0
        return (hours * 3_600_000) + minutes * 60_000 + (seconds * 1000).toLong()
    }
}

private fun List<LyricLine>.withEnds(): List<LyricLine> =
    mapIndexed { i, line -> if (line.endMs == null) line.copy(endMs = getOrNull(i + 1)?.startMs) else line }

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

@Serializable
data class UnisonResponse(val success: Boolean = false, val data: UnisonLyrics? = null, val code: String? = null)

@Serializable
data class UnisonLyrics(
    val id: Long,
    val videoId: String? = null,
    val song: String? = null,
    val artist: String? = null,
    val lyrics: String? = null,
    val format: String? = null,
    val syncType: String? = null,
    val confidence: String? = null,
    val submitter: UnisonSubmitter? = null,
)

@Serializable
data class UnisonSubmitter(val keyId: String? = null, val displayName: String? = null)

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

    fun fromLrclib(track: LrclibTrack): Lyrics? {
        track.syncedLyrics?.takeIf { it.isNotBlank() }?.let { lrc ->
            // Empty lines are kept: they mark instrumental parts.
            val lines = Lrc.parse(lrc)
            if (lines.isNotEmpty()) return Lyrics(lines, synced = true, source = LyricsSource.LRCLIB)
        }
        return track.plainLyrics?.takeIf { it.isNotBlank() }?.let { plain ->
            Lyrics(plain.lines().map { LyricLine(0, null, it.trim()) }, synced = false, source = LyricsSource.LRCLIB)
        }
    }

    fun fromUnison(data: UnisonLyrics): Lyrics? {
        val body = data.lyrics?.takeIf { it.isNotBlank() } ?: return null
        val lines = when (data.format?.lowercase()) {
            "ttml" -> runCatching { Ttml.parse(body) }.getOrNull()
            "lrc" -> Lrc.parse(body)
            else -> null
        }?.takeIf { it.isNotEmpty() } ?: return null
        return Lyrics(
            lines,
            synced = true,
            source = LyricsSource.UNISON,
            submitter = data.submitter?.displayName,
            submitterId = data.submitter?.keyId,
            videoId = data.videoId,
        )
    }
}
