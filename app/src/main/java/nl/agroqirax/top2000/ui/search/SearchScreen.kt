package nl.agroqirax.top2000.ui.search

import nl.agroqirax.top2000.ui.list.FastScroller
import nl.agroqirax.top2000.ui.components.SortMenu
import nl.agroqirax.top2000.data.prefs.ListSort
import nl.agroqirax.top2000.ui.components.TimeFormat
import androidx.compose.material3.Surface
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.height
import androidx.compose.material3.VerticalDivider
import androidx.compose.ui.text.font.FontWeight
import nl.agroqirax.top2000.ui.components.rememberSelectedFocus
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.composed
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
import androidx.compose.ui.platform.LocalFocusManager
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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.res.pluralStringResource
import kotlinx.coroutines.flow.onStart
import java.util.concurrent.ConcurrentHashMap
import nl.agroqirax.top2000.core.text.ArtistCredits
import nl.agroqirax.top2000.core.text.ArtistIndex
import nl.agroqirax.top2000.core.text.CreditArtist
import nl.agroqirax.top2000.ui.components.CoverImage
import nl.agroqirax.top2000.ui.components.CoverSong
import nl.agroqirax.top2000.core.text.TextNormalizer
import nl.agroqirax.top2000.data.db.SearchRow
import nl.agroqirax.top2000.data.repo.FavoritesRepository
import nl.agroqirax.top2000.ui.components.AppIcon
import nl.agroqirax.top2000.ui.components.EmptyState
import nl.agroqirax.top2000.ui.components.TrackRow
import nl.agroqirax.top2000.ui.components.aboveMiniPlayer
import nl.agroqirax.top2000.ui.components.bottomWithOverlay
import nl.agroqirax.top2000.ui.list.ListFilter

/**
 * How a search starts: the list it's opened from sets its chips (its edition and filter).
 * [inEdition]: only songs in [year]'s list (latest if null).
 */
data class SearchPreset(
    val query: String = "",
    val year: Int? = null,
    val filter: ListFilter = ListFilter.ALL,
    val inEdition: Boolean = false,
)

/** The songs a group header must head on average, or there are none. */
private const val MIN_PER_GROUP = 3

/** Artists shown at most, above the songs: typing on narrows them down. */
private const val MAX_ARTISTS = 3

/** The chips that work within one edition: they imply "in that edition". */
private val MOVEMENT = listOf(ListFilter.NEW, ListFilter.REENTRIES, ListFilter.RISERS, ListFilter.FALLERS, ListFilter.UNCHANGED)

private data class Chips(val favorites: Boolean, val inEdition: Boolean, val movement: ListFilter?)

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

    /** The [count] songs after it aren't in the edition's list. */
    data class NotInList(val count: Int) : SearchItem {
        override val key: Any get() = "out"
    }
}

data class SearchState(
    val query: String = "",
    val years: List<Int> = emptyList(),
    /** The edition rows show their position in, and [inEdition] and [movement] are about. */
    val year: Int? = null,
    val favorites: Boolean = false,
    val inEdition: Boolean = false,
    /** One of [MOVEMENT], or null. */
    val movement: ListFilter? = null,
    val sort: ListSort = ListSort(),
    /** The songs found, in order. */
    val results: List<SearchRow> = emptyList(),
    /** The artists found, then [results] with their group headers. */
    val items: List<SearchItem> = emptyList(),
)

