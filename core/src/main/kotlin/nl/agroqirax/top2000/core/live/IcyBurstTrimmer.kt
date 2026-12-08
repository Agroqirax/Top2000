package nl.agroqirax.top2000.core.live

import java.io.ByteArrayOutputStream

/**
 * Brings an Icecast stream close to live.
 *
 * Icecast answers a new listener with a burst of the audio it has queued (NPO: about 512 KiB, which
 * is 64 s of the 64 kb/s AAC stream and 22 s of the MP3), sent as fast as the network allows, and
 * then keeps pace with the broadcast. A player starts at the beginning of the burst, so it stays
 * that far behind for the whole connection.
 *
 * This reads the burst, keeps only its newest [keepMs] (rounded up to whole ICY blocks) and then
 * passes the stream through: playback starts that close to live, with that much buffered against
 * network hiccups.
 *
 * The burst doesn't arrive in one piece (TCP pauses it for a few hundred ms now and then), so its end
 * is where the audio received stops running ahead of the clock: once that lead hasn't grown by
 * [LEAD_STEP_MS] for [QUIET_MS]. On a network too slow to tell, it gives up after [MAX_TRIM_MS] and
 * plays on from there, further behind.
 *
 * It drops whole ICY blocks ([metaint] audio bytes and the metadata block after them), so the
 * framing stays where the player expects it. Icecast sends a title only at the start and when it
 * changes, so the newest dropped title moves into the first block kept.
 *
 * @param source the stream after its HTTP headers, read the way a `DataSource` is: returns the
 *   number of bytes read, or -1 at the end.
 * @param nanoTime a monotonic clock, in ns.
 */
class IcyBurstTrimmer(
    private val source: Source,
    private val metaint: Int,
    bitrateKbps: Int,
    keepMs: Long = DEFAULT_KEEP_MS,
    private val nanoTime: () -> Long = System::nanoTime,
) {
    fun interface Source {
        fun read(buffer: ByteArray, offset: Int, length: Int): Int
    }

    init {
        require(metaint > 0 && bitrateKbps > 0)
    }

    /** Audio bytes per millisecond. */
    private val bytesPerMs = bitrateKbps / 8.0

    /** Milliseconds of audio in one ICY block. */
    val blockMs: Long = (metaint / bytesPerMs).toLong()

    private val keepBlocks = ((keepMs + blockMs - 1) / blockMs).coerceAtLeast(1)

    /** How much of the burst was skipped, in ms of audio; set once the stream starts. */
    var skippedMs: Long = 0
        private set

    /**
     * How far behind the server's live edge playback starts, in ms of audio: what was kept of the
     * burst. Null until the stream starts.
     */
    var behindMs: Long? = null
        private set

    private var trimmed = false
    private var pending = ByteArray(0)
    private var pendingPos = 0

    fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (!trimmed) {
            trimmed = true
            pending = trim()
        }
        if (pendingPos < pending.size) {
            val n = minOf(length, pending.size - pendingPos)
            pending.copyInto(buffer, offset, pendingPos, pendingPos + n)
            pendingPos += n
            if (pendingPos == pending.size) pending = ByteArray(0).also { pendingPos = 0 }
            return n
        }
        return source.read(buffer, offset, length)
    }

    /** Reads up to the live edge; returns what to play first: the blocks kept and the block under way. */
    private fun trim(): ByteArray {
        val blocks = ArrayDeque<ByteArray>()
        val current = ByteArrayOutputStream(metaint + 1)
        var droppedMeta: ByteArray? = null
        var audioLeft = metaint
        var metaLeft = -1 // -1: the length byte is next (once the audio is in)

        fun completeBlock() {
            blocks.addLast(current.toByteArray())
            current.reset()
            audioLeft = metaint
            metaLeft = -1
            while (blocks.size > keepBlocks) {
                val dropped = blocks.removeFirst()
                if (dropped[metaint] != 0.toByte()) droppedMeta = dropped.copyOfRange(metaint, dropped.size)
                skippedMs += blockMs
            }
        }

        val chunk = ByteArray(CHUNK)
        val start = nanoTime()
        var audioBytes = 0L
        var markLead = Long.MIN_VALUE
        var markAt = start
        while (true) {
            val n = source.read(chunk, 0, CHUNK)
            if (n < 0) break
            var i = 0
            while (i < n) {
                when {
                    audioLeft > 0 -> {
                        val take = minOf(audioLeft, n - i)
                        current.write(chunk, i, take)
                        audioLeft -= take
                        audioBytes += take
                        i += take
                    }
                    metaLeft < 0 -> {
                        current.write(chunk[i].toInt())
                        metaLeft = (chunk[i].toInt() and 0xFF) * 16
                        i++
                        if (metaLeft == 0) completeBlock()
                    }
                    else -> {
                        val take = minOf(metaLeft, n - i)
                        current.write(chunk, i, take)
                        metaLeft -= take
                        i += take
                        if (metaLeft == 0) completeBlock()
                    }
                }
            }
            val now = nanoTime()
            val elapsedMs = (now - start) / 1_000_000
            val lead = (audioBytes / bytesPerMs).toLong() - elapsedMs
            if (lead >= markLead + LEAD_STEP_MS) {
                markLead = lead
                markAt = now
            } else if ((now - markAt) / 1_000_000 >= QUIET_MS) {
                break
            }
            if (elapsedMs >= MAX_TRIM_MS) break
        }

        val out = ByteArrayOutputStream(blocks.size * (metaint + 1) + current.size() + 512)
        blocks.forEachIndexed { index, block ->
            val meta = droppedMeta
            if (index == 0 && meta != null && block[metaint] == 0.toByte()) {
                out.write(block, 0, metaint)
                out.write(meta)
            } else {
                out.write(block)
            }
        }
        current.writeTo(out)
        val partialAudio = if (audioLeft > 0) metaint - audioLeft else metaint
        behindMs = blocks.size * blockMs + (partialAudio / bytesPerMs).toLong()
        return out.toByteArray()
    }

    companion object {
        /** Audio kept buffered: rides out network hiccups up to about this long. */
        const val DEFAULT_KEEP_MS = 8_000L
        const val LEAD_STEP_MS = 1_000L
        const val QUIET_MS = 700L
        const val MAX_TRIM_MS = 4_000L
        private const val CHUNK = 8_192
    }
}
