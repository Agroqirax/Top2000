package nl.agroqirax.top2000.ui.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import java.util.concurrent.ConcurrentHashMap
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
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import nl.agroqirax.top2000.ui.components.KeepPlaceOnSort
import nl.agroqirax.top2000.ui.components.tryRequestFocus
import nl.agroqirax.top2000.AppContainer
import nl.agroqirax.top2000.R
import nl.agroqirax.top2000.container
import nl.agroqirax.top2000.core.text.ArtistCredits
import nl.agroqirax.top2000.core.text.ArtistIndex
import nl.agroqirax.top2000.core.text.CreditArtist
import nl.agroqirax.top2000.core.text.TextNormalizer
import nl.agroqirax.top2000.data.db.SearchRow
import nl.agroqirax.top2000.data.prefs.ListSort
import nl.agroqirax.top2000.data.repo.FavoritesRepository
import nl.agroqirax.top2000.ui.components.AppIcon
import nl.agroqirax.top2000.ui.components.CoverImage
import nl.agroqirax.top2000.ui.components.CoverSong
import nl.agroqirax.top2000.ui.components.EmptyState
import nl.agroqirax.top2000.ui.components.LEAD_WIDTH
import nl.agroqirax.top2000.ui.components.SortMenu
import nl.agroqirax.top2000.ui.components.TimeFormat
import nl.agroqirax.top2000.ui.components.TrackRow
import nl.agroqirax.top2000.ui.components.aboveMiniPlayer
import nl.agroqirax.top2000.ui.components.bottomWithOverlay
import nl.agroqirax.top2000.ui.components.rememberSelectedFocus
import nl.agroqirax.top2000.ui.list.FastScroller
import nl.agroqirax.top2000.ui.list.FilterRow
import nl.agroqirax.top2000.ui.list.Filters
import nl.agroqirax.top2000.ui.list.ListFilter
import nl.agroqirax.top2000.ui.list.SectionHeader

/**
 * How a search starts: the list it's opened from sets its chips (its edition and filters).
 * [inEdition]: only songs in [year]'s list (latest if null).
 */
data class SearchPreset(
    val query: String = "",
    val year: Int? = null,
    val filters: Filters = Filters(),
    val inEdition: Boolean = false,
)

/** The songs a group header must head on average, or there are none. */
private const val MIN_PER_GROUP = 3

/** Artists shown at most, above the songs: typing on narrows them down. */
private const val MAX_ARTISTS = 3

/** What the chips are set to. [inEdition]: only songs in the chosen edition's list. */
private data class Chips(val filters: Filters, val inEdition: Boolean)

/** What the chips show. They don't wait for the songs, which take a moment to load. */
data class SearchBar(
    val filters: Filters = Filters(),
    val inEdition: Boolean = false,
    /** The edition [inEdition] and most of [filters] are about. */
    val year: Int? = null,
    /** The edition before [year], null for the first. */
    val previousYear: Int? = null,
    /** Every edition, newest first; empty until loaded. */
    val years: List<Int> = emptyList(),
)

/** The chips in force, with the rows of [SearchBar.previousYear]'s list for [ListFilter.DROPOUTS] only. */
private class Selection(val bar: SearchBar, val previousRows: List<SearchRow>)

/** A line of the results: an artist, a song, or the header of a group. */
sealed interface SearchItem {
    val key: Any

    data class Song(val row: SearchRow) : SearchItem {
        override val key: Any get() = row.trackId
    }

    /** An artist with [songs] in the Top 2000 ever, shown with the cover of the [best] placed. */
    data class Artist(val name: String, val songs: Int, val best: SearchRow, override val key: String) : SearchItem

    /** Positions [start] to [start] + 99. */
    data class Hundred(val start: Int) : SearchItem {
        override val key: Any get() = "c$start"
    }

    /** The hour starting at [time] (epoch seconds) of the broadcast. */
    data class Hour(val time: Long) : SearchItem {
        override val key: Any get() = "h$time"
    }

    /** The songs after it were in the edition before, and have their position in that. */
    data object DroppedOut : SearchItem {
        override val key: Any get() = "dropped"
    }

    /** The [count] songs after it aren't in the edition's list. */
    data class NotInList(val count: Int) : SearchItem {
        override val key: Any get() = "out"
    }
}