/**
 * Searches every song that was ever in the Top 2000, in memory (≈5k rows), by words or position,
 * narrowed by the chips: favourites, in an edition's list, and that list's movers. With nothing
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
    private val chips = MutableStateFlow(
        preset.filter.takeIf { it in MOVEMENT }.let { movement ->
            Chips(favorites = preset.filter == ListFilter.FAVORITES, inEdition = preset.inEdition || movement != null, movement = movement)
        },
    )
    private val years = container.db.editions().observeAll().map { eds -> eds.map { it.year } }.distinctUntilChanged()
    private val year = combine(chosenYear, years) { y, all -> y?.takeIf { it in all } ?: all.firstOrNull() }.distinctUntilChanged()
    private val rows = year.flatMapLatest { y -> if (y == null) flowOf(emptyList()) else container.db.tracks().searchRows(y) }

    /** Every song, and the artists in their credits (null for a moment: working out who's who takes longer). */
    private val library = combine(rows, container.artistCredits.map(::remembered).onStart<((String) -> List<CreditArtist>)?> { emit(null) }) { rs, split ->
        rs to split?.let { ArtistIndex(rs, SearchRow::artist, it) }
    }.flowOn(Dispatchers.Default)

    // Remembered: the order and groups last chosen, in any search.
    private val options = combine(chips, settings.listSort) { c, o -> c to o }

    val state: StateFlow<SearchState> = combine(query, options, years, year, library) { q, (c, o), all, y, (rs, artists) ->
        val words = TextNormalizer.tokens(TextNormalizer.title(q))
        val number = q.trim().toIntOrNull()
        fun chosen(r: SearchRow) = (!c.favorites || r.isFavorite) &&
            (!c.inEdition || r.position != null) &&
            (c.movement == null || r.moved(c.movement))
        val found = rs.filter { r ->
            (words.isEmpty() || (number != null && r.position == number) || words.all { r.searchText.contains(it) }) && chosen(r)
        }
        val artistItems = artists?.find(q).orEmpty().asSequence().filter { it.songs.any(::chosen) }.take(MAX_ARTISTS).map { a ->
            SearchItem.Artist(a.name, a.songs.size, a.songs.firstOrNull { it.best != null } ?: a.songs.first(), "artist:${a.key}")
        }.toList()
        val items = when (c.movement) {
            ListFilter.RISERS -> found.sortedByDescending { it.previousPosition!! - it.position!! }.ordered(o).map(SearchItem::Song)
            ListFilter.FALLERS -> found.sortedByDescending { it.position!! - it.previousPosition!! }.ordered(o).map(SearchItem::Song)
            else -> grouped(found, o)
        }
        SearchState(q, all, y, c.favorites, c.inEdition, c.movement, o, items.mapNotNull { (it as? SearchItem.Song)?.row }, artistItems + items)
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SearchState())

    fun setQuery(value: String) {
        query.value = value
    }

    fun toggleFavorites() = chips.update { it.copy(favorites = !it.favorites) }

    fun setSort(value: ListSort) {
        viewModelScope.launch { settings.setListSort(value) }
    }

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
            SearchChips(state, vm)
            if (state.items.isEmpty() && state.years.isNotEmpty()) {
                Box(Modifier.aboveMiniPlayer().fillMaxSize(), contentAlignment = Alignment.Center) {
                    EmptyState(R.drawable.ic_search, stringResource(R.string.list_empty_title), stringResource(R.string.search_all_empty))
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
    val notInList = items.firstNotNullOfOrNull { it as? SearchItem.NotInList }?.let { stringResource(R.string.favorites_not_in_list, it.count, state.year ?: 0) }
    fun title(item: SearchItem): String? = when (item) {
        is SearchItem.Hundred -> "${item.start}–${item.start + 99}"
        is SearchItem.Hour -> "${TimeFormat.day(item.time)} · ${TimeFormat.time(item.time)}"
        is SearchItem.NotInList -> notInList
        is SearchItem.Song, is SearchItem.Artist -> null
    }
    // For each item, the index of the header of its group; -1 before any (risers, fallers and few results have none).
    val sections = remember(items) {
        var header = -1
        IntArray(items.size) { i -> if (items[i] !is SearchItem.Song && items[i] !is SearchItem.Artist) header = i; header }
    }
    val list = rememberLazyListState()
    Box(Modifier.fillMaxSize()) {
        LazyColumn(state = list, contentPadding = contentPadding, modifier = Modifier.fillMaxSize().clearFocusOnDrag()) {
            items.forEach { item ->
                when (item) {
                    is SearchItem.Song -> item(key = item.key) {
                        val row = item.row
                        TrackRow(row.toTimelineRow(), onClick = { onOpenSong(row.trackId) }, onToggleFavorite = { onToggleFavorite(row) }, modifier = Modifier.animateItem())
                    }
                    is SearchItem.Artist -> item(key = item.key) {
                        ArtistRow(item, onClick = { onOpenArtist(item.name) }, modifier = Modifier.animateItem())
                    }
                    else -> stickyHeader(key = item.key) { GroupHeader(title(item).orEmpty()) }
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

/** An artist, told apart from the songs by the round picture. */
@Composable
private fun ArtistRow(artist: SearchItem.Artist, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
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

@Composable
private fun GroupHeader(title: String) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Text(
            title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
        )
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
            runCatching { focus.requestFocus() }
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
                leadingIcon = { ChipIcon(ListFilter.FAVORITES) },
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
                leadingIcon = { ChipIcon(f) },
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
            leadingIcon = { AppIcon(R.drawable.ic_calendar, null, Modifier.size(FilterChipDefaults.IconSize)) },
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

fun filterIcon(f: ListFilter): Int = when (f) {
    ListFilter.ALL -> R.drawable.ic_list
    ListFilter.FAVORITES -> R.drawable.ic_favorite
    ListFilter.NEW -> R.drawable.ic_new
    ListFilter.REENTRIES -> R.drawable.ic_replay
    ListFilter.RISERS -> R.drawable.ic_trending_up
    ListFilter.FALLERS -> R.drawable.ic_trending_down
    ListFilter.UNCHANGED -> R.drawable.ic_trending_flat
    ListFilter.DROPOUTS -> R.drawable.ic_dropped_out
}

/** [f]'s icon, sized for a chip. */
@Composable
fun ChipIcon(f: ListFilter) = AppIcon(filterIcon(f), null, Modifier.size(FilterChipDefaults.IconSize))

fun filterLabel(f: ListFilter): Int = when (f) {
    ListFilter.ALL -> R.string.filter_all
    ListFilter.FAVORITES -> R.string.filter_favorites
    ListFilter.NEW -> R.string.filter_new
    ListFilter.REENTRIES -> R.string.filter_reentries
    ListFilter.RISERS -> R.string.filter_risers
    ListFilter.FALLERS -> R.string.filter_fallers
    ListFilter.UNCHANGED -> R.string.filter_unchanged
    ListFilter.DROPOUTS -> R.string.filter_dropouts
}
