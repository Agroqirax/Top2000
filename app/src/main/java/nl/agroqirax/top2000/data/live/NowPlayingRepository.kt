package nl.agroqirax.top2000.data.live

import android.os.SystemClock
import android.util.Log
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
import nl.agroqirax.top2000.core.live.LiveResolver
import nl.agroqirax.top2000.core.live.OnAir
import nl.agroqirax.top2000.core.live.Play
import nl.agroqirax.top2000.core.schedule.Schedule
import nl.agroqirax.top2000.data.AppClock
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

/** What NPO Radio 2 is playing, for the UI, the media notification, the tile and widgets. */
data class NowPlaying(
    val edition: EditionEntity? = null,
    val phase: Schedule.Phase = Schedule.Phase.UNSCHEDULED,
    val onAir: OnAir? = null,
    /** The Top 2000 entry on air (or about to start, see [OnAir.pending]). */
    val row: TimelineRow? = null,
    /** Our track id, also for radio songs outside the Top 2000 that we know. */
    val trackId: String? = null,
    val artist: String? = null,
    val title: String? = null,
    val coverUrl: String? = null,
    val upNext: List<TimelineRow> = emptyList(),
    /** The songs before [row], oldest first. */
    val justPlayed: List<TimelineRow> = emptyList(),
) {
    val position: Int? get() = onAir?.position
    val hasSong: Boolean get() = title != null
}

/**
 * Merges the local plan, NPO's miniplayer API and the ICY title of the stream.
 *
 * The miniplayer is only polled while the app is visible or the stream plays, and then roughly
 * once per song: the next request is timed for just after the current song's expected end. A new
 * ICY stream title (a song change heard in the stream) triggers an early check. Everything else
 * (widgets, notifications) runs on the plan alone.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class NowPlayingRepository(
    private val db: AppDatabase,
    private val npo: NpoClient,
    private val clock: AppClock,
    private val scope: CoroutineScope,
) {
    /** The app has a visible activity. */
    val foreground = MutableStateFlow(false)

    /** Set by the playback service. */
    val playback = MutableStateFlow(PlaybackStatus.STOPPED)

    /**
     * While the visual radio plays: how far (ms) the picture on screen is behind the broadcast,
     * i.e. wall-clock time minus the broadcast time being shown. Null when it isn't playing.
     */
    val videoLatency = MutableStateFlow<Long?>(null)

    /** Set by the playback service: see [AudioDelay]. */
    val audioDelay = MutableStateFlow(AudioDelay(connection = 0, ms = 0))

    /**
     * Set by the playback service: how far (ms) behind the stream server's live edge the audio
     * connection started; null when unknown. See [nl.agroqirax.top2000.playback.LiveEdgeDataSource].
     */
    val streamBehindMs = MutableStateFlow<Long?>(null)

    /** Debug builds: a pretend midnight (epoch ms, as heard) to try the New Year countdown with. */
    val newYearTest = MutableStateFlow<Long?>(null)

    /**
     * How far (ms) what the listener hears is behind the broadcast: the visual radio's latency, or
     * the audio stream's delay (where it connected, the server's own delay, and its stops since);
     * 0 when neither plays, on the assumption that they listen to a radio then.
     */
    fun listenerDelayMs(): Long {
        videoLatency.value?.let { return it }
        if (playback.value != PlaybackStatus.PLAYING) return 0
        return (streamBehindMs.value ?: 0) + STREAM_LATENCY_MS + audioDelay.value.ms
    }

    private val _plays = MutableStateFlow<List<Play>>(emptyList())

    /** NPO's recent plays as last fetched, newest first. */
    val plays: StateFlow<List<Play>> = _plays.asStateFlow()

    /** When the miniplayer was last asked and what went wrong, if anything (for diagnostics). */
    val lastFetch = MutableStateFlow<FetchInfo?>(null)
    private val _icy = MutableStateFlow<IcyEvent?>(null)

    /** The last stream title change heard in the audio, with when it was rendered. */
    val icy: StateFlow<IcyEvent?> = _icy.asStateFlow()
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private var lastFetchElapsed = 0L
    private val trackIds = HashMap<String, String?>()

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

    val state: StateFlow<NowPlaying> = combine(liveEdition, _plays, clock.ticks(5_000)) { le, ps, now -> Triple(le, ps, now) }
        .mapLatest { (le, ps, now) -> compute(le, ps, now) }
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
    suspend fun snapshot(): NowPlaying = compute(edition(), _plays.value, clock.now())

    /** The newest edition, loading it if nothing is observing it right now. */
    suspend fun edition(): LiveEdition? =
        liveEdition.value ?: withTimeoutOrNull(5_000) { liveEdition.filterNotNull().first() }

    /**
     * Called by the player when it plays an ICY title. [boundary] is true when the title changed
     * during continuous playback, i.e. a new song started at this moment in the audio; the first
     * title after connecting just names whatever is already playing.
     */
    fun onIcyTitle(title: String, boundary: Boolean) {
        _icy.value = IcyEvent(title, System.currentTimeMillis(), boundary, audioDelay.value)
        scope.launch {
            delay(ICY_SETTLE_MS) // give NPO a moment to register the new song
            wake.trySend(Unit)
        }
    }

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
                        _plays.value = Play.from(it)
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

    private fun nextDelayMs(failures: Int): Long {
        if (failures > 0) return (30_000L shl (failures - 1).coerceAtMost(4)).coerceAtMost(300_000L)
        val now = System.currentTimeMillis() / 1000
        val end = _plays.value.firstOrNull()?.end
        val live = liveEdition.value?.schedule?.phaseAt(clock.now()) == Schedule.Phase.LIVE
        return when {
            end != null && end > now -> ((end - now + 8) * 1000).coerceIn(15_000, 120_000)
            live -> 20_000
            else -> 60_000
        }
    }

    private suspend fun compute(le: LiveEdition?, ps: List<Play>, now: Long): NowPlaying {
        val plays = if (clock.offsetSeconds == 0L) ps else emptyList()
        val resolver = le?.resolver ?: LiveResolver(Schedule(LongArray(0)), null, emptyMap())
        val onAir = resolver.resolve(plays, now)
        val row = onAir.position?.let { le?.byPosition?.get(it) }
        val play = onAir.play
        val trackId = row?.trackId ?: play?.npoId?.let { id -> trackIds.getOrPut(id) { db.tracks().trackIdForNpoId(id) } }
        return NowPlaying(
            edition = le?.edition,
            phase = le?.schedule?.phaseAt(now) ?: Schedule.Phase.UNSCHEDULED,
            onAir = onAir,
            row = row,
            trackId = trackId,
            artist = row?.artist ?: play?.artist,
            title = row?.title ?: play?.title,
            coverUrl = row?.coverUrl ?: play?.coverUrl,
            // Enough to fill living-room mode's up-next list on a big screen; most places show 2–3.
            upNext = onAir.position?.let { le?.upNext(it, 12) }.orEmpty(),
            justPlayed = onAir.position?.let { le?.justPlayed(it, 3) }.orEmpty(),
        )
    }

    private companion object {
        const val TAG = "NowPlaying"
        const val MIN_INTERVAL_MS = 10_000L
        const val ICY_SETTLE_MS = 4_000L

        /** From the studio to the stream server's live edge (encoding and distribution). */
        const val STREAM_LATENCY_MS = 0L
    }
}