data class SearchState(
    val query: String = "",
    /** The chips [results] are for. */
    val bar: SearchBar = SearchBar(),
    val loading: Boolean = true,
    val sort: ListSort = ListSort(),
    /** The songs found, in order. */
    val results: List<SearchRow> = emptyList(),
    /** The artists found, then [results] with their group headers. */
    val items: List<SearchItem> = emptyList(),
) {
    /** The songs' positions are from the edition before: their movement and time would mislead. */
    val droppedOut: Boolean get() = bar.filters.list == ListFilter.DROPOUTS
}

/**
 * Searches every song that was ever in the Top 2000, in memory (≈5k rows), by words or position,
 * narrowed by the chips: an edition's list or every song, and the list's own filters. With nothing
 * typed it lists all the chips let through. Songs in the edition's list come first, by position
 * and grouped ([ListSort]); the rest after them, best-placed ever first. Risers and fallers go
 * by how far they moved instead, without groups.
 *
 * Artists whose name matches what's typed come before the songs, if the chips let any of their
 * songs through.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModel(container: AppContainer, preset: SearchPreset = SearchPreset()) : ViewModel() {
    private val favorites = FavoritesRepository(container.db, container.clock)
    private val settings = container.settings
    private val query = MutableStateFlow(preset.query)
    private val chosenYear = MutableStateFlow(preset.year)
    private val chips = MutableStateFlow(Chips(preset.filters, preset.inEdition || preset.filters.list != null))
    private val years = container.db.editions().observeAll().map { eds -> eds.map { it.year } }.distinctUntilChanged()
    private val year = combine(chosenYear, years) { y, all -> y?.takeIf { it in all } ?: all.firstOrNull() }.distinctUntilChanged()
    private val rows = year.flatMapLatest { y -> if (y == null) flowOf(emptyList()) else container.db.tracks().searchRows(y) }

    /** Every song, and the artists in their credits (null for a moment: working out who's who takes longer). */
    private val library = combine(rows, container.artistCredits.map(::remembered).onStart<((String) -> List<CreditArtist>)?> { emit(null) }) { rs, split ->
        rs to split?.let { ArtistIndex(rs, SearchRow::artist, it) }
    }.flowOn(Dispatchers.Default)

    private val chosen = combine(chips, year, years) { c, y, all ->
        val previous = all.filter { y != null && it < y }.maxOrNull()
        // Nothing can have dropped out of the first edition.
        val filters = if (c.filters.list == ListFilter.DROPOUTS && previous == null) c.filters.copy(list = null) else c.filters
        SearchBar(filters, c.inEdition, y, previous, all)
    }.distinctUntilChanged()

    val bar: StateFlow<SearchBar> = chosen.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        SearchBar(preset.filters, chips.value.inEdition, preset.year),
    )

    // Together with the previous edition's songs, so there's no moment without results while those load.
    private val selection = chosen.flatMapLatest { b ->
        val previous = b.previousYear.takeIf { b.filters.list == ListFilter.DROPOUTS }
        if (previous == null) flowOf(Selection(b, emptyList())) else container.db.tracks().searchRows(previous).map { Selection(b, it) }
    }

    // Remembered: the order and groups last chosen, in any search.
    private val options = combine(selection, settings.listSort) { s, o -> s to o }

    val state: StateFlow<SearchState> = combine(query, options, library) { q, (selection, o), (rs, artists) ->
        val bar = selection.bar
        val filters = bar.filters
        val words = TextNormalizer.tokens(TextNormalizer.title(q))
        val number = q.trim().toIntOrNull()
        val candidates = if (filters.list == ListFilter.DROPOUTS) {
            val current = rs.mapNotNullTo(HashSet()) { r -> r.trackId.takeIf { r.position != null } }
            selection.previousRows.filter { it.position != null && it.trackId !in current && (!filters.favorites || it.isFavorite) }
        } else {
            rs.filter { r -> (!bar.inEdition || r.position != null) && r.passes(filters) }
        }
        val found = candidates.filter { r ->
            words.isEmpty() || (number != null && r.position == number) || words.all { r.searchText.contains(it) }
        }
        val ids = candidates.mapTo(HashSet()) { it.trackId }
        val artistItems = artists?.find(q).orEmpty().asSequence().filter { a -> a.songs.any { it.trackId in ids } }.take(MAX_ARTISTS).map { a ->
            SearchItem.Artist(a.name, a.songs.size, a.songs.firstOrNull { it.best != null } ?: a.songs.first(), "artist:${a.key}")
        }.toList()
        val items = when (filters.list) {
            // The biggest movers first, whatever the order, as in the edition's list.
            ListFilter.RISERS -> found.sortedByDescending { it.previousPosition!! - it.position!! }.map(SearchItem::Song)
            ListFilter.FALLERS -> found.sortedByDescending { it.position!! - it.previousPosition!! }.map(SearchItem::Song)
            ListFilter.DROPOUTS -> found.sortedBy { it.position }.ordered(o).map(SearchItem::Song).let { if (it.isEmpty()) it else listOf(SearchItem.DroppedOut) + it }
            else -> grouped(found, o)
        }
        SearchState(q, bar, loading = false, o, items.mapNotNull { (it as? SearchItem.Song)?.row }, artistItems + items)
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SearchState())

    fun setQuery(value: String) {
        query.value = value
    }

    fun setSort(value: ListSort) {
        viewModelScope.launch { settings.setListSort(value) }
    }

    /** Only songs in [value]'s list; null: every song (positions still shown for the edition chosen last). */
    fun setEdition(value: Int?) {
        if (value != null) chosenYear.value = value
        chips.update { if (value != null) it.copy(inEdition = true) else Chips(it.filters.copy(list = null), inEdition = false) }
    }

    /** All but favourites are about an edition's list: those go to the edition chosen last. */
    fun setFilters(value: Filters) = chips.update { Chips(value, it.inEdition || value.list != null) }

    fun toggleFavorite(row: SearchRow) = viewModelScope.launch { favorites.toggle(row.trackId, row.isFavorite) }
}

