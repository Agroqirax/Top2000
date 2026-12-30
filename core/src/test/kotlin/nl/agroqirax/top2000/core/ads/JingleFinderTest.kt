package nl.agroqirax.top2000.core.ads

import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The jingles themselves aren't in the repository, so these use made-up sound. */
class JingleFinderTest {
    /** A different chord every 100 ms. */
    private fun tune(seed: Int, seconds: Int): FloatArray {
        val random = Random(seed)
        val chords = List(seconds * 10) { List(4) { random.nextInt(200, 3500) } }
        return FloatArray(seconds * Fingerprint.SAMPLE_RATE) { i ->
            chords[i / 800].sumOf { sin(2 * PI * it * i / Fingerprint.SAMPLE_RATE) }.toFloat() * 0.1f
        }
    }

    private fun lookup(h: Hashes) = h.hashes.indices.groupBy({ h.hashes[it] }, { h.frames[it] }).mapValues { it.value.toIntArray() }

    @Test
    fun `finds a tune where it is, also with noise`() {
        val tune = tune(1, 3)
        val noise = Random(2)
        val sound = tune(3, 4) + tune + tune(4, 4)
        for (i in sound.indices) sound[i] += (noise.nextFloat() - 0.5f) * 0.05f
        val best = JingleFinder().matches(Fingerprint.of(sound), lookup(Fingerprint.of(tune))).first()
        assertEquals(200, best.first, "4 s in")
        assertEquals(emptyList(), JingleFinder().matches(Fingerprint.of(tune(5, 10)), lookup(Fingerprint.of(tune))))
    }

    @Test
    fun `knows both jingles, and doesn't hear them in anything else`() {
        assertEquals(listOf(361, 301), Jingle.Kind.entries.map { k -> JingleFinder.known.getValue(k).values.sumOf { it.size } })
        assertEquals(emptyList(), JingleFinder().next(tune(6, 12), 0))
        assertEquals(emptyList(), JingleFinder().next(FloatArray(100), 0))
    }

    @Test
    fun `downsampling keeps the sound below 4 kHz only`() {
        fun stereo(hz: Int) = ShortArray(2 * 48_000) { (sin(2 * PI * hz * (it / 2) / 48_000) * 16_000).toInt().toShort() }
        fun level(x: FloatArray) = x.drop(100).dropLast(100).maxOf { Math.abs(it) }
        val low = Downsampler.toMono8k(stereo(1_000), 48_000, 2)!!
        assertEquals(8_000, low.size)
        assertTrue(level(low) > 0.45f)
        assertTrue(level(Downsampler.toMono8k(stereo(6_000), 48_000, 2)!!) < 0.02f)
        assertNull(Downsampler.toMono8k(ShortArray(10), 44_100, 2))
    }

    @Test
    fun `segment times from the playlist`() {
        val playlist = """
            #EXTM3U
            #EXT-X-PROGRAM-DATE-TIME:2026-12-30T19:56:24.960000Z
            #EXTINF:7.68, no desc
            a/audio-1.aac?hdntl=x
            #EXTINF:7.68, no desc
            audio-2.aac
            #EXTINF:7.68, no desc
            video-3.ts
        """.trimIndent()
        assertEquals(mapOf("audio-1.aac" to 1798660584960, "audio-2.aac" to 1798660592640), AudioSegments.starts(playlist))
        assertContentEquals(intArrayOf(10 + 130, 0), intArrayOf(
            AudioSegments.audioStart(byteArrayOf(73, 68, 51, 4, 0, 0, 0, 0, 1, 2) + ByteArray(200)),
            AudioSegments.audioStart(ByteArray(200)),
        ))
    }
}
