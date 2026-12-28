package nl.agroqirax.top2000.ui.list

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import nl.agroqirax.top2000.AppContainer
import nl.agroqirax.top2000.core.npo.AMSTERDAM
import nl.agroqirax.top2000.core.schedule.Schedule
import nl.agroqirax.top2000.core.schedule.SchedulePredictor
import nl.agroqirax.top2000.data.db.TimelineRow
import nl.agroqirax.top2000.data.prefs.ListSort
import nl.agroqirax.top2000.data.repo.FavoritesRepository

/** [DROPOUTS] are songs of the year before that aren't in the edition; the rest narrow its own list. */
enum class ListFilter { NEW, REENTRIES, RISERS, FALLERS, UNCHANGED, DROPOUTS }

/** What a list of songs is narrowed to: [favorites] or not, and within that at most one [list] filter. */
@Serializable
data class Filters(val favorites: Boolean = false, val list: ListFilter? = null) {
    val active: Boolean get() = favorites || list != null
}

/** The start ([target], epoch seconds) of the broadcast of [year], or of the next one while its list isn't known (null). */
data class Countdown(val year: Int?, val target: Long)

data class TimelineState(
    val years: List<Int> = emptyList(),
    val year: Int? = null,
    /** The edition before [year], null for the first: what [ListFilter.DROPOUTS] were in. */
    val previousYear: Int? = null,
    val rows: List<TimelineRow> = emptyList(),
    val filters: Filters = Filters(),
    /** The order (descending: as broadcast, 2000 → 1) and groups, shared by all lists. */
    val sort: ListSort = ListSort(),
    val hasSchedule: Boolean = false,
    val phase: Schedule.Phase = Schedule.Phase.UNSCHEDULED,
    /** Position on air according to the plan, while this edition is being broadcast. */
    val livePosition: Int? = null,
    val now: Long = 0L,
    val loading: Boolean = true,
    /** Outside the broadcast, with the newest edition shown whole. */
    val countdown: Countdown? = null,
)

private class LoadedEdition(val year: Int?, val rows: List<TimelineRow>, val schedule: Schedule)

/** How the list is shown; [previousRows] are only loaded for [ListFilter.DROPOUTS]. */
private class Options(val filters: Filters, val sort: ListSort, val previousYear: Int?, val previousRows: List<TimelineRow>)

@OptIn(ExperimentalCoroutinesApi::class)
class TimelineViewModel(container: AppContainer) : ViewModel() {
    private val db = container.db
    private val clock = container.clock
    private val favorites = FavoritesRepository(db, clock)

    /** The edition chosen; null: the newest. */
    private val year = MutableStateFlow<Int?>(null)
    private val _filters = MutableStateFlow(Filters())

    /** For the chips: at once, where [TimelineState.filters] comes along with the list it's for. */
    val filters: StateFlow<Filters> = _filters.asStateFlow()

    private val editions = db.editions().observeAll()
    private val selectedYear = combine(year, editions) { y, eds -> y?.takeIf { chosen -> eds.any { it.year == chosen } } ?: eds.firstOrNull()?.year }.distinctUntilChanged()

    private val loaded = selectedYear.flatMapLatest { y ->
        if (y == null) {
            flowOf(LoadedEdition(null, emptyList(), Schedule(LongArray(0))))
        } else {
            db.charts().timeline(y).map { rows ->
                val planned = LongArray(rows.maxOfOrNull { it.position } ?: 0)
                rows.forEach { r -> r.plannedTime?.let { planned[r.position - 1] = it } }
                LoadedEdition(y, rows, Schedule(planned))
            }
        }
    }

    private val settings = container.settings
    private val previousYear = combine(selectedYear, editions) { y, eds -> eds.map { it.year }.filter { y != null && it < y }.maxOrNull() }.distinctUntilChanged()
    private val previousRows = combine(filters, previousYear) { f, y -> y.takeIf { f.list == ListFilter.DROPOUTS } }
        .distinctUntilChanged()
        .flatMapLatest { y -> if (y == null) flowOf(emptyList<TimelineRow>()) else db.charts().timeline(y) }
    private val options = combine(filters, settings.listSort, previousYear, previousRows) { f, o, y, rows ->
        // Nothing can have dropped out of the first edition.
        Options(if (f.list == ListFilter.DROPOUTS && y == null) f.copy(list = null) else f, o, y, rows)
    }

    /** Null during the broadcast. Until a schedule is known, it's for Christmas Day at midnight. */
    private val countdown = combine(container.nowPlaying.liveEdition, clock.ticks(5_000)) { le, now ->
        val phase = le?.schedule?.phaseAt(now) ?: Schedule.Phase.UNSCHEDULED
        when (phase) {
            Schedule.Phase.LIVE -> null
            Schedule.Phase.BEFORE -> le?.edition?.let { e -> e.plannedStart?.let { Countdown(e.year, it) } }
            else -> {
                val date = Instant.ofEpochSecond(now).atZone(AMSTERDAM).toLocalDate()
                val next = if (date.isBefore(LocalDate.of(date.year, 12, 25))) date.year else date.year + 1
                Countdown(null, LocalDate.of(next, 12, 25).atStartOfDay(AMSTERDAM).toEpochSecond())
            }
        }
    }.distinctUntilChanged()

    private val livePosition = container.nowPlaying.state
        .map { np -> np.edition?.year?.let { year -> np.position?.let { year to it } } }
        .distinctUntilChanged()

    private val list = combine(editions, loaded, options, clock.ticks(30_000), livePosition) { eds, ed, options, now, livePos ->
        val f = options.filters.list
        val o = options.sort
        val phase = ed.schedule.phaseAt(now)
        val live = if (phase == Schedule.Phase.LIVE) {
            livePos?.takeIf { it.first == ed.year }?.second ?: SchedulePredictor(ed.schedule).positionAt(now)
        } else {
            null
        }
        val current = if (f == ListFilter.DROPOUTS) ed.rows.mapTo(HashSet()) { it.trackId } else emptySet()
        val rows = (if (f == ListFilter.DROPOUTS) options.previousRows else ed.rows).filter { r ->
            (!options.filters.favorites || r.isFavorite) && when (f) {
                ListFilter.DROPOUTS -> r.trackId !in current
                null -> true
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
                else -> if (o.descending) list.asReversed() else list
            }
        }
        TimelineState(
            years = eds.map { it.year },
            year = ed.year,
            previousYear = options.previousYear,
            rows = rows,
            filters = options.filters,
            sort = o,
            hasSchedule = !ed.schedule.isEmpty,
            phase = phase,
            livePosition = live,
            now = now,
            loading = ed.year == null && eds.isEmpty(),
        )
    }

    val state: StateFlow<TimelineState> = combine(list, countdown) { s, c ->
        s.copy(countdown = c.takeIf { !s.filters.active && s.year == s.years.firstOrNull() })
    }
        // Off the main thread: a change (a like) redoes the whole list, which a TV box took a
        // couple of seconds over.
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TimelineState())

    fun selectYear(value: Int) {
        year.value = value
    }

    /** The newest edition's whole list: where the song on air is. */
    fun showNewest() {
        year.value = null
        _filters.value = Filters()
    }

    fun setFilters(value: Filters) {
        _filters.value = value
    }

    fun setSort(value: ListSort) {
        viewModelScope.launch { settings.setListSort(value) }
    }

    fun toggleFavorite(row: TimelineRow) {
        viewModelScope.launch { favorites.toggle(row.trackId, row.isFavorite) }
    }
}
