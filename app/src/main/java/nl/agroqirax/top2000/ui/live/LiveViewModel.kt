package nl.agroqirax.top2000.ui.live

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import nl.agroqirax.top2000.AppContainer
import nl.agroqirax.top2000.core.npo.AMSTERDAM
import nl.agroqirax.top2000.core.schedule.Schedule
import nl.agroqirax.top2000.core.schedule.SchedulePredictor
import nl.agroqirax.top2000.data.db.EditionEntity
import nl.agroqirax.top2000.data.db.TimelineRow
import nl.agroqirax.top2000.data.repo.FavoritesRepository
import nl.agroqirax.top2000.data.repo.SyncOutcome
import java.time.Instant
import java.time.LocalDate

data class LiveState(
    val edition: EditionEntity? = null,
    val phase: Schedule.Phase = Schedule.Phase.UNSCHEDULED,
    val now: Long = 0L,
    val current: TimelineRow? = null,
    val progress: Float? = null,
    val upNext: List<TimelineRow> = emptyList(),
    val favoritesUpcoming: List<TimelineRow> = emptyList(),
    val favoritesInEdition: Int = 0,
    val firstUp: TimelineRow? = null,
    val numberOne: TimelineRow? = null,
    /** Year of an edition that should be published soon but isn't in the app yet. */
    val awaitingYear: Int? = null,
    /** Start of the next broadcast (Dec 25, 00:00) when no schedule is known yet. */
    val nextBroadcastStart: Long? = null,
    val lastSync: Long = 0L,
    val syncing: Boolean = false,
    val syncResult: SyncOutcome? = null,
)

private class Loaded(val edition: EditionEntity?, val rows: List<TimelineRow>, val schedule: Schedule)

@OptIn(ExperimentalCoroutinesApi::class)
class LiveViewModel(private val container: AppContainer) : ViewModel() {
    private val db = container.db
    private val favorites = FavoritesRepository(db, container.clock)
    private val syncing = MutableStateFlow(false)
    private val syncResult = MutableStateFlow<SyncOutcome?>(null)

    private val loaded = db.editions().observeLatest().flatMapLatest { edition ->
        if (edition == null) {
            flowOf(Loaded(null, emptyList(), Schedule(LongArray(0))))
        } else {
            db.charts().timeline(edition.year).map { rows ->
                val planned = LongArray(rows.maxOfOrNull { it.position } ?: 0)
                rows.forEach { r -> r.plannedTime?.let { planned[r.position - 1] = it } }
                Loaded(edition, rows, Schedule(planned))
            }
        }
    }

    private val status = combine(container.settings.lastSyncFlow, syncing, syncResult) { last, busy, result -> Triple(last, busy, result) }

    val state: StateFlow<LiveState> = combine(loaded, container.clock.ticks(5_000), status) { l, now, (lastSync, busy, result) ->
        val byPosition = l.rows.associateBy { it.position }
        val predictor = SchedulePredictor(l.schedule)
        val phase = l.schedule.phaseAt(now)
        val currentPos = if (phase == Schedule.Phase.LIVE) predictor.positionAt(now) else null
        val upNext = buildList {
            var p = currentPos?.let(l.schedule::next)
            while (p != null && size < 3) {
                byPosition[p]?.let(::add)
                p = l.schedule.next(p)
            }
        }
        val favs = l.rows.filter { it.isFavorite }
        val upcomingFavs = favs.filter { (it.plannedTime ?: 0) > now }.sortedBy { it.plannedTime }.take(5)
        val date = Instant.ofEpochSecond(now).atZone(AMSTERDAM).toLocalDate()
        val seasonYear = if (date.monthValue >= 11) date.year else null
        val awaiting = seasonYear?.takeIf { (l.edition?.year ?: 0) < it }
        val nextStartYear = if (phase == Schedule.Phase.BEFORE || phase == Schedule.Phase.LIVE) null else {
            if (date.isBefore(LocalDate.of(date.year, 12, 25))) date.year else date.year + 1
        }
        LiveState(
            edition = l.edition,
            phase = phase,
            now = now,
            current = currentPos?.let(byPosition::get),
            progress = currentPos?.let { predictor.progress(it, now) },
            upNext = upNext,
            favoritesUpcoming = upcomingFavs,
            favoritesInEdition = favs.size,
            firstUp = l.schedule.order.firstOrNull()?.let(byPosition::get),
            numberOne = byPosition[1],
            awaitingYear = awaiting,
            nextBroadcastStart = nextStartYear?.let { LocalDate.of(it, 12, 25).atStartOfDay(AMSTERDAM).toEpochSecond() },
            lastSync = lastSync,
            syncing = busy,
            syncResult = result,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LiveState())

    fun checkNow() {
        if (syncing.value) return
        viewModelScope.launch {
            syncing.value = true
            syncResult.value = container.editions.sync(force = true)
            syncing.value = false
        }
    }

    fun toggleFavorite(row: TimelineRow) {
        viewModelScope.launch { favorites.toggle(row.trackId, row.isFavorite) }
    }
}
