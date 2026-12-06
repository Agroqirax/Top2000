package nl.agroqirax.top2000.core.live

import nl.agroqirax.top2000.core.npo.MiniplayerResponse
import nl.agroqirax.top2000.core.npo.parseNpoLocalTime
import nl.agroqirax.top2000.core.schedule.LiveAnchor
import nl.agroqirax.top2000.core.schedule.Schedule
import nl.agroqirax.top2000.core.schedule.SchedulePredictor

/** One song NPO Radio 2 played (or is playing), from the miniplayer API. */
data class Play(
    val npoId: String?,
    val artist: String,
    val title: String,
    val coverUrl: String?,
    /** Actual start, epoch seconds. */
    val start: Long,
    /** Expected end (start + track duration), epoch seconds. */
    val end: Long?,
    val chartSlug: String?,
    val chartPosition: Int?,
) {
    companion object {
        /** Newest first. Entries without a start time are dropped. */
        fun from(response: MiniplayerResponse): List<Play> =
            response.data?.radioTrackPlays?.data.orEmpty().mapNotNull { p ->
                val start = parseNpoLocalTime(p.from) ?: return@mapNotNull null
                Play(
                    npoId = p.radioTracks?.id,
                    artist = (p.artist ?: p.radioTracks?.artist).orEmpty().trim(),
                    title = (p.song ?: p.radioTracks?.name).orEmpty().trim(),
                    coverUrl = p.radioTracks?.coverUrl,
                    start = start,
                    end = parseNpoLocalTime(p.until),
                    chartSlug = p.cmsChartEditionPositions?.cmsChartEditions?.slug,
                    chartPosition = p.cmsChartEditionPositions?.position?.toIntOrNull(),
                )
            }.sortedByDescending { it.start }
    }
}

/**
 * What is on air right now.
 *
 * @property position Top 2000 position, or null outside the broadcast / for non-chart songs.
 * @property play the miniplayer entry being played, when the miniplayer confirms it.
 * @property confirmed true when NPO's miniplayer says this song is playing; false when it is
 *   derived from the plan (offline, or between songs while the DJ talks).
 * @property pending true while the current song has ended and [position] is the next one, which
 *   should start at [start].
 */
data class OnAir(
    val position: Int?,
    val play: Play?,
    val confirmed: Boolean,
    val pending: Boolean,
    val start: Long?,
    val end: Long?,
    val anchor: LiveAnchor?,
) {
    /** 0..1 through the current song at [now] (epoch seconds), or null when unknown or not started yet. */
    fun progress(now: Long): Float? = progressMillis(now * 1000)

    /** [progress] at [nowMillis] (epoch milliseconds), for a bar that moves smoothly. */
    fun progressMillis(nowMillis: Long): Float? {
        val s = start ?: return null
        val e = end ?: return null
        if (pending || e <= s) return null
        return ((nowMillis - s * 1000).toFloat() / ((e - s) * 1000)).coerceIn(0f, 1f)
    }
}

/**
 * Combines the edition's plan with the miniplayer's recent plays.
 *
 * @param positionsByNpoId this edition's positions by every NPO track id known for each song,
 *   for plays that lack the chart position.
 */
class LiveResolver(
    private val schedule: Schedule,
    private val editionSlug: String?,
    private val positionsByNpoId: Map<String, Int>,
) {
    /** The Top 2000 position of [play] in this edition, or null. */
    fun positionOf(play: Play): Int? {
        if (play.chartPosition != null && play.chartSlug != null) {
            return play.chartPosition.takeIf { play.chartSlug == editionSlug }
        }
        return play.npoId?.let(positionsByNpoId::get)
    }

    fun resolve(plays: List<Play>, now: Long): OnAir {
        val live = schedule.phaseAt(now) == Schedule.Phase.LIVE
        val latest = plays.firstOrNull()
        val playing = latest?.takeIf { now >= it.start - EARLY_SECONDS && now < (it.end ?: (it.start + DEFAULT_LENGTH)) + GRACE_SECONDS }
        if (!live) {
            return OnAir(null, playing, confirmed = playing != null, pending = false, playing?.start, playing?.end, null)
        }

        val anchor = plays.asSequence()
            .filter { now - it.start in 0..ANCHOR_MAX_AGE }
            .firstNotNullOfOrNull { p -> positionOf(p)?.let { LiveAnchor(it, p.start) } }
        val predictor = SchedulePredictor(schedule, anchor)

        val playingPosition = playing?.let(::positionOf)
        if (playing != null && playingPosition != null) {
            return OnAir(playingPosition, playing, confirmed = true, pending = false, playing.start, playing.end, anchor)
        }

        var position = predictor.positionAt(now) ?: return OnAir(null, playing, playing != null, false, null, null, anchor)
        var pending = false
        // The anchor song has finished but the next one hasn't started: the DJ is talking.
        val anchorPlay = latest?.takeIf { anchor != null && it.start == anchor.actualStart }
        if (anchor != null && position == anchor.position && anchorPlay?.end != null && now >= anchorPlay.end) {
            schedule.next(position)?.let { position = it; pending = true }
        }
        val start = predictor.expectedStart(position)
        val end = schedule.next(position)?.let(predictor::expectedStart) ?: schedule.end
        return OnAir(position, null, confirmed = false, pending = pending || (start != null && start > now), start, end, anchor)
    }

    private companion object {
        const val EARLY_SECONDS = 5L
        const val GRACE_SECONDS = 20L
        const val DEFAULT_LENGTH = 6 * 60L
        /** Anchors older than this say little about the current hour's drift. */
        const val ANCHOR_MAX_AGE = 30 * 60L
    }
}
