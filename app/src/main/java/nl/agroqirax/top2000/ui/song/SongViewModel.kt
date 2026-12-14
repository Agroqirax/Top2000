package nl.agroqirax.top2000.ui.song

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import nl.agroqirax.top2000.AppContainer
import nl.agroqirax.top2000.core.text.CreditArtist
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import nl.agroqirax.top2000.data.db.HistoryPoint
import nl.agroqirax.top2000.data.db.TrackDetailsEntity
import nl.agroqirax.top2000.data.db.TrackEntity
import nl.agroqirax.top2000.data.repo.FavoritesRepository
import kotlin.math.roundToInt

data class SongStats(
    val best: HistoryPoint,
    val worst: HistoryPoint,
    val editions: Int,
    val totalEditions: Int,
    val average: Int,
    val firstYear: Int,
    /** (year, places) of the biggest climb between consecutive editions. */
    val biggestRise: Pair<Int, Int>?,
    val biggestFall: Pair<Int, Int>?,
    /** Consecutive editions up to and including the latest one. */
    val currentStreak: Int,
)

data class SongState(
    val track: TrackEntity? = null,
    val history: List<HistoryPoint> = emptyList(),
    val years: List<Int> = emptyList(),
    val isFavorite: Boolean = false,
    val latestYear: Int? = null,
    val latest: HistoryPoint? = null,
    val previousOfLatest: Int? = null,
    val stats: SongStats? = null,
    /** Links and story from the NPO song page, once fetched. */
    val details: TrackDetailsEntity? = null,
)

class SongViewModel(container: AppContainer, private val trackId: String) : ViewModel() {
    private val db = container.db
    private val favorites = FavoritesRepository(db, container.clock)
    private val details = container.trackDetails

    init {
        viewModelScope.launch { details.refreshIfStale(trackId) }
    }

    val state: StateFlow<SongState> = combine(
        db.tracks().observe(trackId),
        db.charts().history(trackId),
        db.editions().observeAll(),
        favorites.observeIsFavorite(trackId),
        details.observe(trackId),
    ) { track, history, editions, fav, extra ->
        val years = editions.map { it.year }.sorted()
        val latestYear = years.lastOrNull()
        val byYear = history.associateBy { it.year }
        val latest = latestYear?.let(byYear::get)
        val prevYear = latestYear?.let { y -> years.lastOrNull { it < y } }
        SongState(
            track = track,
            history = history,
            years = years,
            isFavorite = fav,
            latestYear = latestYear,
            latest = latest,
            previousOfLatest = prevYear?.let(byYear::get)?.position,
            stats = stats(history, years),
            details = extra,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SongState())

    /** The artists in the song's credit, each with a page of their own ("David Guetta", "Sia"). */
    val artists: StateFlow<List<CreditArtist>> = combine(
        db.tracks().observe(trackId).filterNotNull().map { it.artist }.distinctUntilChanged(),
        container.artistCredits,
    ) { credit, credits -> credits.split(credit) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun toggleFavorite() {
        viewModelScope.launch { favorites.toggle(trackId, state.value.isFavorite) }
    }

    private fun stats(history: List<HistoryPoint>, years: List<Int>): SongStats? {
        if (history.isEmpty()) return null
        val byYear = history.associateBy { it.year }
        var rise: Pair<Int, Int>? = null
        var fall: Pair<Int, Int>? = null
        years.zipWithNext().forEach { (a, b) ->
            val pa = byYear[a] ?: return@forEach
            val pb = byYear[b] ?: return@forEach
            val delta = pa.position - pb.position
            if (delta > 0 && delta > (rise?.second ?: 0)) rise = b to delta
            if (delta < 0 && -delta > (fall?.second ?: 0)) fall = b to -delta
        }
        val streak = years.asReversed().takeWhile { it in byYear }.size
        return SongStats(
            best = history.minBy { it.position },
            worst = history.maxBy { it.position },
            editions = history.size,
            totalEditions = years.size,
            average = history.map { it.position }.average().roundToInt(),
            firstYear = history.minOf { it.year },
            biggestRise = rise,
            biggestFall = fall,
            currentStreak = streak,
        )
    }
}
