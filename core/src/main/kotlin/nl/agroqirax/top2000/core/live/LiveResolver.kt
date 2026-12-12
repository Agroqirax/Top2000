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
    /** NPO's id for this play (not the song): the same play listed again has the same id. */
    val playId: String? = null,
) {
    /** Tells plays apart, also one listed again with a corrected end. */
    val key: String get() = playId ?: "$start|$artist|$title"

    companion object {
        /** Newest first. Entries without a start time are dropped. */
        fun from(response: MiniplayerResponse): List<Play> =
            response.data?.radioTrackPlays?.data.orEmpty().mapNotNull { p ->
                val start = parseNpoLocalTime(p.from) ?: return@mapNotNull null
                Play(
                    npoId = p.radioTracks?.id,
                    artist = (p.artist ?: p.radioTracks?.artist).orEmpty().trim(),
                    title = (p.song ?: p.radioTracks?.name).orEmpty().trim(),
                    // NPO sends "" for no cover: then one is looked up elsewhere.
                    coverUrl = p.radioTracks?.coverUrl?.takeIf { it.isNotBlank() },
                    start = start,
                    end = parseNpoLocalTime(p.until),
                    chartSlug = p.cmsChartEditionPositions?.cmsChartEditions?.slug,
                    chartPosition = p.cmsChartEditionPositions?.position?.toIntOrNull(),
                    playId = p.id,
                )
            }.sortedByDescending { it.start }

        /**
         * [old] with [new] merged in, newest first, at most [cap]: the miniplayer lists only the
         * last few plays, so plays kept as they come in grow into a history. A play listed again
         * replaces its earlier copy (NPO corrects the predicted end).
         */
        fun merge(old: List<Play>, new: List<Play>, cap: Int): List<Play> {
            val byKey = LinkedHashMap<String, Play>()
            (new + old).forEach { byKey.putIfAbsent(it.key, it) }
            return byKey.values.sortedByDescending { it.start }.take(cap)
        }
    }
}

/** A programme on NPO Radio 2 ("De Wild in de Middag", or the Top 2000 itself), from the miniplayer API. */
data class Programme(
    val name: String,
    val presenters: List<String>,
    val imageUrl: String?,
    /** Epoch seconds. */
    val start: Long?,
    val end: Long?,
) {
    fun isOnAt(epochSeconds: Long): Boolean = (start ?: Long.MIN_VALUE) <= epochSeconds && epochSeconds < (end ?: Long.MAX_VALUE)

    companion object {
        /** The current and upcoming programmes, in order: the next takes over at its start without asking NPO again. */
        fun from(response: MiniplayerResponse): List<Programme> {
            val data = response.data ?: return emptyList()
            return (data.radioBroadcasts?.data.orEmpty() + data.upcomingBroadcasts?.data.orEmpty()).mapNotNull { b ->
                val name = (b.name ?: b.radioProgrammes?.name)?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                val photo = b.radioPhotoAssets ?: b.radioProgrammes?.radioPhotoAssets
                Programme(
                    name = name,
                    presenters = b.radioPresenters.mapNotNull { it.name?.trim()?.takeIf(String::isNotEmpty) },
                    // The largest: CoverUrls asks NPO's image CDN for the size each place shows.
                    imageUrl = photo?.url1200 ?: photo?.url600 ?: photo?.url360,
                    start = parseNpoLocalTime(b.from),
                    end = parseNpoLocalTime(b.until),
                )
            }
        }
    }
}

/**
 * What is on air at a moment in the broadcast.
 *
 * @property position Top 2000 position, or null outside the broadcast, for non-chart songs and
 *   between songs.
 * @property play the miniplayer entry being played, when NPO lists it.
 * @property confirmed true when NPO lists this song; false when it comes from the plan (NPO can't
 *   be reached, or time travel).
 * @property pending true while [position] comes from the plan and should start at [start].
 * @property start, end the song's times, epoch seconds on NPO's clock: the listener hears them
 *   [LiveDelay.LISTENER_MS] later.
 * @property upcoming between songs during the Top 2000: the position that comes next.
 */
data class OnAir(
    val position: Int?,
    val play: Play?,
    val confirmed: Boolean,
    val pending: Boolean,
    val start: Long?,
    val end: Long?,
    val anchor: LiveAnchor?,
    val source: Source = Source.NONE,
    val upcoming: Int? = null,
) {
    enum class Source {
        /** NPO's miniplayer. */
        NPO,

        /** The Top 2000 plan, when NPO can't tell. */
        PLAN,

        /** No song: talk, news, or nothing known. */
        NONE,
    }

    val hasSong: Boolean get() = position != null || play != null

    /** 0..1 through the current song at [at] (epoch seconds, NPO's clock), or null when unknown or not started yet. */
    fun progress(at: Long): Float? = progressMillis(at * 1000)

    /** [progress] at [atMillis] (epoch milliseconds), for a bar that moves smoothly. */
    fun progressMillis(atMillis: Long): Float? {
        val s = start ?: return null
        val e = end ?: return null
        if (pending || e <= s) return null
        return ((atMillis - s * 1000).toFloat() / ((e - s) * 1000)).coerceIn(0f, 1f)
    }
}

