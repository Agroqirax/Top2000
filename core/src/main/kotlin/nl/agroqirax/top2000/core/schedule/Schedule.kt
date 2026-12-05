package nl.agroqirax.top2000.core.schedule

import nl.agroqirax.top2000.core.npo.AMSTERDAM
import java.time.Instant
import java.time.ZoneId

/**
 * Planned broadcast schedule of one edition. NPO publishes the plan together with the list
 * (~Dec 15) and never updates it. It is very accurate: in 2025 the actual start differed from
 * the plan by a median of 0.7 min (p90 1.7 min), because the show is locked to the clock every
 * hour. Countdowns, notifications and widgets therefore work offline from this plan.
 *
 * @param plannedByPosition epoch seconds per position (index 0 = position 1); ≤ 0 means unknown.
 */
class Schedule(plannedByPosition: LongArray) {
    private val planned = plannedByPosition.copyOf()

    /** Positions in broadcast order (earliest planned first; normally 2000 → 1). */
    val order: IntArray = planned.indices
        .filter { planned[it] > 0 }
        .sortedBy { planned[it] }
        .map { it + 1 }
        .toIntArray()

    private val rank = IntArray(planned.size) { -1 }.also { r -> order.forEachIndexed { i, pos -> r[pos - 1] = i } }

    val isEmpty: Boolean get() = order.isEmpty()
    val size: Int get() = planned.size

    /** Planned start of the first song, or null without a schedule. */
    val start: Long? = order.firstOrNull()?.let { planned[it - 1] }

    /** Planned start of the last song. */
    val lastStart: Long? = order.lastOrNull()?.let { planned[it - 1] }

    /** When the broadcast is considered over: last start + [END_GRACE_SECONDS]. */
    val end: Long? = lastStart?.plus(END_GRACE_SECONDS)

    fun planned(position: Int): Long? = planned.getOrNull(position - 1)?.takeIf { it > 0 }

    /** Index of [position] in broadcast order, or -1 if it has no planned time. */
    fun rankOf(position: Int): Int = rank.getOrElse(position - 1) { -1 }

    /** The position broadcast after [position]. */
    fun next(position: Int): Int? = rankOf(position).takeIf { it >= 0 }?.let { order.getOrNull(it + 1) }

    /** The position broadcast before [position]. */
    fun previous(position: Int): Int? = rankOf(position).takeIf { it > 0 }?.let { order.getOrNull(it - 1) }

    fun phaseAt(epochSeconds: Long): Phase = when {
        start == null -> Phase.UNSCHEDULED
        epochSeconds < start -> Phase.BEFORE
        epochSeconds < end!! -> Phase.LIVE
        else -> Phase.AFTER
    }

    enum class Phase { UNSCHEDULED, BEFORE, LIVE, AFTER }

    companion object {
        /** #1 (usually Bohemian Rhapsody, ~6 min) starts ~23:51; the show ends at midnight. */
        const val END_GRACE_SECONDS = 10 * 60L
    }
}

/** An observed actual start of a chart position (from the miniplayer or the ICY stream title). */
data class LiveAnchor(val position: Int, val actualStart: Long)

/**
 * Expected start times = plan + live drift. The drift (actual − planned of the most recent
 * anchor) is applied only to later songs in the same clock hour: the show resyncs to the plan
 * every hour, so the drift does not carry over.
 */
class SchedulePredictor(
    val schedule: Schedule,
    val anchor: LiveAnchor? = null,
    private val zone: ZoneId = AMSTERDAM,
) {
    /** Seconds the broadcast runs late (+) or early (−) in the anchor's hour. */
    val drift: Long = anchor?.let { a -> schedule.planned(a.position)?.let { a.actualStart - it } } ?: 0L

    fun expectedStart(position: Int): Long? {
        val plan = schedule.planned(position) ?: return null
        val a = anchor ?: return plan
        if (position == a.position) return a.actualStart
        val anchorPlan = schedule.planned(a.position) ?: return plan
        val after = schedule.rankOf(position) > schedule.rankOf(a.position)
        return if (after && clockHour(plan) == clockHour(anchorPlan)) plan + drift else plan
    }

    /** The position on air at [epochSeconds], or null before the start / after the end. */
    fun positionAt(epochSeconds: Long): Int? {
        if (schedule.phaseAt(epochSeconds) != Schedule.Phase.LIVE) return null
        var current: Int? = null
        for (pos in schedule.order) {
            val s = expectedStart(pos) ?: continue
            if (s <= epochSeconds) current = pos else if (s - epochSeconds > MAX_DRIFT_SECONDS) break
        }
        return current
    }

    /** 0..1 progress of [position] at [epochSeconds], based on the next song's expected start. */
    fun progress(position: Int, epochSeconds: Long): Float? {
        val s = expectedStart(position) ?: return null
        val e = schedule.next(position)?.let(::expectedStart) ?: schedule.end ?: return null
        if (e <= s) return null
        return ((epochSeconds - s).toFloat() / (e - s)).coerceIn(0f, 1f)
    }

    private fun clockHour(epochSeconds: Long): Long {
        val offset = zone.rules.getOffset(Instant.ofEpochSecond(epochSeconds)).totalSeconds
        return Math.floorDiv(epochSeconds + offset, 3600L)
    }

    companion object {
        /** Typical uncertainty of an expected start (≈ p90 of 2025's plan-vs-actual error). */
        const val UNCERTAINTY_SECONDS = 120L
        private const val MAX_DRIFT_SECONDS = 30 * 60L
    }
}
