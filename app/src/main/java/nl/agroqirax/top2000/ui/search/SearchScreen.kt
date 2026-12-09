package nl.agroqirax.top2000.ui.search

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.height
import androidx.compose.material3.VerticalDivider
import androidx.compose.ui.text.font.FontWeight
import nl.agroqirax.top2000.ui.components.rememberSelectedFocus
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import nl.agroqirax.top2000.AppContainer
import nl.agroqirax.top2000.R
import nl.agroqirax.top2000.container
import nl.agroqirax.top2000.core.text.TextNormalizer
import nl.agroqirax.top2000.data.db.SearchRow
import nl.agroqirax.top2000.data.repo.FavoritesRepository
import nl.agroqirax.top2000.ui.components.AppIcon
import nl.agroqirax.top2000.ui.components.EmptyState
import nl.agroqirax.top2000.ui.components.TrackRow
import nl.agroqirax.top2000.ui.components.aboveMiniPlayer
import nl.agroqirax.top2000.ui.components.bottomWithOverlay
import nl.agroqirax.top2000.ui.components.dpadScroll
import nl.agroqirax.top2000.ui.list.ListFilter

/**
 * How a search starts: where it's opened from sets its chips (the List tab its edition and
 * filter, the Likes tab Favourites). [inEdition]: only songs in [year]'s list (latest if null).
 */
data class SearchPreset(
    val query: String = "",
    val year: Int? = null,
    val filter: ListFilter = ListFilter.ALL,
    val inEdition: Boolean = false,
)

/** The chips that work within one edition: they imply "in that edition". */
private val MOVEMENT = listOf(ListFilter.NEW, ListFilter.REENTRIES, ListFilter.RISERS, ListFilter.FALLERS, ListFilter.UNCHANGED)

private data class Chips(val favorites: Boolean, val inEdition: Boolean, val movement: ListFilter?)

data class SearchState(
    val query: String = "",
    val years: List<Int> = emptyList(),
    /** The edition rows show their position in, and [inEdition] and [movement] are about. */
    val year: Int? = null,
    val favorites: Boolean = false,
    val inEdition: Boolean = false,
    /** One of [MOVEMENT], or null. */
    val movement: ListFilter? = null,
    /** False while there's nothing to search for: no words and no chips. */
    val active: Boolean = false,
    /** The results the other way round: the list from 2000 to 1, the biggest movers last. */
    val reversed: Boolean = false,
    val results: List<SearchRow> = emptyList(),
)