/**
 * An ICY title as the listener heard it; [atMillis] is wall-clock time of playout, when the
 * stream had fallen [delay] behind.
 */
data class IcyEvent(val title: String, val atMillis: Long, val boundary: Boolean, val delay: AudioDelay) {
    /**
     * When the audio passes this point now, or would without its stops since: null after a
     * reconnect, which comes in at a different point in the stream.
     */
    fun heardAt(now: AudioDelay): Long? = now.shift(atMillis, delay)
}

/**
 * How far (ms) the audio stream's [connection] has fallen behind since it connected.
 *
 * Icecast sends a burst of recent audio on connect and then keeps pace; the player keeps only the
 * last few seconds of the burst (see [nl.agroqirax.top2000.playback.LiveEdgeDataSource]). So a
 * connection only falls further behind while it's stopped and the broadcast goes on: paused, a
 * stall, or another app holding the audio focus. Anything timed by the audio moves along: a moment
 * heard at wall-clock `t` when the delay was `d` now plays at `t + (ms - d)`. Small delays are kept
 * (resuming is instant); larger ones reconnect to live, and [connection] counts those.
 */
data class AudioDelay(val connection: Int, val ms: Long) {
    /** [atMillis], timed when the delay was [then], moved along to this delay; null for another connection. */
    fun shift(atMillis: Long, then: AudioDelay): Long? =
        if (then.connection == connection) atMillis + ms - then.ms else null
}

/** A miniplayer request: when (wall-clock millis) and the error, or null when it worked. */
data class FetchInfo(val atMillis: Long, val error: String?)
