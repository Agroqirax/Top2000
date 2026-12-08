package nl.agroqirax.top2000.ui.votes

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import nl.agroqirax.top2000.AppContainer
import nl.agroqirax.top2000.core.importer.ImportedSong
import nl.agroqirax.top2000.core.importer.MatchCandidate
import nl.agroqirax.top2000.core.importer.MatchQuality
import nl.agroqirax.top2000.core.importer.TrackMatcher
import nl.agroqirax.top2000.core.links.DeepLink
import nl.agroqirax.top2000.core.npo.VoteListPage
import nl.agroqirax.top2000.core.npo.VotedSong
import nl.agroqirax.top2000.data.db.SearchRow
import nl.agroqirax.top2000.data.db.TimelineRow
import nl.agroqirax.top2000.data.repo.FavoritesRepository

/**
 * One voted song. [trackId] is the Top 2000 song it is, if it was ever in the list; [known] is
 * that song with its position in [VoteListState.positionsYear]; [inList] its row in the list voted
 * for, once that is out.
 */
data class VotedItem(val song: VotedSong, val trackId: String?, val known: SearchRow?, val inList: TimelineRow?)

data class VoteListState(
    val loading: Boolean = true,
    val failed: Boolean = false,
    val voter: String? = null,
    /** The edition voted for. */
    val year: Int? = null,
    /** True once that edition's list is in the app. */
    val listOut: Boolean = false,
    /** The edition [VotedItem.known]'s positions are from: [year] once its list is out, else the one before. */
    val positionsYear: Int? = null,
    /** In the voter's order. */
    val items: List<VotedItem> = emptyList(),
) {
    val inList: List<VotedItem> get() = items.filter { it.inList != null }.sortedBy { it.inList!!.position }
    val notInList: List<VotedItem> get() = items.filter { it.inList == null }
    val toAdd: List<String> get() = items.filter { it.known?.isFavorite == false }.mapNotNull { it.trackId }.distinct()
}

/**
 * A vote list someone shared: read from its npo.nl page (one request per opening), matched to Top
 * 2000 songs by name (the voting site uses the same names as the charts).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class VoteListViewModel(container: AppContainer, private val link: DeepLink.Votes) : ViewModel() {
    private val db = container.db
    private val npo = container.npo
    private val favorites = FavoritesRepository(db, container.clock)
    private val attempt = MutableStateFlow(0)

    private sealed interface Page {
        data object Loading : Page
        data object Failed : Page
        data class Ready(val voter: String?, val songs: List<Pair<VotedSong, String?>>) : Page
    }

    private val page = attempt.flatMapLatest {
        flow {
            emit(Page.Loading)
            emit(
                try {
                    load()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Vote list ${link.id} failed", e)
                    Page.Failed
                },
            )
        }
    }

    val state: StateFlow<VoteListState> = combine(page, db.editions().observeAll()) { p, editions -> p to editions }
        .flatMapLatest { (p, editions) ->
            if (p !is Page.Ready) return@flatMapLatest flowOf(VoteListState(loading = p is Page.Loading, failed = p is Page.Failed))
            val years = editions.map { it.year }
            val year = link.year ?: years.maxOrNull()
            val listOut = year != null && year in years
            val positionsYear = if (listOut) year else years.filter { year == null || it < year }.maxOrNull()
            val known = positionsYear?.let { db.tracks().searchRows(it) } ?: flowOf(emptyList())
            val chart = if (year != null && listOut) db.charts().timeline(year) else flowOf(emptyList())
            combine(known, chart) { knownRows, chartRows ->
                val byId = knownRows.associateBy { it.trackId }
                val inChart = chartRows.associateBy { it.trackId }
                VoteListState(
                    loading = false,
                    voter = p.voter,
                    year = year,
                    listOut = listOut,
                    positionsYear = positionsYear,
                    items = p.songs.map { (song, id) -> VotedItem(song, id, id?.let(byId::get), id?.let(inChart::get)) },
                )
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), VoteListState())

    fun retry() {
        attempt.value++
    }

    fun addAll() = viewModelScope.launch { favorites.addAll(state.value.toAdd, source = "votes") }

    fun toggleFavorite(row: TimelineRow) = viewModelScope.launch { favorites.toggle(row.trackId, row.isFavorite) }

    fun toggleFavorite(row: SearchRow) = viewModelScope.launch { favorites.toggle(row.trackId, row.isFavorite) }

    private suspend fun load(): Page {
        val list = VoteListPage.parse(npo.get(link.url)) ?: error("No vote list on the page")
        val rows = db.tracks().matchRows()
        val songs = withContext(Dispatchers.Default) {
            val matcher = TrackMatcher(rows.map { MatchCandidate(it.id, it.artist, it.title, it.best) })
            list.songs.map { song ->
                val match = matcher.match(ImportedSong(song.artist, song.title))
                song to match.best?.id?.takeIf { match.quality == MatchQuality.SURE }
            }
        }
        return Page.Ready(list.voter, songs)
    }

    private companion object {
        const val TAG = "VoteList"
    }
}
