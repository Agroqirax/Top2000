package nl.agroqirax.top2000.data.live

import android.os.SystemClock
import android.util.Log
import nl.agroqirax.top2000.data.repo.TrackLookup
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import nl.agroqirax.top2000.core.live.LiveDelay
import nl.agroqirax.top2000.core.live.LiveResolver
import nl.agroqirax.top2000.core.live.Programme
import nl.agroqirax.top2000.core.live.OnAir
import nl.agroqirax.top2000.core.live.Play
import nl.agroqirax.top2000.core.schedule.Schedule
import nl.agroqirax.top2000.data.AppClock
import kotlinx.coroutines.flow.transformLatest
import nl.agroqirax.top2000.data.covers.CoverRepository
import nl.agroqirax.top2000.data.db.AppDatabase
import nl.agroqirax.top2000.data.db.EditionEntity
import nl.agroqirax.top2000.data.db.TimelineRow
import nl.agroqirax.top2000.data.net.NpoClient

/** The newest edition, ready for live lookups. */
class LiveEdition(
    val edition: EditionEntity,
    val rows: List<TimelineRow>,
    val schedule: Schedule,
    val resolver: LiveResolver,
) {
    val byPosition: Map<Int, TimelineRow> = rows.associateBy { it.position }

    fun upNext(position: Int, count: Int): List<TimelineRow> = buildList {
        var p = schedule.next(position)
        while (p != null && size < count) {
            byPosition[p]?.let(::add)
            p = schedule.next(p)
        }
    }

    /** The [count] songs before [position] in broadcast order, oldest first. */
    fun justPlayed(position: Int, count: Int): List<TimelineRow> = buildList {
        var p = schedule.previous(position)
        while (p != null && size < count) {
            byPosition[p]?.let { add(0, it) }
            p = schedule.previous(p)
        }
    }
}

enum class PlaybackStatus { STOPPED, BUFFERING, PLAYING }

/**
 * What NPO Radio 2 is playing as the listener hears it (see [LiveDelay]), for the UI, the media
 * notification, the tile and widgets.
 */
data class NowPlaying(
    val edition: EditionEntity? = null,
    val phase: Schedule.Phase = Schedule.Phase.UNSCHEDULED,
    val onAir: OnAir? = null,
    /** The Top 2000 entry on air (or about to start, see [OnAir.pending]). */
    val row: TimelineRow? = null,
    /** Our track id, also for radio songs outside the Top 2000 that we know. */
    val trackId: String? = null,
    /** What to show: the song's, or with [isProgramme] the programme's (its presenters as the artist). */
    val artist: String? = null,
    val title: String? = null,
    val coverUrl: String? = null,
    /** No song is on, and [title] names the programme. */
    val isProgramme: Boolean = false,
    /** The programme on air, when NPO said. */
    val programme: Programme? = null,
    /** Coming up in the Top 2000; between songs it starts with the next one. */
    val upNext: List<TimelineRow> = emptyList(),
    /** The songs before [row] (or before the next one), oldest first. */
    val justPlayed: List<TimelineRow> = emptyList(),
) {
    val position: Int? get() = onAir?.position
    val hasSong: Boolean get() = title != null && !isProgramme
}