/**
 * Decides what's on air: what's played, not what's planned.
 *
 * 1. NPO's miniplayer: the newest song that has started. Once it ends it stays on for
 *    [HOLD_SECONDS] while nothing newer is listed, as NPO may list the next one late.
 * 2. No song: nothing (the app shows the programme then), with the next position in the Top 2000.
 * 3. During the Top 2000, when NPO can't be reached (or in time travel), the plan.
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
        if (play.chartPosition != null && (editionSlug == null || play.chartSlug == editionSlug)) {
            return play.chartPosition
        }
        return play.npoId?.let(positionsByNpoId::get)
    }

    /**
     * @param at the moment to resolve, epoch seconds on NPO's clock: for what the listener hears
     *   now, the app's time minus [LiveDelay.LISTENER_MS].
     * @param npoAvailable whether NPO answered recently; without it the plan fills in.
     */
    fun resolve(plays: List<Play>, at: Long, npoAvailable: Boolean = true): OnAir {
        val live = schedule.phaseAt(at) == Schedule.Phase.LIVE
        val anchor = if (live) anchorOf(plays, at) else null
        // Newest first: the first one that has started. In a crossfade that's the new song.
        val index = plays.indexOfFirst { it.start <= at + EARLY_SECONDS }
        val playing = plays.getOrNull(index)?.takeIf { p ->
            val end = p.end ?: (p.start + DEFAULT_LENGTH)
            // With a newer song listed this one is over at its end; without, NPO may not have
            // listed the next one yet.
            at < end + if (index > 0) 0 else HOLD_SECONDS
        }
        if (playing != null) {
            // Outside the broadcast a song in the list is just a radio song: no position.
            return OnAir(playing.takeIf { live }?.let(::positionOf), playing, confirmed = true, pending = false, playing.start, playing.end, anchor, OnAir.Source.NPO)
        }
        if (live && !npoAvailable) return fromPlan(plays, at, anchor)
        return OnAir(null, null, confirmed = false, pending = false, null, null, anchor, OnAir.Source.NONE, upcoming = if (live) upcoming(plays, at, anchor) else null)
    }

    /** The plan's song at [at], as the app did before NPO was asked: also between songs. */
    private fun fromPlan(plays: List<Play>, at: Long, anchor: LiveAnchor?): OnAir {
        val predictor = SchedulePredictor(schedule, anchor)
        var position = predictor.positionAt(at) ?: return OnAir(null, null, false, false, null, null, anchor)
        var pending = false
        // The anchor song has finished but the next one hasn't started: the DJ is talking.
        val anchorPlay = plays.firstOrNull()?.takeIf { anchor != null && it.start == anchor.actualStart }
        if (anchor != null && position == anchor.position && anchorPlay?.end != null && at >= anchorPlay.end) {
            schedule.next(position)?.let { position = it; pending = true }
        }
        val start = predictor.expectedStart(position)
        val end = schedule.next(position)?.let(predictor::expectedStart) ?: schedule.end
        return OnAir(position, null, confirmed = false, pending = pending || (start != null && start > at), start, end, anchor, OnAir.Source.PLAN)
    }

    /** Between songs: the position after the last one NPO listed, or by the plan. */
    private fun upcoming(plays: List<Play>, at: Long, anchor: LiveAnchor?): Int? {
        val last = plays.asSequence().filter { at - it.start in 0..ANCHOR_MAX_AGE }.firstNotNullOfOrNull(::positionOf)
        if (last != null) return schedule.next(last)
        val predictor = SchedulePredictor(schedule, anchor)
        val current = predictor.positionAt(at) ?: return null
        val started = predictor.expectedStart(current) ?: return current
        // Just planned to start: the presenter is introducing it. Longer ago: it's been played.
        return if (at - started < JUST_STARTED_SECONDS) current else schedule.next(current) ?: current
    }

    private fun anchorOf(plays: List<Play>, at: Long): LiveAnchor? = plays.asSequence()
        .filter { at - it.start in 0..ANCHOR_MAX_AGE }
        .firstNotNullOfOrNull { p -> positionOf(p)?.let { LiveAnchor(it, p.start) } }

    companion object {
        private const val EARLY_SECONDS = 1L
        private const val DEFAULT_LENGTH = 6 * 60L

        /**
         * How long a song that has ended stays on while NPO lists nothing newer. The miniplayer
         * lists a new song up to ~35 s late (measured 2026-12-08), and is asked every 10 s then:
         * up to ~45 s, of which the listener's delay ([LiveDelay.LISTENER_MS]) covers 30.
         */
        const val HOLD_SECONDS = 15L

        /** Anchors older than this say little about the current hour's drift. */
        private const val ANCHOR_MAX_AGE = 30 * 60L
        private const val JUST_STARTED_SECONDS = 2 * 60L
    }
}
