package nl.agroqirax.top2000.ui.list

import nl.agroqirax.top2000.ui.components.SortMenu
import nl.agroqirax.top2000.ui.search.ChipIcon
import nl.agroqirax.top2000.ui.search.filterLabel
import nl.agroqirax.top2000.ui.components.aboveMiniPlayer
import nl.agroqirax.top2000.ui.components.bottomWithOverlay
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Stable
import kotlinx.coroutines.CoroutineScope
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
import androidx.compose.material3.FabPosition
import nl.agroqirax.top2000.ui.components.FloatingPill
import nl.agroqirax.top2000.ui.components.OnUserScroll
import nl.agroqirax.top2000.ui.components.SelfScroll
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
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.runtime.DisposableEffect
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
    /** Opens the search, starting with this list's edition and filter. */
    onOpenSearch: (year: Int?, filter: ListFilter) -> Unit = { _, _ -> },
) {
    val context = LocalContext.current
    val vm: TimelineViewModel = viewModel { TimelineViewModel(context.container, initialYear, initialFilter) }
    val state by vm.state.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val grouped = state.filter == ListFilter.ALL
    val byHour = state.sort.byTime && state.hasSchedule
    val items = remember(state.rows, grouped, byHour) { buildItems(state.rows, grouped, byHour) }
    val liveIndex = state.livePosition?.let { pos -> items.indexOfFirst { it is ListItem.Song && it.row.position == pos } } ?: -1

    // Follows the song on air in the whole list; a search or filter result stays where it is
    // (though "Jump to now" still finds the song on air in it). Another year starts over.
    val follow = rememberLiveFollow(listState, liveIndex, enabled = grouped, resetKey = state.year to grouped)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { YearPicker(state.year, state.years, vm::selectYear) },
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack) { AppIcon(R.drawable.ic_back, stringResource(R.string.action_back)) }
                    }
                },
                actions = {
                    IconButton(onClick = { onOpenSearch(state.year, state.filter) }) {
                        AppIcon(R.drawable.ic_search, stringResource(R.string.action_search))
                    }
                    SortMenu(state.sort, vm::setSort)
                },
            )
        },
        floatingActionButton = {
            if (liveIndex >= 0 && !(grouped && follow.following)) {
                FloatingPill(R.drawable.ic_my_location, stringResource(R.string.action_jump_to_now), follow::jump, Modifier.aboveMiniPlayer())
            }
        },
        floatingActionButtonPosition = FabPosition.Center,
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
                byHour = grouped && byHour,
                onScrub = { follow.following = false },
            )
        }
    }
}

/**
 * The edition on air, for the player's List tab: the same list as the List tab, in the same
 * order and groups (its sort button sets them for both), following the song on air, without the
 * year picker, search and filters.
 */
@Composable
fun LiveListContent(year: Int?, onOpenSong: (String) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val vm: TimelineViewModel = viewModel(key = "live-list-$year") { TimelineViewModel(context.container, year) }
    val state by vm.state.collectAsStateWithLifecycle()
    val byHour = state.sort.byTime && state.hasSchedule
    val items = remember(state.rows, byHour) { buildItems(state.rows, grouped = true, byHour = byHour) }
    val liveIndex = state.livePosition?.let { pos -> items.indexOfFirst { it is ListItem.Song && it.row.position == pos } } ?: -1
    val listState = rememberLazyListState()
    val follow = rememberLiveFollow(listState, liveIndex, enabled = true)
    if (items.isEmpty() && !state.loading) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            EmptyState(R.drawable.ic_list, stringResource(R.string.list_empty_title), stringResource(R.string.list_empty_body))
        }
        return
    }
    Box(modifier.fillMaxSize()) {
        TimelineList(
            state, items, listState, onOpenSong, vm::toggleFavorite, PaddingValues(bottom = 80.dp),
            byHour = byHour,
            onScrub = { follow.following = false },
        )
        if (liveIndex >= 0 && !follow.following) {
            FloatingPill(
                R.drawable.ic_my_location,
                stringResource(R.string.action_jump_to_now),
                follow::jump,
                Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
            )
        }
        // No top bar here: the order and groups (shared with the List tab) float in the corner.
        SortMenu(state.sort, vm::setSort, Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 12.dp), filled = true)
    }
}

/** Whether a list is following the song on air, and the way back to it. */
@Stable
internal class LiveFollow(
    private val listState: LazyListState,
    private val scope: CoroutineScope,
    private val state: MutableState<Boolean>,
) {
    var following by state
    var liveIndex = -1

    /** Scrolls made here, to follow along: any other scroll is the user's, and stops following. */
    val self = SelfScroll()

    /** "Jump to now": scrolls to the song on air and follows it again. */
    fun jump() {
        if (liveIndex < 0) return
        scope.launch {
            self.run { listState.animateScrollToItem(liveTarget(liveIndex)) }
            following = true
        }
    }
}

