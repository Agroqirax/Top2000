package nl.agroqirax.top2000.ui.list

import nl.agroqirax.top2000.ui.components.SortMenu
import nl.agroqirax.top2000.ui.search.ChipIcon
import nl.agroqirax.top2000.ui.search.filterLabel
import nl.agroqirax.top2000.ui.components.aboveMiniPlayer
import nl.agroqirax.top2000.ui.components.bottomWithOverlay
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Stable
import kotlinx.coroutines.CoroutineScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.material3.FabPosition
import nl.agroqirax.top2000.ui.components.FloatingPill
import nl.agroqirax.top2000.ui.components.OnUserScroll
import nl.agroqirax.top2000.ui.components.SelfScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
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
import nl.agroqirax.top2000.ui.player.CompactPlayer
import nl.agroqirax.top2000.ui.player.PlayerTheme
import nl.agroqirax.top2000.ui.player.PlayerUi

private sealed interface ListItem {
    val key: Any

    data class Start(val countdown: Countdown) : ListItem {
        override val key: Any get() = "start"
    }
    /** The player, when it's in the list (see InlinePlayer.kt). */
    data object Player : ListItem {
        override val key: Any get() = PLAYER_KEY
    }
    data class Header(val title: String, override val key: Any) : ListItem
    data class Song(val row: TimelineRow) : ListItem {
        override val key: Any get() = row.position * 10_000 + row.year
    }
}

/** What the list is opened for, from outside it: see [TimelineScreen]. */
object ListRequest {
    /** The song on air, in the newest edition, with the whole player. */
    const val NOW = 0
}

/**
 * The app's first page: an edition's list, following the song on air during the broadcast. With
 * [player] that's in the list, at the song on air, and one row of it floats at the bottom while
 * it's out of view (a debug option pins it above the list instead, shrinking to one row while the
 * list is scrolled). Without, it's shown somewhere else (beside the list).
 *
 * [request]: the edition to go to, or [ListRequest.NOW]; [onRequestShown] once that's done.
 */
