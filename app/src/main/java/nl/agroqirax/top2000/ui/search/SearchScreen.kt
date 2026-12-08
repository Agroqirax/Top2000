package nl.agroqirax.top2000.ui.search

import androidx.compose.foundation.lazy.rememberLazyListState
import nl.agroqirax.top2000.ui.components.dpadScroll
import androidx.compose.foundation.layout.PaddingValues
import nl.agroqirax.top2000.ui.components.aboveMiniPlayer
import nl.agroqirax.top2000.ui.components.bottomWithOverlay
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import nl.agroqirax.top2000.ui.components.isTv
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material3.IconToggleButton
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import nl.agroqirax.top2000.AppContainer
import nl.agroqirax.top2000.R
import nl.agroqirax.top2000.container
import nl.agroqirax.top2000.core.text.TextNormalizer
import nl.agroqirax.top2000.data.db.SearchRow
import nl.agroqirax.top2000.ui.components.AppIcon
import nl.agroqirax.top2000.ui.components.CoverImage
import nl.agroqirax.top2000.ui.components.CoverSong
import nl.agroqirax.top2000.ui.components.EmptyState
import nl.agroqirax.top2000.ui.components.PositionNumber

data class SearchState(val query: String = "", val results: List<SearchRow> = emptyList(), val latestYear: Int? = null)

/** Searches every song that was ever in the Top 2000, in memory (≈5k rows). */
@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModel(container: AppContainer, initialQuery: String = "") : ViewModel() {
    private val query = MutableStateFlow(initialQuery)
    private val latestYear = container.db.editions().observeLatest().map { it?.year }
    private val rows = latestYear.filterNotNull().flatMapLatest { container.db.tracks().searchRows(it) }

    val state: StateFlow<SearchState> = combine(query, rows, latestYear) { q, all, year ->
        val words = TextNormalizer.tokens(TextNormalizer.title(q))
        val results = if (words.isEmpty()) {
            emptyList()
        } else {
            all.filter { row -> words.all { row.searchText.contains(it) } }.take(200)
        }
        SearchState(q, results, year)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SearchState())

    fun setQuery(value: String) {
        query.value = value
    }
}

@Composable
fun SearchScreen(onOpenSong: (String) -> Unit, onBack: () -> Unit, initialQuery: String = "") {
    val context = LocalContext.current
    val vm: SearchViewModel = viewModel { SearchViewModel(context.container, initialQuery) }
    val state by vm.state.collectAsStateWithLifecycle()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (initialQuery.isEmpty()) focus.requestFocus() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    TextField(
                        value = state.query,
                        onValueChange = vm::setQuery,
                        placeholder = { Text(stringResource(R.string.search_all_hint)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                        ),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) { AppIcon(R.drawable.ic_back, stringResource(R.string.action_back)) }
                },
                actions = {
                    if (state.query.isNotEmpty()) {
                        IconButton(onClick = { vm.setQuery("") }) { AppIcon(R.drawable.ic_close, stringResource(R.string.action_clear)) }
                    }
                },
            )
        },
    ) { padding ->
        if (state.query.isNotBlank() && state.results.isEmpty()) {
            Box(Modifier.padding(padding).aboveMiniPlayer().fillMaxSize(), contentAlignment = Alignment.Center) {
                EmptyState(R.drawable.ic_search, stringResource(R.string.list_empty_title), stringResource(R.string.search_all_empty))
            }
        }
        val list = rememberLazyListState()
        LazyColumn(
            state = list,
            contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = padding.bottomWithOverlay()),
            modifier = Modifier.fillMaxSize().dpadScroll(list),
        ) {
            items(state.results, key = { it.trackId }) { row ->
                SearchResultRow(row, onClick = { onOpenSong(row.trackId) })
            }
        }
    }
}

/**
 * A song in search results: cover, title, artist, editions/best and its current position, or with
 * [onToggleFavorite] a heart in its place (for lists where the position would be out of date).
 */
@Composable
fun SearchResultRow(row: SearchRow, onClick: () -> Unit, onToggleFavorite: (() -> Unit)? = null) {
    // As in TrackRow: the heart answers at once, and the row catches up.
    var favorite by remember(row.isFavorite) { mutableStateOf(row.isFavorite) }
    val toggleFavorite = onToggleFavorite?.let { toggle ->
        {
            favorite = !favorite
            toggle()
        }
    }
    Row(
        Modifier
            .fillMaxWidth()
            // On a TV, holding OK likes the song.
            .combinedClickable(onClick = onClick, onLongClick = toggleFavorite?.takeIf { isTv() })
            .padding(start = 16.dp, end = if (toggleFavorite != null) 4.dp else 16.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoverImage(row.coverUrl, 48.dp, song = CoverSong(row.artist, row.title))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(row.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${row.artist} · " + stringResource(R.string.search_meta, row.editions, row.best ?: 0),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (toggleFavorite != null) {
            IconToggleButton(checked = favorite, onCheckedChange = { toggleFavorite() }) {
                AppIcon(
                    if (favorite) R.drawable.ic_favorite_filled else R.drawable.ic_favorite,
                    stringResource(if (favorite) R.string.action_unfavorite else R.string.action_favorite),
                )
            }
        } else if (row.position != null) {
            PositionNumber(row.position, Modifier.padding(start = 8.dp))
        }
    }
}

