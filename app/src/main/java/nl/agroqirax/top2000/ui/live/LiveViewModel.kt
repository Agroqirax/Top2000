package nl.agroqirax.top2000.ui.live

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import nl.agroqirax.top2000.AppContainer
import nl.agroqirax.top2000.core.npo.AMSTERDAM
import nl.agroqirax.top2000.core.schedule.Schedule
import nl.agroqirax.top2000.data.db.EditionEntity
import nl.agroqirax.top2000.data.db.TimelineRow
import nl.agroqirax.top2000.data.live.NowPlaying
import nl.agroqirax.top2000.data.repo.FavoritesRepository
import nl.agroqirax.top2000.data.repo.SyncOutcome
import java.time.Instant
import java.time.LocalDate

data class LiveState(
    val edition: EditionEntity? = null,
    val phase: Schedule.Phase = Schedule.Phase.UNSCHEDULED,
    val now: Long = 0L,
    val nowPlaying: NowPlaying = NowPlaying(),
    val favoritesUpcoming: List<TimelineRow> = emptyList(),
    val favoritesInEdition: Int = 0,
    val numberOne: TimelineRow? = null,
    /** Year of an edition that should be published soon but isn't in the app yet. */
    val awaitingYear: Int? = null,
    /** Start of the next broadcast (Dec 25, 00:00) when no schedule is known yet. */
    val nextBroadcastStart: Long? = null,
    val lastSync: Long = 0L,
    val syncing: Boolean = false,
    val syncResult: SyncOutcome? = null,
)

class LiveViewModel(private val container: AppContainer) : ViewModel() {
    private val favorites = FavoritesRepository(container.db, container.clock)
    private val syncing = MutableStateFlow(false)
    private val syncResult = MutableStateFlow<SyncOutcome?>(null)
    private val status = combine(container.settings.lastSyncFlow, syncing, syncResult) { last, busy, result -> Triple(last, busy, result) }
    private val live = container.nowPlaying

    val state: StateFlow<LiveState> = combine(live.liveEdition, live.state, container.clock.ticks(5_000), status) { le, np, now, (lastSync, busy, result) ->
        val rows = le?.rows.orEmpty()
        val phase = le?.schedule?.phaseAt(now) ?: Schedule.Phase.UNSCHEDULED
        val favs = rows.filter { it.isFavorite }
        val date = Instant.ofEpochSecond(now).atZone(AMSTERDAM).toLocalDate()
        val seasonYear = if (date.monthValue >= 11) date.year else null
        val nextStartYear = if (phase == Schedule.Phase.BEFORE || phase == Schedule.Phase.LIVE) null else {
            if (date.isBefore(LocalDate.of(date.year, 12, 25))) date.year else date.year + 1
        }
        LiveState(
            edition = le?.edition,
            phase = phase,
            now = now,
            nowPlaying = np,
            favoritesUpcoming = favs.filter { (it.plannedTime ?: 0) > now }.sortedBy { it.plannedTime }.take(5),
            favoritesInEdition = favs.size,
            numberOne = le?.byPosition?.get(1),
            awaitingYear = seasonYear?.takeIf { (le?.edition?.year ?: 0) < it },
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

    /** Pull to refresh: asks NPO what's on air now and checks for a new edition. */
    fun refresh() {
        container.nowPlaying.checkNow()
        checkNow()
    }

    fun toggleFavorite(row: TimelineRow) {
        viewModelScope.launch { favorites.toggle(row.trackId, row.isFavorite) }
    }
}
