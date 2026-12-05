package nl.agroqirax.top2000.ui.compare

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import nl.agroqirax.top2000.AppContainer
import nl.agroqirax.top2000.data.db.TrackEntity
import nl.agroqirax.top2000.ui.theme.MAX_SERIES
import kotlin.math.roundToInt

/** A song being compared; [slot] picks its line colour and stays put when others are removed. */
data class CompareSong(
    val track: TrackEntity,
    val slot: Int,
    val positions: Map<Int, Int>,
) {
    val best: Int? get() = positions.values.minOrNull()
    val average: Int? get() = positions.values.takeIf { it.isNotEmpty() }?.average()?.roundToInt()
}

data class CompareState(
    val songs: List<CompareSong> = emptyList(),
    /** Every edition, oldest first (the chart's x axis). */
    val years: List<Int> = emptyList(),
    /** Editions in which at least one of the songs charted, newest first (the table). */
    val tableYears: List<Int> = emptyList(),
) {
    val canAdd: Boolean get() = songs.size < MAX_SERIES
}

@OptIn(ExperimentalCoroutinesApi::class)
class CompareViewModel(container: AppContainer, initial: List<String>) : ViewModel() {
    private val db = container.db

    /** (trackId, colour slot) in the order they were added. */
    private val chosen = MutableStateFlow(initial.distinct().take(MAX_SERIES).mapIndexed { i, id -> id to i })

    val state: StateFlow<CompareState> = chosen.flatMapLatest { list ->
        val ids = list.map { it.first }
        combine(db.tracks().observeAll(ids), db.charts().histories(ids), db.editions().observeAll()) { tracks, history, editions ->
            val byId = tracks.associateBy { it.id }
            val positions = history.groupBy({ it.trackId }) { it.year to it.position }.mapValues { it.value.toMap() }
            val songs = list.mapNotNull { (id, slot) -> byId[id]?.let { CompareSong(it, slot, positions[id].orEmpty()) } }
            CompareState(
                songs = songs,
                years = editions.map { it.year }.sorted(),
                tableYears = history.map { it.year }.distinct().sortedDescending(),
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CompareState())

    fun add(trackId: String) = chosen.update { list ->
        if (list.size >= MAX_SERIES || list.any { it.first == trackId }) return@update list
        val free = (0 until MAX_SERIES).first { slot -> list.none { it.second == slot } }
        list + (trackId to free)
    }

    fun remove(trackId: String) = chosen.update { list -> list.filterNot { it.first == trackId } }
}
