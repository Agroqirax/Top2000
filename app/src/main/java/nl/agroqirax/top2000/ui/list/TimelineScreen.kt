package nl.agroqirax.top2000.ui.list

import nl.agroqirax.top2000.ui.components.aboveMiniPlayer
import nl.agroqirax.top2000.ui.components.bottomWithOverlay
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import nl.agroqirax.top2000.R
import nl.agroqirax.top2000.container
import nl.agroqirax.top2000.data.db.TimelineRow
import nl.agroqirax.top2000.ui.components.AppIcon
import nl.agroqirax.top2000.ui.components.EmptyState
import nl.agroqirax.top2000.ui.components.TimeFormat
import nl.agroqirax.top2000.ui.components.TrackRow
import nl.agroqirax.top2000.ui.components.YearPicker

private sealed interface ListItem {
    val key: Any

    data class Header(val title: String, override val key: Any) : ListItem
    data class Song(val row: TimelineRow) : ListItem {
        override val key: Any get() = row.position * 10_000 + row.year
    }
}

@Composable
fun TimelineScreen(
    onOpenSong: (String) -> Unit,
    initialYear: Int? = null,
    initialFilter: ListFilter = ListFilter.ALL,
    /** Shows a back arrow: the list was opened from another screen rather than as a tab. */
    onBack: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val vm: TimelineViewModel = viewModel { TimelineViewModel(context.container, initialYear, initialFilter) }
    val state by vm.state.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var searching by rememberSaveable { mutableStateOf(false) }

    val grouped = state.filter == ListFilter.ALL && state.query.isBlank()
    val items = remember(state.rows, grouped, state.broadcastOrder, state.hasSchedule) {
        buildItems(state.rows, grouped, state.broadcastOrder && state.hasSchedule)
    }
    val liveIndex = state.livePosition?.let { pos -> items.indexOfFirst { it is ListItem.Song && it.row.position == pos } }

    // Open at the song on air the first time a live edition is shown.
    var autoScrolledFor by rememberSaveable { mutableStateOf<Int?>(null) }
    LaunchedEffect(liveIndex, state.year) {
        if (liveIndex != null && liveIndex >= 0 && autoScrolledFor != state.year) {
            listState.scrollToItem((liveIndex - 2).coerceAtLeast(0))
            autoScrolledFor = state.year
        }
    }

    Scaffold(
        topBar = {
            if (searching) {
                SearchTopBar(state.query, vm::setQuery, onClose = { searching = false; vm.setQuery("") })
            } else {
                TopAppBar(
                    title = { YearPicker(state.year, state.years, vm::selectYear) },
                    navigationIcon = {
                        if (onBack != null) {
                            IconButton(onClick = onBack) { AppIcon(R.drawable.ic_back, stringResource(R.string.action_back)) }
                        }
                    },
                    actions = {
                        IconButton(onClick = { searching = true }) {
                            AppIcon(R.drawable.ic_search, stringResource(R.string.action_search))
                        }
                        IconButton(onClick = vm::toggleOrder) {
                            AppIcon(R.drawable.ic_sort, stringResource(R.string.action_sort))
                        }
                    },
                )
            }
        },
        floatingActionButton = {
            if (liveIndex != null && liveIndex >= 0) {
                ExtendedFloatingActionButton(
                    onClick = { scope.launch { listState.animateScrollToItem((liveIndex - 2).coerceAtLeast(0)) } },
                    modifier = Modifier.aboveMiniPlayer(),
                    icon = { AppIcon(R.drawable.ic_my_location, null) },
                    text = { Text(stringResource(R.string.action_jump_to_now)) },
                )
            }
        },
    ) { padding ->
        Column(Modifier.padding(top = padding.calculateTopPadding()).fillMaxSize()) {
            FilterRow(state.filter, vm::setFilter)
            if (items.isEmpty() && !state.loading) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    EmptyState(R.drawable.ic_search, stringResource(R.string.list_empty_title), stringResource(R.string.list_empty_body))
                }
            }
            TimelineList(
                state = state,
                items = items,
                listState = listState,
                onOpenSong = onOpenSong,
                onToggleFavorite = vm::toggleFavorite,
                contentPadding = PaddingValues(bottom = padding.bottomWithOverlay(80.dp)),
            )
        }
    }
}

/**
 * The edition on air, for the player's List tab: the same list as the List tab, in broadcast
 * order, opened at the song on air, without the year picker, search and filters.
 */