@Composable
internal fun TimelineScreen(
    player: PlayerUi?,
    onOpenSong: (String) -> Unit,
    /** Opens the search, starting with this list's edition and filter. */
    onOpenSearch: (year: Int?, filter: ListFilter) -> Unit,
    onOpenSettings: () -> Unit,
    request: Int? = null,
    onRequestShown: () -> Unit = {},
) {
    val context = LocalContext.current
    val vm: TimelineViewModel = viewModel { TimelineViewModel(context.container) }
    val state by vm.state.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val grouped = state.filter == ListFilter.ALL
    val byHour = state.sort.byTime && state.hasSchedule
    val droppedOut = if (state.filter == ListFilter.DROPOUTS && state.rows.isNotEmpty()) {
        stringResource(R.string.list_dropped_out, state.previousYear ?: 0, state.year ?: 0)
    } else {
        null
    }
    val songs = remember(state.rows, grouped, byHour, state.countdown, droppedOut) { buildItems(state.rows, grouped, byHour, state.countdown, droppedOut) }

    // Null until the setting is read: a player in neither place for a moment, not in the wrong one.
    val playerInList by context.container.settings.playerInList.collectAsStateWithLifecycle(initialValue = null)
    val pinned = player.takeIf { playerInList == false }
    val inList = player.takeIf { playerInList == true }
    val np = inList?.state?.nowPlaying
    val newest = state.year == state.years.firstOrNull()
    // Between songs [playing] is null, and the player goes next to the song that comes next.
    val live = state.livePosition != null && np?.edition?.year == state.year
    val playing = np?.position.takeIf { live }
    val coming = (np?.onAir?.upcoming ?: state.livePosition).takeIf { live }
    val items = remember(songs, inList != null, grouped, newest, playing, coming, state.sort.descending) {
        if (inList != null && grouped && newest && songs.isNotEmpty()) withPlayer(songs, playing, coming, state.sort.descending) else songs
    }
    val playerIndex = if (inList == null) -1 else items.indexOf(ListItem.Player)
    val liveIndex = when {
        playerIndex >= 0 -> if (live) playerIndex else -1
        else -> state.livePosition?.takeIf { state.filter != ListFilter.DROPOUTS }
            ?.let { pos -> items.indexOfFirst { it is ListItem.Song && it.row.position == pos } } ?: -1
    }

    // Follows the song on air in the whole list; a search or filter result stays where it is
    // (though "Jump to now" still finds the song on air in it). Another year starts over.
    val follow = rememberLiveFollow(listState, liveIndex, enabled = grouped, resetKey = state.year to grouped)
    val collapse = rememberPlayerCollapse(listState)
    val playerAway by rememberPlayerAway(listState)
    val scope = rememberCoroutineScope()
    /** Scroll to the player in the list, once it's in there. */
    var toPlayer by remember { mutableStateOf(false) }
    LaunchedEffect(toPlayer, playerIndex) {
        if (!toPlayer || playerIndex < 0) return@LaunchedEffect
        toPlayer = false
        if (liveIndex >= 0) follow.jump() else scope.launch { follow.self.run { listState.animateScrollToItem(playerIndex) } }
    }

    /** Back to the song on air, from another edition or filter too. */
    fun showNow() {
        vm.showNewest()
        follow.following = true
        collapse.expand()
        toPlayer = player != null
    }
    val requestShown by rememberUpdatedState(onRequestShown)
    LaunchedEffect(request) {
        if (request == null) return@LaunchedEffect
        if (request == ListRequest.NOW) {
            showNow()
        } else {
            vm.setFilter(ListFilter.ALL)
            vm.selectYear(request)
        }
        requestShown()
    }

    // A phone in landscape has no height to spare for the filters: they're behind a button.
    val low = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() } < LOW_WINDOW
    var filtersOpen by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { YearPicker(state.year, state.years, vm::selectYear) },
                actions = {
                    if (low) {
                        IconToggleButton(checked = filtersOpen || !grouped, onCheckedChange = { filtersOpen = !filtersOpen }) {
                            AppIcon(R.drawable.ic_filter, stringResource(R.string.action_filter))
                        }
                    }
                    SortMenu(state.sort, vm::setSort)
                    IconButton(onClick = { onOpenSearch(state.year, state.filter) }) {
                        AppIcon(R.drawable.ic_search, stringResource(R.string.action_search))
                    }
                    IconButton(onClick = onOpenSettings) { AppIcon(R.drawable.ic_settings, stringResource(R.string.nav_settings)) }
                },
            )
        },
        floatingActionButton = {
            // With the player in the list, its row at the bottom leads back.
            if (inList == null && liveIndex >= 0 && !(grouped && follow.following)) {
                val jump = {
                    follow.jump()
                    if (grouped) collapse.expand()
                }
                FloatingPill(R.drawable.ic_my_location, stringResource(R.string.action_jump_to_now), jump, Modifier.aboveMiniPlayer())
            }
        },
        floatingActionButtonPosition = FabPosition.Center,
    ) { padding ->
        BoxWithConstraints(Modifier.padding(top = padding.calculateTopPadding()).fillMaxSize()) {
            val playerWidth = maxWidth - PLAYER_MARGIN * 2
            Column(Modifier.fillMaxSize().then(if (pinned != null) Modifier.nestedScroll(collapse) else Modifier)) {
                if (pinned != null) {
                    CollapsingPlayer(pinned, collapse, playerWidth, onExpand = ::showNow, Modifier.padding(horizontal = PLAYER_MARGIN))
                }
                if (!low || filtersOpen || !grouped) {
                    FilterRow(
                        state.filter,
                        // Nothing can have dropped out of the first edition.
                        filters = ListFilter.entries.filter { it != ListFilter.DROPOUTS || state.previousYear != null },
                        onSelect = { f ->
                            vm.setFilter(f)
                            if (f == ListFilter.ALL) collapse.expand() else collapse.collapse()
                        },
                    )
                }
                if (items.isEmpty() && !state.loading) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        if (state.filter == ListFilter.FAVORITES) {
                            EmptyState(R.drawable.ic_favorite, stringResource(R.string.favorites_empty_title), stringResource(R.string.favorites_empty_body))
                        } else {
                            EmptyState(R.drawable.ic_search, stringResource(R.string.list_empty_title), stringResource(R.string.list_empty_body))
                        }
                    }
                }
                TimelineList(
                    state = state,
                    items = items,
                    listState = listState,
                    onOpenSong = onOpenSong,
                    onToggleFavorite = vm::toggleFavorite,
                    contentPadding = PaddingValues(bottom = padding.bottomWithOverlay(if (inList != null) 112.dp else 80.dp)),
                    byHour = grouped && byHour,
                    onScrub = {
                        follow.following = false
                        collapse.collapse()
                    },
                    player = {
                        if (inList != null) {
                            // The row at the bottom has the video while it shows.
                            val ui = PlayerUi(inList.state, inList.now, inList.video, inList.actions, inList.lyricsOpen, inList.onLyrics, videoElsewhere = inList.videoElsewhere || playerAway)
                            InlinePlayer(ui, playerWidth, Modifier.padding(horizontal = PLAYER_MARGIN, vertical = 6.dp))
                        }
                    },
                )
            }
            if (inList != null) {
                PlayerRow(
                    inList,
                    visible = playerAway,
                    onClick = ::showNow,
                    Modifier.align(Alignment.BottomCenter).padding(start = PLAYER_MARGIN, end = PLAYER_MARGIN, bottom = padding.calculateBottomPadding() + 8.dp),
                )
            }
        }
    }
}