/** Where the song on air goes: two rows down, so the last songs played show above it. */
private fun liveTarget(liveIndex: Int) = (liveIndex - 2).coerceAtLeast(0)

/**
 * Keeps the song on air ([liveIndex], -1 for none) in view as the broadcast moves on, while
 * [enabled], until the user scrolls the list; [LiveFollow.jump] picks it up again. Following
 * starts over when [resetKey] changes.
 */
@Composable
internal fun rememberLiveFollow(listState: LazyListState, liveIndex: Int, enabled: Boolean, resetKey: Any? = Unit): LiveFollow {
    val scope = rememberCoroutineScope()
    // Saved, so a list you scrolled away from stays put when you come back to the tab.
    val following = rememberSaveable(resetKey) { mutableStateOf(true) }
    val follow = remember(listState, following) { LiveFollow(listState, scope, following) }
    follow.liveIndex = liveIndex
    // Keyed on [follow] too: it's replaced when following starts over, and the old one is no longer read.
    OnUserScroll(listState, follow.self) { follow.following = false }
    LaunchedEffect(liveIndex, enabled, follow.following) {
        if (!enabled || !follow.following || liveIndex < 0) return@LaunchedEffect
        // Glide along from song to song; jump when it's further away (just opened, other order).
        val near = listState.layoutInfo.visibleItemsInfo.any { it.index == liveIndex }
        follow.self.run {
            if (near) listState.animateScrollToItem(liveTarget(liveIndex)) else listState.scrollToItem(liveTarget(liveIndex))
        }
    }
    return follow
}

@Composable
private fun TimelineList(
    state: TimelineState,
    items: List<ListItem>,
    listState: LazyListState,
    onOpenSong: (String) -> Unit,
    onToggleFavorite: (TimelineRow) -> Unit,
    contentPadding: PaddingValues,
    /** The list has a header per hour: the scrubber goes from hour to hour instead of song to song. */
    byHour: Boolean,
    /** A drag of the scrubber starts (it scrolls the list without the list's own drag). */
    onScrub: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // For each item, the index of the header of its section.
    val sections = remember(items) {
        var header = 0
        IntArray(items.size) { i -> if (items[i] is ListItem.Header) header = i; header }
    }
    val target = { i: Int -> if (byHour) sections[i] else i }
    // The remote: holding Up or Down jumps (see remoteFastScroll), then lands on a row by its index.
    val fast = remember { RemoteFastScroll() }
    val rowFocus = remember { HashMap<Int, FocusRequester>() }
    Box(modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            contentPadding = contentPadding,
            modifier = Modifier.fillMaxSize().remoteFastScroll(
                listState,
                items.size,
                target,
                fast,
                onJump = onScrub,
                focusRow = { i -> rowFocus[i]?.let { runCatching { it.requestFocus() }.isSuccess } == true },
            ),
        ) {
            items.forEachIndexed { index, item ->
                when (item) {
                    is ListItem.Header -> stickyHeader(key = item.key) { SectionHeader(item.title) }
                    is ListItem.Song -> item(key = item.key) {
                        val focus = remember { FocusRequester() }
                        DisposableEffect(index, focus) {
                            rowFocus[index] = focus
                            onDispose { if (rowFocus[index] === focus) rowFocus.remove(index) }
                        }
                        val row = item.row
                        val live = state.livePosition
                        val played = live != null && row.position > live
                        TrackRow(
                            row = row,
                            onClick = { onOpenSong(row.trackId) },
                            onToggleFavorite = { onToggleFavorite(row) },
                            showTime = state.hasSchedule,
                            played = played,
                            highlighted = row.position == live,
                            modifier = Modifier.animateItem().focusRequester(focus),
                        )
                    }
                }
            }
        }
        FastScroller(
            listState = listState,
            itemCount = items.size,
            // "Sat 27 Dec · 15:00" for an hour; otherwise the position of the song there.
            label = { i ->
                if (byHour) {
                    (items[sections[i]] as? ListItem.Header)?.title.orEmpty()
                } else {
                    (i until items.size).firstNotNullOfOrNull { items[it] as? ListItem.Song }?.let { "#${it.row.position}" }.orEmpty()
                }
            },
            target = target,
            onScrub = onScrub,
            modifier = Modifier.padding(bottom = contentPadding.calculateBottomPadding()),
            remote = fast,
        )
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

/** A list's group header ("1–100", "Sat 27 Dec · 15:00"), sticky. */
@Composable
internal fun SectionHeader(title: String) {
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
    LazyRow(
        contentPadding = PaddingValues(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(ListFilter.entries) { f ->
            FilterChip(
                selected = f == selected,
                onClick = { onSelect(if (f == selected) ListFilter.ALL else f) },
                label = { Text(stringResource(filterLabel(f))) },
                leadingIcon = { ChipIcon(f) },
            )
        }
    }
}