/**
 * What's on, from NPO's miniplayer API (and the local plan when NPO can't be reached during the
 * Top 2000; see [LiveResolver]), at the moment of the broadcast the listener hears:
 * [LiveDelay.LISTENER_MS] ago, whether they listen, watch or neither. Between songs it shows the
 * programme NPO lists.
 *
 * The miniplayer lists a song once it starts, up to ~35 s late (NPO's CDN caches it for 30 s), so
 * it's asked once per song, timed for just after the current one's expected end, and then every
 * [MIN_INTERVAL_MS] until the next one is listed or it's clearly talk. As the listener is 30 s
 * behind, the next song is usually listed by the time they hear it start. Only while the app is
 * visible or something plays; everything else (widgets, notifications) runs on the plan alone.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class NowPlayingRepository(
    private val db: AppDatabase,
    private val npo: NpoClient,
    private val covers: CoverRepository,
    private val clock: AppClock,
    private val scope: CoroutineScope,
    private val tracks: TrackLookup,
) {
    /** The app has a visible activity. */
    val foreground = MutableStateFlow(false)

    /** Set by the playback service. */
    val playback = MutableStateFlow(PlaybackStatus.STOPPED)

    /** Set by the visual radio while it plays (the audio stream is paused then). */
    val videoPlaying = MutableStateFlow(false)

    /**
     * For diagnostics, set by whichever player plays: how far (ms) behind the stream's timestamps
     * it plays, which should be [LiveDelay.PLAYER_MS]. Null while neither plays.
     */
    val playerOffsetMs = MutableStateFlow<Long?>(null)

    /** Debug builds: a pretend midnight (epoch ms, as heard) to try the New Year countdown with. */
    val newYearTest = MutableStateFlow<Long?>(null)

    private val _plays = MutableStateFlow<List<Play>>(emptyList())

    /** NPO's recent plays as last fetched, newest first. */
    val plays: StateFlow<List<Play>> = _plays.asStateFlow()

    private val _history = MutableStateFlow<List<Play>>(emptyList())

    /**
     * Every play NPO listed since the app started, newest first (at most [HISTORY]): the
     * miniplayer only lists the last few. In memory only, from the requests made anyway.
     */
    val history: StateFlow<List<Play>> = _history.asStateFlow()

    private val _programmes = MutableStateFlow<List<Programme>>(emptyList())

    /** The current and upcoming programmes as last fetched. */
    val programmes: StateFlow<List<Programme>> = _programmes.asStateFlow()

    /** When the miniplayer was last asked and what went wrong, if anything (for diagnostics). */
    val lastFetch = MutableStateFlow<FetchInfo?>(null)
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private var lastFetchElapsed = 0L

    /** When NPO last answered (elapsedRealtime), 0 never: without a recent answer the plan fills in. */
    @Volatile
    private var lastSuccessElapsed = 0L
    /** The edition [tracks] last answered for (see compute). */
    private var tracksOf: EditionEntity? = null

    val liveEdition: StateFlow<LiveEdition?> = db.editions().observeLatest().flatMapLatest { edition ->
        if (edition == null) {
            flowOf(null)
        } else {
            val positions = flow { emit(db.charts().npoPositions(edition.year).associate { it.npoId to it.position }) }
            combine(db.charts().timeline(edition.year), positions) { rows, byNpoId ->
                val planned = LongArray(rows.maxOfOrNull { it.position } ?: 0)
                rows.forEach { r -> r.plannedTime?.let { planned[r.position - 1] = it } }
                val schedule = Schedule(planned)
                LiveEdition(edition, rows, schedule, LiveResolver(schedule, edition.slug, byNpoId))
            }
        }
    }.stateIn(scope, SharingStarted.WhileSubscribed(10_000), null)

    // Every second: a song listed ahead of the listener takes over the moment they hear it start.
    val state: StateFlow<NowPlaying> = combine(liveEdition, _plays, _programmes, clock.ticks(1_000)) { le, ps, pr, _ -> Triple(le, ps, pr) }
        .mapLatest { (le, ps, pr) -> compute(le, ps, pr, clock.heard()) }
        // Only changes go on: each one cancels a cover lookup still under way.
        .distinctUntilChanged()
        // A song NPO has no cover for: shown at once, then again with the one looked up (after
        // that, compute has it from the cache).
        .transformLatest { np ->
            emit(np)
            withCover(np)?.let { emit(it) }
        }
        .distinctUntilChanged()
        .stateIn(scope, SharingStarted.WhileSubscribed(10_000), NowPlaying())

    init {
        scope.launch {
            combine(foreground, playback) { fg, pb -> fg || pb != PlaybackStatus.STOPPED }
                .distinctUntilChanged()
                .collectLatest { active -> if (active) pollLoop() }
        }
    }

    /** A one-off answer for widgets and the tile, without keeping flows alive. */
    suspend fun snapshot(): NowPlaying = compute(edition(), _plays.value, _programmes.value, clock.heard()).let { withCover(it) ?: it }

    /** [np] with a cover looked up (see [CoverRepository]) when it's a song NPO has none for; null otherwise. */
    private suspend fun withCover(np: NowPlaying): NowPlaying? {
        if (!np.hasSong || np.coverUrl != null) return null
        val url = covers.cover(np.artist ?: return null, np.title ?: return null) ?: return null
        return np.copy(coverUrl = url)
    }

    /** The newest edition, loading it if nothing is observing it right now. */
    suspend fun edition(): LiveEdition? =
        liveEdition.value ?: withTimeoutOrNull(5_000) { liveEdition.filterNotNull().first() }

    /** Asks NPO again now (still no more often than every [MIN_INTERVAL_MS]); only while polling is active. */
    fun checkNow() {
        wake.trySend(Unit)
    }

    private suspend fun pollLoop() {
        var failures = 0
        while (true) {
            val sinceLast = SystemClock.elapsedRealtime() - lastFetchElapsed
            if (sinceLast < MIN_INTERVAL_MS) delay(MIN_INTERVAL_MS - sinceLast)
            // Time travel replays an old broadcast: today's plays would only confuse it.
            if (clock.offsetSeconds == 0L) {
                lastFetchElapsed = SystemClock.elapsedRealtime()
                runCatching { npo.miniplayer() }
                    .onSuccess {
                        lastSuccessElapsed = SystemClock.elapsedRealtime()
                        _programmes.value = Programme.from(it)
                        _plays.value = Play.from(it)
                        _history.value = Play.merge(_history.value, _plays.value, HISTORY)
                        failures = 0
                        lastFetch.value = FetchInfo(System.currentTimeMillis(), null)
                    }
                    .onFailure {
                        failures++
                        lastFetch.value = FetchInfo(System.currentTimeMillis(), it.toString())
                        Log.w(TAG, "Miniplayer failed ($failures)", it)
                    }
            }
            withTimeoutOrNull(nextDelayMs(failures)) { wake.receive() }
        }
    }

    /** Timed by NPO's clock (the real one), not the listener's: NPO lists songs as they start. */
    private fun nextDelayMs(failures: Int): Long {
        if (failures > 0) return (30_000L shl (failures - 1).coerceAtMost(4)).coerceAtMost(300_000L)
        val now = System.currentTimeMillis() / 1000
        val end = _plays.value.firstOrNull()?.end
        return when {
            // Just after the newest song's expected end, when the next one may be listed.
            end != null && end > now -> ((end - now + LISTED_AFTER_END_SECONDS) * 1000).coerceIn(MIN_INTERVAL_MS, MAX_INTERVAL_MS)
            // Ended, and nothing newer listed yet: NPO lists the next song late, or it's talk.
            end != null && now - end < CATCH_UP_SECONDS -> MIN_INTERVAL_MS
            // Talk, news, or nothing known: as often as NPO's cache refreshes.
            else -> TALK_INTERVAL_MS
        }
    }

    /** What's on at [at], the broadcast moment the listener hears (epoch seconds, NPO's clock). */
    private suspend fun compute(le: LiveEdition?, ps: List<Play>, programmes: List<Programme>, at: Long): NowPlaying {
        // Time travel replays an old broadcast: today's plays and programmes don't belong in it.
        val realTime = clock.offsetSeconds == 0L
        val plays = if (realTime) ps else emptyList()
        val npoAvailable = realTime && lastSuccessElapsed > 0 && SystemClock.elapsedRealtime() - lastSuccessElapsed < NPO_FRESH_MS
        val resolver = le?.resolver ?: LiveResolver(Schedule(LongArray(0)), null, emptyMap())
        val resolved = resolver.resolve(plays, at, npoAvailable)
        val row = resolved.position?.let { le?.byPosition?.get(it) }
        val play = resolved.play
        val programme = programmes.firstOrNull { it.isOnAt(at) }.takeIf { realTime }
        val isProgramme = !resolved.hasSong && programme != null
        // The programme poses as a song: its times fill the progress bar.
        val onAir = if (isProgramme) resolved.copy(start = programme!!.start, end = programme.end) else resolved
        // Forgotten when the data changes: on a first start the song on air is looked up before the
        // seed is in, and would stay unknown until the app restarted.
        if (le?.edition != tracksOf) {
            tracks.invalidate()
            tracksOf = le?.edition
        }
        // Any song we know, not only the Top 2000's: by NPO's id or, failing that, its name.
        val trackId = row?.trackId ?: play?.let { tracks.trackId(it.npoId, it.artist, it.title) }
        val next = resolved.upcoming
        return NowPlaying(
            edition = le?.edition,
            phase = le?.schedule?.phaseAt(at) ?: Schedule.Phase.UNSCHEDULED,
            onAir = onAir,
            row = row,
            trackId = trackId,
            artist = row?.artist ?: play?.artist ?: programme?.presenters?.joinToString(", ")?.ifEmpty { null }?.takeIf { isProgramme },
            title = row?.title ?: play?.title ?: programme?.name?.takeIf { isProgramme },
            coverUrl = row?.coverUrl ?: play?.coverUrl
                ?: (row?.artist ?: play?.artist)?.let { a -> (row?.title ?: play?.title)?.let { t -> covers.cached(a, t) } }
                ?: programme?.imageUrl?.takeIf { isProgramme },
            isProgramme = isProgramme,
            programme = programme,
            // Enough to scroll through in living-room mode (all from the edition in memory); most places show 2–3.
            upNext = resolved.position?.let { le?.upNext(it, UP_NEXT) }
                ?: next?.let { listOfNotNull(le?.byPosition?.get(it)) + le?.upNext(it, UP_NEXT - 1).orEmpty() }.orEmpty(),
            justPlayed = (resolved.position ?: next)?.let { le?.justPlayed(it, JUST_PLAYED) }.orEmpty(),
        )
    }

    private companion object {
        const val TAG = "NowPlaying"
        const val UP_NEXT = 30
        const val JUST_PLAYED = 10
        const val HISTORY = 200
        const val MIN_INTERVAL_MS = 10_000L
        const val MAX_INTERVAL_MS = 120_000L

        /** NPO's CDN keeps an answer for 30 s: asking more often between songs gains little. */
        const val TALK_INTERVAL_MS = 30_000L

        /** The first ask after a song's expected end (NPO registers the next one a few seconds in). */
        const val LISTED_AFTER_END_SECONDS = 5L

        /** How long after a song's end to keep asking every [MIN_INTERVAL_MS] for the next one. */
        const val CATCH_UP_SECONDS = 90L

        /** Without an answer from NPO for this long (offline), the Top 2000 plan fills in. */
        const val NPO_FRESH_MS = 3 * 60_000L
    }
}

/** A miniplayer request: when (wall-clock millis) and the error, or null when it worked. */
data class FetchInfo(val atMillis: Long, val error: String?)
