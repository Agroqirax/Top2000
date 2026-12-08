package nl.agroqirax.top2000.core.live

import java.io.ByteArrayOutputStream
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class IcyBurstTrimmerTest {
    // 8 kb/s = 1 byte per ms, so a block of 1000 audio bytes is 1 s and the numbers stay readable.
    private val metaint = 1_000
    private val kbps = 8

    /** Block [i]: audio bytes all `i`, then its metadata ([title] or none). */
    private fun block(i: Int, title: String? = null): ByteArray {
        val out = ByteArrayOutputStream()
        repeat(metaint) { out.write(i) }
        if (title == null) {
            out.write(0)
        } else {
            val text = "StreamTitle='$title';".toByteArray()
            val len = (text.size + 15) / 16
            out.write(len)
            out.write(text.copyOf(len * 16))
        }
        return out.toByteArray()
    }

    private fun stream(vararg blocks: ByteArray): ByteArray = blocks.fold(ByteArray(0)) { acc, b -> acc + b }

    /**
     * Sends the first [burst] bytes at once (in TCP-sized pieces), then the rest at the audio's
     * own pace: [live] bytes every [live] ms. The clock moves only while a read waits.
     */
    private class FakeIcecast(val data: ByteArray, val burst: Int, val live: Int = 250) {
        var nowMs = 0L
        var pos = 0

        fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (pos >= data.size) return -1
            val piece = if (pos < burst) minOf(length, 4_000, burst - pos) else minOf(length, live).also { nowMs += live }
            val n = minOf(piece, data.size - pos)
            data.copyInto(buffer, offset, pos, pos + n)
            pos += n
            return n
        }
    }

    private fun readAll(trimmer: IcyBurstTrimmer): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(700)
        while (true) {
            val n = trimmer.read(buf, 0, buf.size)
            if (n < 0) break
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    @Test
    fun skipsTheBurstAndKeepsTheNewestBlocks() {
        val blocks = (0 until 20).map { block(it, if (it == 0) "Queen - Bohemian Rhapsody" else null) }
        val all = stream(*blocks.toTypedArray())
        val burst = blocks.take(12).sumOf { it.size }
        val icecast = FakeIcecast(all, burst)
        val trimmer = IcyBurstTrimmer(icecast::read, metaint, kbps, keepMs = 2_000, nanoTime = { icecast.nowMs * 1_000_000 })

        val played = readAll(trimmer)

        // The burst's 12 blocks, then 0.75 s of live audio to tell its end (block 12, under way):
        // the 2 newest whole blocks are kept, so blocks 0..9 went.
        assertEquals(10_000, trimmer.skippedMs)
        // Blocks 10 and 11, and 750 bytes of block 12 (its audio is 1000 bytes).
        assertEquals(2_750, trimmer.behindMs)
        // The first block kept carries the title that was in block 0.
        val expected = stream(block(10, "Queen - Bohemian Rhapsody"), *blocks.drop(11).toTypedArray())
        assertContentEquals(expected, played)
    }

    @Test
    fun keepsALaterTitleWhereItWas() {
        val blocks = (0 until 16).map {
            block(it, when (it) { 0 -> "Old - Song"; 11 -> "New - Song"; else -> null })
        }
        val icecast = FakeIcecast(stream(*blocks.toTypedArray()), blocks.take(12).sumOf { it.size })
        val trimmer = IcyBurstTrimmer(icecast::read, metaint, kbps, keepMs = 2_000, nanoTime = { icecast.nowMs * 1_000_000 })

        val played = readAll(trimmer)

        assertContentEquals(stream(block(10, "Old - Song"), *blocks.drop(11).toTypedArray()), played)
    }

    @Test
    fun dropsNothingWithoutABurst() {
        // A network no faster than the audio: no lead builds up, so everything plays.
        val all = stream(*(0 until 6).map { block(it, if (it == 0) "A - B" else null) }.toTypedArray())
        val icecast = FakeIcecast(all, burst = 0)
        val trimmer = IcyBurstTrimmer(icecast::read, metaint, kbps, keepMs = 2_000, nanoTime = { icecast.nowMs * 1_000_000 })

        assertContentEquals(all, readAll(trimmer))
        assertEquals(0, trimmer.skippedMs)
    }

    @Test
    fun npoBlocksAreFourSeconds() {
        val trimmer = IcyBurstTrimmer({ _, _, _ -> -1 }, metaint = 32_000, bitrateKbps = 64)
        assertEquals(4_000, trimmer.blockMs)
        assertTrue(readAll(trimmer).isEmpty())
    }
}
