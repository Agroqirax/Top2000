package nl.agroqirax.top2000.core.ads

import java.nio.ByteBuffer
import java.util.Base64

/**
 * Finds the jingles around the ads in the sound of NPO Radio 2, given piece by piece in order.
 * It knows them by their [Fingerprint] only, not the sound itself.
 */
class JingleFinder {
    /** The end of what came before: a jingle may run on into the next piece. */
    private var tail = FloatArray(0)
    private var tailEnd = Long.MIN_VALUE

    /**
     * The jingles in [samples] (mono at [Fingerprint.SAMPLE_RATE]), which start at [at] (epoch ms),
     * and in what came just before. One may be found twice, a few ms apart.
     */
    fun next(samples: FloatArray, at: Long): List<Jingle> {
        // Not the piece after the last one: a jump, or one was missed.
        if (Math.abs(at - tailEnd) > GAP_MS) tail = FloatArray(0)
        val sound = tail + samples
        val start = at - tail.size * 1000L / Fingerprint.SAMPLE_RATE
        tail = sound.copyOfRange(maxOf(0, sound.size - TAIL), sound.size)
        tailEnd = at + samples.size * 1000L / Fingerprint.SAMPLE_RATE

        val heard = Fingerprint.of(sound)
        val found = Jingle.Kind.entries.flatMap { kind -> matches(heard, known.getValue(kind)).map { (frame, hits) -> Triple(kind, frame, hits) } }
        // The two sound alike in part: the better match counts.
        return found.filter { (_, frame, hits) -> found.none { Math.abs(it.second - frame) < APART && it.third > hits } }
            .map { (kind, frame, _) -> Jingle(kind, start + frame * Fingerprint.FRAME_MS) }
    }

    /** The frames where [jingle] starts in [heard], with how many of its hashes are there. */
    internal fun matches(heard: Hashes, jingle: Map<Int, IntArray>): List<Pair<Int, Int>> {
        val counts = HashMap<Int, Int>()
        for (i in heard.hashes.indices) {
            for (frame in jingle[heard.hashes[i]] ?: continue) counts.merge(heard.frames[i] - frame, 1, Int::plus)
        }
        // A frame may fall just before or after where it did in the known one.
        val hits = counts.keys.map { it to (-1..1).sumOf { d -> counts[it + d] ?: 0 } }.filter { it.second >= MIN_HITS }
        return hits.sortedByDescending { it.second }.fold(emptyList()) { best, m ->
            if (best.any { Math.abs(it.first - m.first) < APART }) best else best + m
        }
    }

    companion object {
        /** Seconds of sound kept: longer than a jingle. */
        private const val TAIL = 9 * Fingerprint.SAMPLE_RATE / 2
        private const val GAP_MS = 100L

        /** Two matches this close (frames) are the same jingle. */
        private const val APART = 100

        /**
         * Of the 361 and 301 known hashes. In the broadcast of 2026-12-30, 21:00 to 0:00, a jingle
         * that wasn't used to choose the hashes had at least 45, and anything else at most 25.
         */
        internal const val MIN_HITS = 30

        /** Each hash (4 bytes) with the frame it's in, plus 5 (1 byte): those in at least 3 of 7 recordings of the jingle. */
        private fun decode(data: String): Map<Int, IntArray> {
            val bytes = ByteBuffer.wrap(Base64.getDecoder().decode(data))
            val out = HashMap<Int, IntArray>()
            while (bytes.hasRemaining()) out.merge(bytes.int, intArrayOf((bytes.get().toInt() and 0xff) - 5), IntArray::plus)
            return out
        }

        internal val known: Map<Jingle.Kind, Map<Int, IntArray>> by lazy {
            mapOf(Jingle.Kind.OPEN to decode(OPEN), Jingle.Kind.CLOSE to decode(CLOSE))
        }

        private const val OPEN =
        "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"

        private const val CLOSE =
        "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" +
        "AejFAjIB6NIDMgHo4oEyAerlgRk="
    }
}