@Composable
fun LiveListContent(year: Int?, onOpenSong: (String) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val vm: TimelineViewModel = viewModel(key = "live-list-$year") { TimelineViewModel(context.container, year) }
    val state by vm.state.collectAsStateWithLifecycle()
    val items = remember(state.rows, state.broadcastOrder, state.hasSchedule) {
        buildItems(state.rows, grouped = true, byHour = state.broadcastOrder && state.hasSchedule)
    }
    val liveIndex = state.livePosition?.let { pos -> items.indexOfFirst { it is ListItem.Song && it.row.position == pos } } ?: -1
    // Starts at the song on air every time the tab opens (the list isn't kept between openings).
    val listState = rememberLazyListState()
    var scrolled by remember { mutableStateOf(false) }
    LaunchedEffect(liveIndex) {
        if (liveIndex >= 0 && !scrolled) {
            listState.scrollToItem((liveIndex - 2).coerceAtLeast(0))
            scrolled = true
        }
    }
    if (items.isEmpty() && !state.loading) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            EmptyState(R.drawable.ic_list, stringResource(R.string.list_empty_title), stringResource(R.string.list_empty_body))
        }
        return
    }
    TimelineList(state, items, listState, onOpenSong, vm::toggleFavorite, PaddingValues(bottom = 16.dp), modifier)
}

@Composable
private fun TimelineList(
    state: TimelineState,
    items: List<ListItem>,
    listState: LazyListState,
    onOpenSong: (String) -> Unit,
    onToggleFavorite: (TimelineRow) -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    LazyColumn(state = listState, contentPadding = contentPadding, modifier = modifier.fillMaxSize()) {
        for (item in items) {
            when (item) {
                is ListItem.Header -> stickyHeader(key = item.key) { SectionHeader(item.title) }
                is ListItem.Song -> item(key = item.key) {
                    val row = item.row
                    val live = state.livePosition
                    val played = live != null && state.broadcastOrder && row.position > live
                    TrackRow(
                        row = row,
                        onClick = { onOpenSong(row.trackId) },
                        onToggleFavorite = { onToggleFavorite(row) },
                        showTime = state.hasSchedule,
                        played = played,
                        highlighted = row.position == live,
                        modifier = Modifier.animateItem(),
                    )
                }
            }
        }
    }
}

private fun buildItems(rows: List<TimelineRow>, grouped: Boolean, byHour: Boolean): List<ListItem> {
    if (!grouped) return rows.map { ListItem.Song(it) }
    val out = ArrayList<ListItem>(rows.size + 200)
    var lastGroup: Long? = null
    for (row in rows) {
        val time = row.plannedTime
        val group: Long
        val title: String
        if (byHour && time != null) {
            group = TimeFormat.hourKey(time)
            title = "${TimeFormat.day(time)} · ${TimeFormat.time(time - time % 3600)}"
        } else {
            val block = (row.position - 1) / 100
            group = block.toLong()
            title = "${block * 100 + 1}–${block * 100 + 100}"
        }
        if (group != lastGroup) {
            out += ListItem.Header(title, "h$group")
            lastGroup = group
        }
        out += ListItem.Song(row)
    }
    return out
}

@Composable
private fun SectionHeader(title: String) {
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

@Composable
private fun FilterRow(selected: ListFilter, onSelect: (ListFilter) -> Unit) {
    fun label(f: ListFilter) = when (f) {
        ListFilter.ALL -> R.string.filter_all
        ListFilter.FAVORITES -> R.string.filter_favorites
        ListFilter.NEW -> R.string.filter_new
        ListFilter.REENTRIES -> R.string.filter_reentries
        ListFilter.RISERS -> R.string.filter_risers
        ListFilter.FALLERS -> R.string.filter_fallers
        ListFilter.UNCHANGED -> R.string.filter_unchanged
    }
    LazyRow(
        contentPadding = PaddingValues(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(ListFilter.entries) { f ->
            FilterChip(
                selected = f == selected,
                onClick = { onSelect(if (f == selected) ListFilter.ALL else f) },
                label = { Text(stringResource(label(f))) },
            )
        }
    }
}

@Composable
private fun SearchTopBar(query: String, onQuery: (String) -> Unit, onClose: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    TopAppBar(
        title = {
            TextField(
                value = query,
                onValueChange = onQuery,
                placeholder = { Text(stringResource(R.string.search_hint)) },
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
            IconButton(onClick = onClose) { AppIcon(R.drawable.ic_back, stringResource(R.string.action_back)) }
        },
        actions = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQuery("") }) { AppIcon(R.drawable.ic_close, stringResource(R.string.action_clear)) }
            }
        },
    )
}