/** [ArtistCredits.split] that works out each credit once: the songs come again with every favourite. */
private fun remembered(credits: ArtistCredits): (String) -> List<CreditArtist> {
    val known = ConcurrentHashMap<String, List<CreditArtist>>()
    return { credit -> known.getOrPut(credit) { credits.split(credit) } }
}

private fun <T> List<T>.ordered(sort: ListSort) = if (sort.descending) asReversed() else this

/** Songs in the list by position under a header per 100 or per hour (when planned), then the rest. */
private fun grouped(found: List<SearchRow>, sort: ListSort): List<SearchItem> {
    val (inList, rest) = found.partition { it.position != null }
    val sorted = inList.sortedBy { it.position }.ordered(sort)
    fun header(row: SearchRow): SearchItem {
        val time = row.plannedTime
        return if (sort.byTime && time != null) SearchItem.Hour(time - time % 3600) else SearchItem.Hundred((row.position!! - 1) / 100 * 100 + 1)
    }
    // A header is worth it when it heads a few songs; for a handful of hits spread over the
    // list each would get its own, so then they're just in order.
    val groups = sorted.map(::header).distinct().size
    val withHeaders = sorted.size >= groups * MIN_PER_GROUP
    return buildList(found.size + 40) {
        var last: SearchItem? = null
        sorted.forEach { row ->
            if (withHeaders) {
                val header = header(row)
                if (header != last) add(header)
                last = header
            }
            add(SearchItem.Song(row))
        }
        if (rest.isNotEmpty()) {
            if (inList.isNotEmpty()) add(SearchItem.NotInList(rest.size))
            rest.forEach { add(SearchItem.Song(it)) }
        }
    }
}

private fun SearchRow.passes(filters: Filters): Boolean = (!filters.favorites || isFavorite) && when (filters.list) {
    null -> true
    ListFilter.NEW -> position != null && previousPosition == null && !isReentry
    ListFilter.REENTRIES -> isReentry
    ListFilter.RISERS -> position != null && previousPosition != null && previousPosition > position
    ListFilter.FALLERS -> position != null && previousPosition != null && previousPosition < position
    ListFilter.UNCHANGED -> position != null && previousPosition == position
    // Not in this edition's rows: see SearchViewModel.
    ListFilter.DROPOUTS -> false
}

