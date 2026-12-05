package nl.agroqirax.top2000.ui.stats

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
import kotlinx.coroutines.flow.stateIn
import nl.agroqirax.top2000.AppContainer
import nl.agroqirax.top2000.data.db.ArtistCount
import nl.agroqirax.top2000.data.db.TimelineRow

/** A song with a number to show next to it (places moved, editions, …). */
data class StatRow(val row: TimelineRow, val value: Int)

data class EditionSummary(
    val newEntries: Int,
    val reentries: Int,
    val risers: Int,
    val fallers: Int,
    val unchanged: Int,
    val dropouts: Int,
)

data class StatsState(
    val years: List<Int> = emptyList(),
    val year: Int? = null,
    val previousYear: Int? = null,
    val summary: EditionSummary? = null,
    val risers: List<StatRow> = emptyList(),
    val fallers: List<StatRow> = emptyList(),
    val newEntries: List<TimelineRow> = emptyList(),
    val reentries: List<TimelineRow> = emptyList(),
    /** Songs from the previous edition that are not in this one (rows carry the previous position). */
    val dropouts: List<TimelineRow> = emptyList(),
    val topArtists: List<ArtistCount> = emptyList(),
    /** Songs in every edition so far. */
    val everPresent: List<TimelineRow> = emptyList(),
    val totalEditions: Int = 0,
    val loading: Boolean = true,
)

@OptIn(ExperimentalCoroutinesApi::class)
class StatsViewModel(container: AppContainer) : ViewModel() {
    private val db = container.db
    private val chosenYear = MutableStateFlow<Int?>(null)
    private val editions = db.editions().observeAll()
    private val years = combine(chosenYear, editions) { y, eds ->
        val all = eds.map { it.year }
        val year = y?.takeIf { it in all } ?: all.firstOrNull()
        Triple(all, year, year?.let { yr -> all.filter { it < yr }.maxOrNull() })
    }.distinctUntilChanged()

    val state: StateFlow<StatsState> = years.flatMapLatest { (all, year, prev) ->
        if (year == null) return@flatMapLatest flowOf(StatsState(loading = false))
        combine(
            db.charts().timeline(year),
            prev?.let { db.charts().timeline(it) } ?: flowOf(emptyList()),
            db.charts().topArtists(year, TOP_ARTISTS),
            db.charts().editionCounts(),
        ) { rows, prevRows, artists, counts ->
            val current = rows.mapTo(HashSet()) { it.trackId }
            val moved = rows.filter { it.previousPosition != null }
            val risers = moved.filter { it.previousPosition!! > it.position }
                .map { StatRow(it, it.previousPosition!! - it.position) }
                .sortedByDescending { it.value }
            val fallers = moved.filter { it.previousPosition!! < it.position }
                .map { StatRow(it, it.position - it.previousPosition!!) }
                .sortedByDescending { it.value }
            val newEntries = rows.filter { it.previousPosition == null && !it.isReentry }
            val reentries = rows.filter { it.isReentry }
            val dropouts = prevRows.filter { it.trackId !in current }
            val editionsUpToYear = all.count { it <= year }
            val countByTrack = counts.associate { it.trackId to it.editions }
            StatsState(
                years = all,
                year = year,
                previousYear = prev,
                summary = if (prev == null) null else EditionSummary(
                    newEntries = newEntries.size,
                    reentries = reentries.size,
                    risers = risers.size,
                    fallers = fallers.size,
                    unchanged = moved.size - risers.size - fallers.size,
                    dropouts = dropouts.size,
                ),
                risers = risers.take(LIST_SIZE),
                fallers = fallers.take(LIST_SIZE),
                newEntries = newEntries.take(LIST_SIZE),
                reentries = reentries.take(LIST_SIZE),
                dropouts = dropouts.take(LIST_SIZE),
                topArtists = artists,
                // Only meaningful for the newest edition: counts include all editions.
                everPresent = if (year == all.firstOrNull()) rows.filter { countByTrack[it.trackId] == editionsUpToYear } else emptyList(),
                totalEditions = editionsUpToYear,
                loading = false,
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StatsState())

    fun selectYear(year: Int) {
        chosenYear.value = year
    }

    private companion object {
        const val LIST_SIZE = 10
        const val TOP_ARTISTS = 10
    }
}