/**
 * Searches every song that was ever in the Top 2000, in memory (≈5k rows), by words or position,
 * narrowed by the chips: favourites, in an edition's list, and that list's movers.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModel(container: AppContainer, preset: SearchPreset = SearchPreset()) : ViewModel() {
    private val favorites = FavoritesRepository(container.db, container.clock)
    private val query = MutableStateFlow(preset.query)
    private val chosenYear = MutableStateFlow(preset.year)
    private val reversed = MutableStateFlow(false)
    private val chips = MutableStateFlow(
        preset.filter.takeIf { it in MOVEMENT }.let { movement ->
            Chips(favorites = preset.filter == ListFilter.FAVORITES, inEdition = preset.inEdition || movement != null, movement = movement)
        },
    )
    private val years = container.db.editions().observeAll().map { eds -> eds.map { it.year } }.distinctUntilChanged()
    private val year = combine(chosenYear, years) { y, all -> y?.takeIf { it in all } ?: all.firstOrNull() }.distinctUntilChanged()
    private val rows = year.flatMapLatest { y -> if (y == null) flowOf(emptyList()) else container.db.tracks().searchRows(y) }

    private val options = combine(chips, reversed) { c, r -> c to r }

    val state: StateFlow<SearchState> = combine(query, options, years, year, rows) { q, (c, reverse), all, y, rs ->
        val words = TextNormalizer.tokens(TextNormalizer.title(q))
        val number = q.trim().toIntOrNull()
        val active = words.isNotEmpty() || c.favorites || c.inEdition
        val results = if (!active) {
            emptyList()
        } else {
            rs.filter { r ->
                (words.isEmpty() || (number != null && r.position == number) || words.all { r.searchText.contains(it) }) &&
                    (!c.favorites || r.isFavorite) &&
                    (!c.inEdition || r.position != null) &&
                    (c.movement == null || r.moved(c.movement))
            }.let { list ->
                when {
                    c.movement == ListFilter.RISERS -> list.sortedByDescending { it.previousPosition!! - it.position!! }
                    c.movement == ListFilter.FALLERS -> list.sortedByDescending { it.position!! - it.previousPosition!! }
                    c.inEdition -> list.sortedBy { it.position }
                    else -> list
                }
            }
        }
        SearchState(q, all, y, c.favorites, c.inEdition, c.movement, active, reverse, if (reverse) results.asReversed() else results)
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SearchState())

    fun setQuery(value: String) {
        query.value = value
    }

    fun toggleFavorites() = chips.update { it.copy(favorites = !it.favorites) }

    fun toggleOrder() = reversed.update { !it }

    /** Only songs in [value]'s list; null: every song (positions still shown for the edition chosen last). */
    fun setEdition(value: Int?) {
        if (value != null) chosenYear.value = value
        chips.update { if (value == null) it.copy(inEdition = false, movement = null) else it.copy(inEdition = true) }
    }

    fun toggleMovement(value: ListFilter) = chips.update {
        if (it.movement == value) it.copy(movement = null) else it.copy(movement = value, inEdition = true)
    }

    fun toggleFavorite(row: SearchRow) = viewModelScope.launch { favorites.toggle(row.trackId, row.isFavorite) }
}

private fun SearchRow.moved(filter: ListFilter): Boolean {
    val position = position ?: return false
    return when (filter) {
        ListFilter.NEW -> previousPosition == null && !isReentry
        ListFilter.REENTRIES -> isReentry
        ListFilter.RISERS -> previousPosition != null && previousPosition > position
        ListFilter.FALLERS -> previousPosition != null && previousPosition < position
        ListFilter.UNCHANGED -> previousPosition == position
        else -> true
    }
}

@Composable
fun SearchScreen(onOpenSong: (String) -> Unit, onBack: () -> Unit, preset: SearchPreset = SearchPreset()) {
    val context = LocalContext.current
    val vm: SearchViewModel = viewModel { SearchViewModel(context.container, preset) }
    val state by vm.state.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { SearchField(preset.query, vm::setQuery, autoFocus = preset.query.isEmpty()) },
                navigationIcon = {
                    IconButton(onClick = onBack) { AppIcon(R.drawable.ic_back, stringResource(R.string.action_back)) }
                },
                actions = {
                    IconButton(onClick = vm::toggleOrder) { AppIcon(R.drawable.ic_sort, stringResource(R.string.action_sort)) }
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(top = padding.calculateTopPadding()).fillMaxSize()) {
            SearchChips(state, vm)
            if (state.active && state.results.isEmpty()) {
                Box(Modifier.aboveMiniPlayer().fillMaxSize(), contentAlignment = Alignment.Center) {
                    EmptyState(R.drawable.ic_search, stringResource(R.string.list_empty_title), stringResource(R.string.search_all_empty))
                }
            }
            val list = rememberLazyListState()
            LazyColumn(
                state = list,
                contentPadding = PaddingValues(top = 4.dp, bottom = padding.bottomWithOverlay()),
                modifier = Modifier.fillMaxSize().dpadScroll(list),
            ) {
                items(state.results, key = { it.trackId }) { row ->
                    TrackRow(row.toTimelineRow(), onClick = { onOpenSong(row.trackId) }, onToggleFavorite = { vm.toggleFavorite(row) })
                }
            }
        }
    }
}

/**
 * The search box, the same wherever songs are searched. It keeps its own text and tells
 * [onValueChange]: fed back from a search that answers later, it lost what was typed meanwhile.
 * [initial] is the text it starts with.
 */