/** The player in one row, floating over the list while the whole one in it is out of view. */
@Composable
private fun PlayerRow(ui: PlayerUi, visible: Boolean, onClick: () -> Unit, modifier: Modifier) {
    AnimatedVisibility(visible, modifier, enter = slideInVertically { it / 2 } + fadeIn(), exit = slideOutVertically { it / 2 } + fadeOut()) {
        PlayerTheme(ui.state.nowPlaying.coverUrl) {
            CompactPlayer(ui, onClick = onClick, modifier = Modifier.shadow(6.dp, RoundedCornerShape(24.dp)), videoHere = visible && !ui.videoElsewhere)
        }
    }
}

/** The space beside the player. */
private val PLAYER_MARGIN = 12.dp

/** Lower than this, a window hides the list's filters until asked for. */
private val LOW_WINDOW = 480.dp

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
    // Saved, so a list you scrolled away from stays put when you come back to it.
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
    /** What [ListItem.Player] shows. */
    player: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    // For each item, the index of the header of its section.
    val sections = remember(items) {
        var header = 0
        IntArray(items.size) { i -> if (items[i] is ListItem.Header) header = i; header }
    }
    val target = { i: Int -> if (byHour) sections[i] else i }
    Box(modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            contentPadding = contentPadding,
            modifier = Modifier.fillMaxSize(),
        ) {
            items.forEach { item ->
                when (item) {
                    is ListItem.Start -> item(key = item.key) { CountdownCard(item.countdown) }
                    ListItem.Player -> item(key = item.key) { Box(Modifier.animateItem()) { player() } }
                    is ListItem.Header -> stickyHeader(key = item.key) { SectionHeader(item.title) }
                    is ListItem.Song -> item(key = item.key) {
                        val row = item.row
                        // Songs that dropped out have the position of the year before.
                        val dropped = state.filter == ListFilter.DROPOUTS
                        val live = state.livePosition.takeIf { !dropped }
                        TrackRow(
                            row = row,
                            onClick = { onOpenSong(row.trackId) },
                            onToggleFavorite = { onToggleFavorite(row) },
                            showTime = state.hasSchedule && !dropped,
                            showDelta = !dropped,
                            played = live != null && row.position > live,
                            highlighted = row.position == live,
                            modifier = Modifier.animateItem(),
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
        )
    }
}

private fun buildItems(rows: List<TimelineRow>, grouped: Boolean, byHour: Boolean, countdown: Countdown?, droppedOut: String?): List<ListItem> {
    val out = ArrayList<ListItem>(rows.size + 200)
    if (!grouped) {
        if (droppedOut != null) out += ListItem.Header(droppedOut, "out")
        rows.mapTo(out) { ListItem.Song(it) }
        return out
    }
    if (countdown != null) out += ListItem.Start(countdown)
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

/**
 * [items] with the player: in place of the song that's [playing], between songs next to the one
 * [coming] (on the side of those already played), and outside the broadcast at the top.
 */
private fun withPlayer(items: List<ListItem>, playing: Int?, coming: Int?, descending: Boolean): List<ListItem> {
    fun indexOf(position: Int?) = if (position == null) -1 else items.indexOfFirst { it is ListItem.Song && it.row.position == position }
    val out = items.toMutableList()
    val on = indexOf(playing)
    val next = indexOf(coming)
    when {
        on >= 0 -> out[on] = ListItem.Player
        // The broadcast goes from 2000 to 1: descending, what's been played is above.
        next >= 0 -> out.add(if (descending) next else next + 1, ListItem.Player)
        else -> out.add(0, ListItem.Player)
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
private fun FilterRow(selected: ListFilter, filters: List<ListFilter>, onSelect: (ListFilter) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(filters) { f ->
            FilterChip(
                selected = f == selected,
                onClick = { onSelect(if (f == selected) ListFilter.ALL else f) },
                label = { Text(stringResource(filterLabel(f))) },
                leadingIcon = { ChipIcon(f) },
            )
        }
    }
}
