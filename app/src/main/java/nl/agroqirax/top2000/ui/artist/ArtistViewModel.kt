package nl.agroqirax.top2000.ui.artist

import kotlinx.coroutines.launch
import nl.agroqirax.top2000.data.repo.FavoritesRepository
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import nl.agroqirax.top2000.AppContainer
import nl.agroqirax.top2000.core.text.TextNormalizer
import nl.agroqirax.top2000.data.db.SearchRow

data class ArtistState(
    val name: String,
    /** Songs credited to the artist, best first. */
    val songs: List<SearchRow> = emptyList(),
    /** Songs the artist shares with others ("Queen & David Bowie"). */
    val collaborations: List<SearchRow> = emptyList(),
    val years: List<Int> = emptyList(),
    /** Songs (own + shared) per edition. */
    val songsPerYear: Map<Int, Int> = emptyMap(),
    val latestYear: Int? = null,
    val inLatest: Int = 0,
    val totalEntries: Int = 0,
    val editionsWithSongs: Int = 0,
    val firstYear: Int? = null,
    val best: SearchRow? = null,
    val loading: Boolean = true,
) {
    val all: List<SearchRow> get() = songs + collaborations
}

@OptIn(ExperimentalCoroutinesApi::class)
class ArtistViewModel(container: AppContainer, private val name: String) : ViewModel() {
    private val db = container.db
    private val favorites = FavoritesRepository(db, container.clock)
    private val key = TextNormalizer.artist(name)
    private val editions = db.editions().observeAll()
    private val latestYear = editions.map { it.firstOrNull()?.year }.distinctUntilChanged()

    private val split = latestYear.filterNotNull()
        .flatMapLatest { db.tracks().searchRows(it) }
        .combine(container.artistCredits) { rows, credits ->
            // Spelling differs between editions ("The Eagles"/"Eagles"), so compare normalized.
            val own = rows.filter { TextNormalizer.artist(it.artist) == key }
            // The same artists the song page links to: "David Guetta & Sia" is with Sia, "Suzan & Freek & Snelle" with Suzan & Freek.
            val isWith = HashMap<String, Boolean>()
            val shared = rows.filter { r ->
                TextNormalizer.artist(r.artist) != key && isWith.getOrPut(r.artist) { key in credits.keys(r.artist) }
            }
            own to shared
        }
        .flowOn(Dispatchers.Default)

    val state: StateFlow<ArtistState> = split.flatMapLatest { (own, shared) ->
        val ids = (own + shared).map { it.trackId }
        combine(db.charts().histories(ids), editions) { history, eds ->
            val perYear = history.groupingBy { it.year }.eachCount()
            val all = own + shared
            ArtistState(
                name = own.firstOrNull()?.artist ?: name,
                songs = own,
                collaborations = shared,
                years = eds.map { it.year }.sorted(),
                songsPerYear = perYear,
                latestYear = eds.firstOrNull()?.year,
                inLatest = all.count { it.position != null },
                totalEntries = history.size,
                editionsWithSongs = perYear.size,
                firstYear = perYear.keys.minOrNull(),
                best = all.filter { it.best != null }.minByOrNull { it.best!! },
                loading = false,
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ArtistState(name))

    fun toggleFavorite(row: SearchRow) = viewModelScope.launch { favorites.toggle(row.trackId, row.isFavorite) }
}
