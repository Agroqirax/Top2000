package nl.agroqirax.top2000.core.ads

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * What a stretch of sound is recognised by, Shazam-like: pairs of peaks in its spectrogram. Each
 * hash holds two peaks' frequencies and the time between them, and [frames] when the first one is
 * ([Fingerprint.FRAME_MS] each). Peaks survive compression and other sounds mixed in, so the same
 * jingle gives many of the same hashes every time, at any bitrate.
 */
class Hashes(val hashes: IntArray, val frames: IntArray)

object Fingerprint {
    const val SAMPLE_RATE = 8_000
    const val FRAME_MS = 20L
    private const val HOP = 160
    private const val SIZE = 1024
    private const val BINS = SIZE / 2

    /** A peak is the loudest within this many frames and frequency bins around it. */
    private const val PEAK_FRAMES = 8
    private const val PEAK_BINS = 10
    private const val LOWEST_BIN = 9
    private const val MIN_LEVEL = 0.05f

    /** Each peak is paired with the next few, less than two seconds later. */
    private const val PAIRS = 8
    private const val MAX_GAP = 100

    private val window = FloatArray(SIZE) { (0.5 - 0.5 * cos(2 * PI * it / (SIZE - 1))).toFloat() }
    private val cosines = FloatArray(BINS) { cos(2 * PI * it / SIZE).toFloat() }
    private val sines = FloatArray(BINS) { -sin(2 * PI * it / SIZE).toFloat() }

    /** The hashes of [samples], mono at [SAMPLE_RATE], -1..1. */
    fun of(samples: FloatArray): Hashes {
        if (samples.size < SIZE) return Hashes(IntArray(0), IntArray(0))
        val levels = spectrogram(samples)
        val highest = highestAround(levels)
        val peakFrames = ArrayList<Int>()
        val peakBins = ArrayList<Int>()
        for (t in levels.indices) for (f in LOWEST_BIN until BINS) {
            if (levels[t][f] > MIN_LEVEL && levels[t][f] == highest[t][f]) {
                peakFrames += t
                peakBins += f
            }
        }
        val hashes = ArrayList<Int>()
        val frames = ArrayList<Int>()
        for (i in peakFrames.indices) for (j in i + 1..minOf(i + PAIRS, peakFrames.lastIndex)) {
            val gap = peakFrames[j] - peakFrames[i]
            if (gap !in 1 until MAX_GAP) continue
            hashes += (peakBins[i] shl 16) or (peakBins[j] shl 7) or gap
            frames += peakFrames[i]
        }
        return Hashes(hashes.toIntArray(), frames.toIntArray())
    }

    private fun spectrogram(x: FloatArray): Array<FloatArray> {
        val re = FloatArray(SIZE)
        val im = FloatArray(SIZE)
        return Array((x.size - SIZE) / HOP + 1) { t ->
            for (i in 0 until SIZE) re[i] = x[t * HOP + i] * window[i]
            im.fill(0f)
            fft(re, im)
            FloatArray(BINS) { sqrt(re[it] * re[it] + im[it] * im[it]) }
        }
    }

    /** For every point the highest level within [PEAK_FRAMES] and [PEAK_BINS] of it. */
    private fun highestAround(levels: Array<FloatArray>): Array<FloatArray> {
        val inBins = Array(levels.size) { t ->
            FloatArray(BINS) { f ->
                var m = 0f
                for (g in maxOf(0, f - PEAK_BINS)..minOf(BINS - 1, f + PEAK_BINS)) if (levels[t][g] > m) m = levels[t][g]
                m
            }
        }
        return Array(levels.size) { t ->
            val out = FloatArray(BINS)
            for (u in maxOf(0, t - PEAK_FRAMES)..minOf(levels.lastIndex, t + PEAK_FRAMES)) {
                val row = inBins[u]
                for (f in 0 until BINS) if (row[f] > out[f]) out[f] = row[f]
            }
            out
        }
    }

    /** In-place radix-2 FFT of [SIZE] points. */
    private fun fft(re: FloatArray, im: FloatArray) {
        var j = 0
        for (i in 1 until SIZE) {
            var bit = SIZE shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                re[i] = re[j].also { re[j] = re[i] }
                im[i] = im[j].also { im[j] = im[i] }
            }
        }
        var length = 2
        while (length <= SIZE) {
            val half = length / 2
            val step = SIZE / length
            for (start in 0 until SIZE step length) for (k in 0 until half) {
                val a = start + k
                val b = a + half
                val wr = cosines[k * step]
                val wi = sines[k * step]
                val tr = re[b] * wr - im[b] * wi
                val ti = re[b] * wi + im[b] * wr
                re[b] = re[a] - tr
                im[b] = im[a] - ti
                re[a] += tr
                im[a] += ti
            }
            length *= 2
        }
    }
}

/** Brings 16-bit sound at a multiple of 8 kHz (NPO's is 48) down to mono at [Fingerprint.SAMPLE_RATE]. */
object Downsampler {
    private const val CUTOFF_HZ = 3_800.0

    /** [pcm] has [channels] interleaved. Null for a rate this can't bring down. */
    fun toMono8k(pcm: ShortArray, rate: Int, channels: Int): FloatArray? {
        if (rate % Fingerprint.SAMPLE_RATE != 0 || channels < 1) return null
        val mono = FloatArray(pcm.size / channels) { i ->
            var sum = 0
            for (c in 0 until channels) sum += pcm[i * channels + c]
            sum / (32768f * channels)
        }
        val factor = rate / Fingerprint.SAMPLE_RATE
        if (factor == 1) return mono
        val taps = lowPass(rate, half = 8 * factor)
        val half = taps.size / 2
        return FloatArray(mono.size / factor) { i ->
            val centre = i * factor
            var sum = 0f
            for (k in taps.indices) {
                val at = centre + k - half
                if (at in mono.indices) sum += mono[at] * taps[k]
            }
            sum
        }
    }

    private fun lowPass(rate: Int, half: Int): FloatArray {
        val fc = CUTOFF_HZ / rate
        val taps = DoubleArray(2 * half + 1) { i ->
            val n = i - half
            val sinc = if (n == 0) 2 * fc else sin(2 * PI * fc * n) / (PI * n)
            sinc * (0.54 + 0.46 * cos(PI * n / half))
        }
        val sum = taps.sum()
        return FloatArray(taps.size) { (taps[it] / sum).toFloat() }
    }
}
