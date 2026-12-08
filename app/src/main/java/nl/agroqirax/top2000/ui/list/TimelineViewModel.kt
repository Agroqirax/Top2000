package nl.agroqirax.top2000.ui.list

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import nl.agroqirax.top2000.AppContainer
import nl.agroqirax.top2000.core.schedule.Schedule
import nl.agroqirax.top2000.core.schedule.SchedulePredictor
import nl.agroqirax.top2000.core.text.TextNormalizer
import nl.agroqirax.top2000.data.db.TimelineRow
import nl.agroqirax.top2000.data.repo.FavoritesRepository

enum class ListFilter { ALL, FAVORITES, NEW, REENTRIES, RISERS, FALLERS, UNCHANGED }

data class TimelineState(
    val years: List<Int> = emptyList(),
    val year: Int? = null,
    val rows: List<TimelineRow> = emptyList(),
    val query: String = "",
    val filter: ListFilter = ListFilter.ALL,
    /** true: broadcast order (2000 → 1), false: chart order (1 → 2000). */
    val broadcastOrder: Boolean = false,
    val hasSchedule: Boolean = false,
    val phase: Schedule.Phase = Schedule.Phase.UNSCHEDULED,
    /** Position on air according to the plan, while this edition is being broadcast. */
    val livePosition: Int? = null,
    val now: Long = 0L,
    val loading: Boolean = true,
)

private class LoadedEdition(val year: Int?, val rows: List<TimelineRow>, val search: List<String>, val schedule: Schedule)

@OptIn(ExperimentalCoroutinesApi::class)
class TimelineViewModel(
    container: AppContainer,
    initialYear: Int? = null,
    initialFilter: ListFilter = ListFilter.ALL,
) : ViewModel() {
    private val db = container.db
    private val clock = container.clock
    private val favorites = FavoritesRepository(db, clock)

    private val year = MutableStateFlow(initialYear)
    private val query = MutableStateFlow("")
    private val filter = MutableStateFlow(initialFilter)
    private val orderOverride = MutableStateFlow<Boolean?>(null)

    private val editions = db.editions().observeAll()
    private val selectedYear = combine(year, editions) { y, eds -> y ?: eds.firstOrNull()?.year }.distinctUntilChanged()

    private val loaded = selectedYear.flatMapLatest { y ->
        if (y == null) {
            flowOf(LoadedEdition(null, emptyList(), emptyList(), Schedule(LongArray(0))))
        } else {
            db.charts().timeline(y).map { rows ->
                val planned = LongArray(rows.maxOfOrNull { it.position } ?: 0)
                rows.forEach { r -> r.plannedTime?.let { planned[r.position - 1] = it } }
                LoadedEdition(y, rows, rows.map { searchKey(it.artist, it.title) }, Schedule(planned))
            }
        }
    }

    private val options = combine(query, filter, orderOverride) { q, f, o -> Triple(q, f, o) }

    private val livePosition = container.nowPlaying.state
        .map { np -> np.edition?.year?.let { year -> np.position?.let { year to it } } }
        .distinctUntilChanged()

    val state: StateFlow<TimelineState> = combine(editions, loaded, options, clock.ticks(30_000), livePosition) { eds, ed, (q, f, o), now, livePos ->
        val phase = ed.schedule.phaseAt(now)
        val live = if (phase == Schedule.Phase.LIVE) {
            livePos?.takeIf { it.first == ed.year }?.second ?: SchedulePredictor(ed.schedule).positionAt(now)
        } else {
            null
        }
        val broadcastOrder = o ?: (phase == Schedule.Phase.BEFORE || phase == Schedule.Phase.LIVE)
        val needle = searchKey("", q).trim()
        val digits = q.trim().toIntOrNull()
        val rows = ed.rows.filterIndexed { i, r ->
            val matchesQuery = needle.isEmpty() || digits == r.position || ed.search[i].contains(needle)
            matchesQuery && when (f) {
                ListFilter.ALL -> true
                ListFilter.FAVORITES -> r.isFavorite
                ListFilter.NEW -> r.previousPosition == null && !r.isReentry
                ListFilter.REENTRIES -> r.isReentry
                ListFilter.RISERS -> r.previousPosition != null && r.previousPosition > r.position
                ListFilter.FALLERS -> r.previousPosition != null && r.previousPosition < r.position
                ListFilter.UNCHANGED -> r.previousPosition == r.position
            }
        }.let { list ->
            when (f) {
                ListFilter.RISERS -> list.sortedByDescending { it.previousPosition!! - it.position }
                ListFilter.FALLERS -> list.sortedByDescending { it.position - it.previousPosition!! }
                else -> if (broadcastOrder) list.asReversed() else list
            }
        }
        TimelineState(
            years = eds.map { it.year },
            year = ed.year,
            rows = rows,
            query = q,
            filter = f,
            broadcastOrder = broadcastOrder,
            hasSchedule = !ed.schedule.isEmpty,
            phase = phase,
            livePosition = live,
            now = now,
            loading = ed.year == null && eds.isEmpty(),
        )
    }
        // Off the main thread: a change (a like) redoes the whole list, 2000 songs' search keys
        // and all, which a TV box took a couple of seconds over.
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TimelineState())

    fun selectYear(value: Int) {
        year.value = value
        orderOverride.value = null
    }

    fun setQuery(value: String) {
        query.value = value
    }

    fun setFilter(value: ListFilter) {
        filter.value = value
    }

    fun toggleOrder() {
        orderOverride.value = !state.value.broadcastOrder
    }

    fun toggleFavorite(row: TimelineRow) {
        viewModelScope.launch { favorites.toggle(row.trackId, row.isFavorite) }
    }

    private fun searchKey(artist: String, title: String) =
        (TextNormalizer.artist(artist) + " " + TextNormalizer.title(title)).trim()
}