@Composable
fun SearchScreen(onOpenSong: (String) -> Unit, onOpenArtist: (String) -> Unit, onBack: () -> Unit, preset: SearchPreset = SearchPreset()) {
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
                actions = { SortMenu(state.sort, vm::setSort) },
            )
        },
    ) { padding ->
        Column(Modifier.padding(top = padding.calculateTopPadding()).fillMaxSize()) {
            SearchChips(vm)
            if (state.items.isEmpty() && !state.loading) {
                Box(Modifier.aboveMiniPlayer().fillMaxSize(), contentAlignment = Alignment.Center) {
                    EmptyState(R.drawable.ic_search, stringResource(R.string.list_empty_title), stringResource(if (state.bar.inEdition || state.bar.filters.active) R.string.list_empty_body else R.string.search_all_empty))
                }
            }
            SearchResults(state, onOpenSong, onOpenArtist, vm::toggleFavorite, PaddingValues(top = 4.dp, bottom = padding.bottomWithOverlay()))
        }
    }
}

/** The results under their group headers, with a scrubber that shows the group it's at. */
@Composable
private fun SearchResults(
    state: SearchState,
    onOpenSong: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    onToggleFavorite: (SearchRow) -> Unit,
    contentPadding: PaddingValues,
) {
    val items = state.items
    val notInList = items.firstNotNullOfOrNull { it as? SearchItem.NotInList }?.let { stringResource(R.string.favorites_not_in_list, it.count, state.bar.year ?: 0) }
    val droppedOut = stringResource(R.string.list_dropped_out, state.bar.previousYear ?: 0, state.bar.year ?: 0)
    fun title(item: SearchItem): String? = when (item) {
        is SearchItem.Hundred -> "${item.start}–${item.start + 99}"
        is SearchItem.Hour -> "${TimeFormat.day(item.time)} · ${TimeFormat.time(item.time)}"
        is SearchItem.NotInList -> notInList
        SearchItem.DroppedOut -> droppedOut
        is SearchItem.Song, is SearchItem.Artist -> null
    }
    // For each item, the index of the header of its group; -1 where there are none (risers, fallers, few results), or just one for all.
    val sections = remember(items) {
        var header = -1
        IntArray(items.size) { i -> if (items[i] is SearchItem.Hundred || items[i] is SearchItem.Hour || items[i] is SearchItem.NotInList) header = i; header }
    }
    val list = rememberLazyListState()
    // The list holds on to its first row by key, so what comes in above it (the artists, a moment
    // after the songs) would stay out of sight. At the top, stay at the top.
    val shown = remember { arrayOf(items) }
    SideEffect {
        if (shown[0] !== items) {
            shown[0] = items
            if (list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset == 0) list.requestScrollToItem(0)
        }
    }
    KeepPlaceOnSort(list, items, state.sort) { (it as? SearchItem.Song)?.key }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(state = list, contentPadding = contentPadding, modifier = Modifier.fillMaxSize().clearFocusOnDrag()) {
            items.forEach { item ->
                when (item) {
                    is SearchItem.Song -> item(key = item.key) {
                        val row = item.row
                        TrackRow(
                            row.toTimelineRow(),
                            onClick = { onOpenSong(row.trackId) },
                            onToggleFavorite = { onToggleFavorite(row) },
                            showTime = !state.droppedOut,
                            showDelta = !state.droppedOut,
                            modifier = Modifier.animateItem(),
                        )
                    }
                    is SearchItem.Artist -> item(key = item.key) {
                        ArtistRow(item, onClick = { onOpenArtist(item.name) }, modifier = Modifier.animateItem())
                    }
                    else -> stickyHeader(key = item.key) { SectionHeader(title(item).orEmpty()) }
                }
            }
        }
        FastScroller(
            listState = list,
            itemCount = items.size,
            // The group it's at; without groups, the position of the song there.
            label = { i ->
                sections.getOrNull(i)?.takeIf { it >= 0 }?.let { title(items[it]) }
                    ?: (items.getOrNull(i) as? SearchItem.Artist)?.name
                    ?: (items.getOrNull(i) as? SearchItem.Song)?.row?.position?.let { "#$it" }.orEmpty()
            },
            // By the hour it goes from hour to hour, as in the edition's list.
            target = { i -> sections[i].takeIf { state.sort.byTime && it >= 0 } ?: i },
            onScrub = {},
            modifier = Modifier.padding(bottom = contentPadding.calculateBottomPadding()),
        )
    }
}