@Composable
fun SearchField(initial: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier, autoFocus: Boolean = false) {
    var text by rememberSaveable { mutableStateOf(initial) }
    val change: (String) -> Unit = {
        text = it
        onValueChange(it)
    }
    val focus = remember { FocusRequester() }
    if (autoFocus) LaunchedEffect(Unit) { focus.requestFocus() }
    OutlinedTextField(
        value = text,
        onValueChange = change,
        placeholder = { Text(stringResource(R.string.search_all_hint), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { AppIcon(R.drawable.ic_search, null) },
        trailingIcon = {
            if (text.isNotEmpty()) {
                IconButton(onClick = { change("") }) { AppIcon(R.drawable.ic_close, stringResource(R.string.action_clear)) }
            }
        },
        singleLine = true,
        // Round ends at any height (extraLarge's 28 dp only is when the box is exactly 56 dp).
        shape = CircleShape,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        modifier = modifier.fillMaxWidth().focusRequester(focus),
    )
}

/**
 * The chips under the [SearchField], the same everywhere: Favourites, then apart from it the
 * edition (a menu of years, or every song) and that edition's movers.
 */
@Composable
fun SearchChips(state: SearchState, vm: SearchViewModel, modifier: Modifier = Modifier) {
    // Centred: a chip is drawn in the middle of its taller touch area, the divider isn't.
    LazyRow(
        contentPadding = PaddingValues(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier,
    ) {
        item {
            FilterChip(
                selected = state.favorites,
                onClick = vm::toggleFavorites,
                label = { Text(stringResource(R.string.filter_favorites)) },
                leadingIcon = { AppIcon(R.drawable.ic_favorite, null, Modifier.size(FilterChipDefaults.IconSize)) },
            )
        }
        // Favourites is about you, the rest about an edition's list.
        item {
            Box(Modifier.height(FilterChipDefaults.Height), contentAlignment = Alignment.Center) {
                VerticalDivider(Modifier.height(FilterChipDefaults.Height * 0.75f), color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
        item { EditionChip(state, vm) }
        items(MOVEMENT) { f ->
            FilterChip(
                selected = state.movement == f,
                onClick = { vm.toggleMovement(f) },
                label = { Text(stringResource(filterLabel(f))) },
            )
        }
    }
}

/** "In 2025 ▾": a menu to pick the edition, or every song. */
@Composable
private fun EditionChip(state: SearchState, vm: SearchViewModel) {
    val year = state.year ?: return
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = state.inEdition,
            onClick = { open = true },
            label = { Text(stringResource(R.string.search_in_edition, year)) },
            trailingIcon = { AppIcon(R.drawable.ic_expand_more, null, Modifier.size(FilterChipDefaults.IconSize)) },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            val selected = rememberSelectedFocus()
            DropdownMenuItem(
                text = { Text(stringResource(R.string.search_all_songs), fontWeight = if (!state.inEdition) FontWeight.Bold else null) },
                onClick = { vm.setEdition(null); open = false },
                modifier = if (!state.inEdition) Modifier.focusRequester(selected) else Modifier,
            )
            state.years.forEach { y ->
                val chosen = state.inEdition && y == year
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.search_in_edition, y), fontWeight = if (chosen) FontWeight.Bold else null) },
                    onClick = { vm.setEdition(y); open = false },
                    modifier = if (chosen) Modifier.focusRequester(selected) else Modifier,
                )
            }
        }
    }
}

fun filterLabel(f: ListFilter): Int = when (f) {
    ListFilter.ALL -> R.string.filter_all
    ListFilter.FAVORITES -> R.string.filter_favorites
    ListFilter.NEW -> R.string.filter_new
    ListFilter.REENTRIES -> R.string.filter_reentries
    ListFilter.RISERS -> R.string.filter_risers
    ListFilter.FALLERS -> R.string.filter_fallers
    ListFilter.UNCHANGED -> R.string.filter_unchanged
}
