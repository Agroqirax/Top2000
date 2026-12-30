package nl.agroqirax.top2000.core.ads

import java.time.OffsetDateTime

/** NPO's HLS audio: packed AAC segments, whose times are in the playlist. */
object AudioSegments {
    /** The start of each AAC segment in a media [playlist] by its file name: epoch ms by the stream's timestamps. */
    fun starts(playlist: String): Map<String, Long> {
        val out = HashMap<String, Long>()
        var at: Double? = null
        var seconds = 0.0
        for (line in playlist.lineSequence().map(String::trim)) {
            when {
                line.startsWith(DATE) -> at = runCatching { OffsetDateTime.parse(line.substring(DATE.length)).toInstant().toEpochMilli().toDouble() }.getOrNull()
                line.startsWith(LENGTH) -> seconds = line.substring(LENGTH.length).substringBefore(',').toDoubleOrNull() ?: 0.0
                line.isEmpty() || line.startsWith("#") -> Unit
                else -> {
                    val start = at ?: continue
                    fileName(line).takeIf(::isAudio)?.let { out[it] = Math.round(start) }
                    at = start + seconds * 1000
                }
            }
        }
        return out
    }

    fun fileName(uri: String): String = uri.substringBefore('?').substringAfterLast('/')

    fun isAudio(fileName: String): Boolean = fileName.endsWith(".aac")

    /** Where the AAC starts in [segment]: after the ID3 tag that holds its timestamp. */
    fun audioStart(segment: ByteArray): Int {
        if (segment.size < 10 || segment[0] != 'I'.code.toByte() || segment[1] != 'D'.code.toByte() || segment[2] != '3'.code.toByte()) return 0
        val size = (6..9).fold(0) { sum, i -> (sum shl 7) or (segment[i].toInt() and 0x7f) }
        return (10 + size).coerceAtMost(segment.size)
    }

    private const val DATE = "#EXT-X-PROGRAM-DATE-TIME:"
    private const val LENGTH = "#EXTINF:"
}