/** An artist, told apart from the songs by the round picture, and a person where those have their position. */
@Composable
private fun ArtistRow(artist: SearchItem.Artist, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 12.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.width(LEAD_WIDTH), contentAlignment = Alignment.CenterEnd) {
            Icon(painterResource(R.drawable.ic_person), null, tint = MaterialTheme.colorScheme.outline)
        }
        CoverImage(artist.best.coverUrl, 48.dp, corner = 24.dp, song = CoverSong(artist.best.artist, artist.best.title))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(artist.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                pluralStringResource(R.plurals.search_artist, artist.songs, artist.songs),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

/**
 * The search box, the same wherever songs are searched. It keeps its own text and tells
 * [onValueChange]: fed back from a search that answers later, it lost what was typed meanwhile.
 * [initial] is the text it starts with; [autoFocus] focuses it once, when it first shows (not
 * again on coming back to it).
 *
 * It lets go of focus (and the keyboard goes) on the keyboard's search key, on Escape, and also when the keyboard is closed some other way (Back): otherwise the cursor
 * stayed in it and the keyboard came back at the next tap anywhere. Lists under it can do the
 * same while they're dragged: see [clearFocusOnDrag].
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchField(initial: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier, autoFocus: Boolean = false) {
    var text by rememberSaveable { mutableStateOf(initial) }
    val change: (String) -> Unit = {
        text = it
        onValueChange(it)
    }
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    var focused by remember { mutableStateOf(false) }
    var focusedOnce by rememberSaveable { mutableStateOf(false) }
    if (autoFocus && !focusedOnce) {
        LaunchedEffect(Unit) {
            focusedOnce = true
            focus.tryRequestFocus()
        }
    }
    val ime = WindowInsets.isImeVisible
    var imeWasVisible by remember { mutableStateOf(false) }
    LaunchedEffect(ime) {
        if (imeWasVisible && !ime && focused) focusManager.clearFocus()
        imeWasVisible = ime
    }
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
        // The results show as you type: the search key only puts the keyboard away.
        keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
        modifier = modifier
            .fillMaxWidth()
            .focusRequester(focus)
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { e ->
                if (e.key == Key.Escape && e.type == KeyEventType.KeyDown) {
                    focusManager.clearFocus()
                    true
                } else {
                    false
                }
            },
    )
}

/**
 * For a list under a [SearchField]: dragging it (by touch) takes focus away from the box, so the
 * keyboard goes and the results can be seen.
 */
fun Modifier.clearFocusOnDrag(): Modifier = composed {
    val focusManager = LocalFocusManager.current
    val connection = remember(focusManager) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y != 0f) focusManager.clearFocus()
                return Offset.Zero
            }
        }
    }
    nestedScroll(connection)
}

/**
 * The chips under the [SearchField], the same everywhere: the edition (a menu of years, or all of
 * them), then the filters of the edition's list.
 */
@Composable
fun SearchChips(vm: SearchViewModel, modifier: Modifier = Modifier) {
    val bar by vm.bar.collectAsStateWithLifecycle()
    FilterRow(bar.filters, firstEdition = bar.years.isNotEmpty() && bar.previousYear == null, vm::setFilters, modifier) {
        item { EditionChip(bar, vm::setEdition) }
        item {
            VerticalDivider(Modifier.height(FilterChipDefaults.Height * 0.75f), color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

/** "In 2025 ▾" or "All years ▾": a menu to pick the edition, or every song. */
@Composable
private fun EditionChip(bar: SearchBar, onChoose: (Int?) -> Unit) {
    val year = bar.year.takeIf { bar.inEdition }
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = bar.inEdition,
            onClick = { open = true },
            label = { Text(if (year != null) stringResource(R.string.search_in_edition, year) else stringResource(R.string.search_all_years)) },
            leadingIcon = { AppIcon(R.drawable.ic_calendar, null, Modifier.size(FilterChipDefaults.IconSize)) },
            trailingIcon = { AppIcon(R.drawable.ic_expand_more, null, Modifier.size(FilterChipDefaults.IconSize)) },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            val selected = rememberSelectedFocus()
            DropdownMenuItem(
                text = { Text(stringResource(R.string.search_all_years), fontWeight = if (!bar.inEdition) FontWeight.Bold else null) },
                onClick = { onChoose(null); open = false },
                modifier = if (!bar.inEdition) Modifier.focusRequester(selected) else Modifier,
            )
            bar.years.forEach { y ->
                val chosen = y == year
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.search_in_edition, y), fontWeight = if (chosen) FontWeight.Bold else null) },
                    onClick = { onChoose(y); open = false },
                    modifier = if (chosen) Modifier.focusRequester(selected) else Modifier,
                )
            }
        }
    }
}
