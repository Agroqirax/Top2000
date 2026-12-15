package nl.agroqirax.top2000.ui.player

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.LoadingIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import nl.agroqirax.top2000.AppContainer
import nl.agroqirax.top2000.R
import nl.agroqirax.top2000.container
import nl.agroqirax.top2000.core.live.Play
import nl.agroqirax.top2000.data.live.PlayedHistory
import nl.agroqirax.top2000.data.prefs.ListSort
import nl.agroqirax.top2000.ui.components.EmptyState
import nl.agroqirax.top2000.ui.components.FloatingPill
import nl.agroqirax.top2000.ui.components.PlayedSongRow
import nl.agroqirax.top2000.ui.components.SortMenu
import nl.agroqirax.top2000.ui.components.TimeFormat
import nl.agroqirax.top2000.ui.list.SectionHeader
import nl.agroqirax.top2000.ui.list.rememberLiveFollow

/** A song NPO played, with our track id when it's one we know (then it opens), and whether it's on now. */
data class RadioPlay(val play: Play, val trackId: String?, val onAir: Boolean)

/**
 * The songs NPO played that the listener has heard start, newest first: NPO's played list
 * ([PlayedHistory]) and the miniplayer's latest, which knows them to the second.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RadioListViewModel(private val container: AppContainer) : ViewModel() {
    private val repo = container.nowPlaying
    private val played = container.playedHistory

    /** NPO track id → ours, null for songs we don't know. */
    private val trackIds = HashMap<String, String?>()

    // The song on air changes when the listener hears the next one start: no clock of its own needed.
    val plays: StateFlow<List<RadioPlay>> = combine(played.plays, repo.history, repo.state) { list, history, np -> Triple(list, history, np) }
        .mapLatest { (list, history, np) ->
            val heard = container.clock.heard()
            val onAir = np.onAir?.play?.key
            // The listener is 30 s behind NPO: a song listed but not heard yet stays out.
            Play.merge(list, history, Int.MAX_VALUE).filter { it.start <= heard }.map { play ->
                val trackId = play.npoId?.let { id -> trackIds.getOrPut(id) { container.db.tracks().trackIdForNpoId(id) } }
                RadioPlay(play, trackId, play.key == onAir)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val older: StateFlow<PlayedHistory.Older> = played.older

    /** Shared with the Top 2000 list: descending (as broadcast) is oldest first here, by time is per hour. */
    val sort: StateFlow<ListSort> = container.settings.listSort.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ListSort())

    private val _refreshed = MutableStateFlow(false)

    /** The first [refresh] is done (or failed): until then an empty list is still loading. */
    val refreshed: StateFlow<Boolean> = _refreshed.asStateFlow()

    fun refresh() {
        viewModelScope.launch {
            played.refresh()
            _refreshed.value = true
        }
    }

    fun loadOlder() {
        viewModelScope.launch { played.loadOlder() }
    }

    fun retry() {
        played.retry()
        loadOlder()
    }

    fun setSort(value: ListSort) {
        viewModelScope.launch { container.settings.setListSort(value) }
    }
}

private sealed interface RadioItem {
    val key: String

    data class Header(val title: String, override val key: String) : RadioItem
    data class Song(val item: RadioPlay) : RadioItem {
        override val key get() = item.play.key
    }
}

/** [plays] (newest first) in the chosen order, with a header for each hour when [byHour]. */
private fun radioItems(plays: List<RadioPlay>, oldestFirst: Boolean, byHour: Boolean): List<RadioItem> {
    val ordered = if (oldestFirst) plays.asReversed() else plays
    if (!byHour) return ordered.map(RadioItem::Song)
    val out = ArrayList<RadioItem>(ordered.size + ordered.size / 10 + 1)
    var lastHour: Long? = null
    for (p in ordered) {
        val start = p.play.start
        val hour = TimeFormat.hourKey(start)
        if (hour != lastHour) {
            out += RadioItem.Header("${TimeFormat.day(start)} · ${TimeFormat.time(start - start % 3600)}", "h$hour")
            lastHour = hour
        }
        out += RadioItem.Song(p)
    }
    return out
}

/**
 * The player's List tab outside the Top 2000: the songs NPO Radio 2 played, in the order and
 * groups the Top 2000 list has (shared with it), the song on now highlighted and followed.
 * Scrolled to the earliest song, it loads the hour before.
 */
@Composable
fun RadioListContent(onOpenSong: (String) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val vm: RadioListViewModel = viewModel { RadioListViewModel(context.container) }
    val plays by vm.plays.collectAsStateWithLifecycle()
    val older by vm.older.collectAsStateWithLifecycle()
    val sort by vm.sort.collectAsStateWithLifecycle()
    val refreshed by vm.refreshed.collectAsStateWithLifecycle()
    // Each time the tab shows (the repository keeps it to one request every few minutes).
    LaunchedEffect(vm) { vm.refresh() }
    if (plays.isEmpty()) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            when {
                !refreshed || older == PlayedHistory.Older.LOADING -> LoadingIndicator()
                older == PlayedHistory.Older.FAILED -> OlderFailed(vm::retry)
                else -> EmptyState(R.drawable.ic_radio, stringResource(R.string.radio_empty_title), stringResource(R.string.radio_empty_body))
            }
        }
        return
    }
    // As broadcast, like the Top 2000 list's descending order: the earliest song on top.
    val oldestFirst = sort.descending
    val items = remember(plays, oldestFirst, sort.byTime) { radioItems(plays, oldestFirst, sort.byTime) }
    val liveIndex = items.indexOfFirst { it is RadioItem.Song && it.item.onAir }
    val listState = rememberLazyListState()
    val follow = rememberLiveFollow(listState, liveIndex, enabled = true, resetKey = sort)
    LoadOlderAtEnd(listState, olderAtTop = oldestFirst, vm::loadOlder)
    Box(modifier.fillMaxSize()) {
        LazyColumn(state = listState, contentPadding = PaddingValues(bottom = 80.dp), modifier = Modifier.fillMaxSize()) {
            items.forEach { entry ->
                when (entry) {
                    is RadioItem.Header -> stickyHeader(key = entry.key) { SectionHeader(entry.title) }
                    is RadioItem.Song -> item(key = entry.key) {
                        val item = entry.item
                        val play = item.play
                        PlayedSongRow(
                            artist = play.artist,
                            title = play.title,
                            coverUrl = play.coverUrl,
                            startTime = play.start,
                            onClick = item.trackId?.let { id -> { onOpenSong(id) } },
                            played = liveIndex >= 0 && !item.onAir,
                            highlighted = item.onAir,
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
            }
            // Earlier songs at the bottom: added below, where nothing moves.
            if (!oldestFirst) {
                item(key = "older") {
                    Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) { OlderStatus(older, vm::retry) }
                }
            }
        }
        // Earlier songs on top: not a row there, as the list keeps its place by the first row it
        // shows, and a row that goes away when they're in would make it jump to them.
        if (oldestFirst) {
            Box(Modifier.align(Alignment.TopCenter).padding(top = 48.dp)) { OlderStatus(older, vm::retry) }
        }
        if (liveIndex >= 0 && !follow.following) {
            FloatingPill(
                R.drawable.ic_my_location,
                stringResource(R.string.action_jump_to_now),
                follow::jump,
                Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
            )
        }
        SortMenu(
            sort,
            vm::setSort,
            Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 12.dp),
            filled = true,
            orderLabels = R.string.sort_newest_first to R.string.sort_oldest_first,
            groupLabels = R.string.sort_group_none to R.string.sort_group_time,
        )
    }
}

/**
 * Asks for earlier songs while the list is scrolled to within a few rows of them, again each time
 * more come in (so it fills the screen) but not otherwise: it waits for the listener to scroll.
 */
@Composable
private fun LoadOlderAtEnd(listState: LazyListState, olderAtTop: Boolean, load: () -> Unit) {
    val onLoad by rememberUpdatedState(load)
    LaunchedEffect(listState, olderAtTop) {
        snapshotFlow {
            val info = listState.layoutInfo
            val total = info.totalItemsCount
            val near = total > 0 && if (olderAtTop) {
                listState.firstVisibleItemIndex <= NEAR_END_ROWS
            } else {
                (info.visibleItemsInfo.lastOrNull()?.index ?: 0) >= total - 1 - NEAR_END_ROWS
            }
            near to total
        }
            .distinctUntilChanged()
            .filter { (near, _) -> near }
            .collect { onLoad() }
    }
}

private const val NEAR_END_ROWS = 3

@Composable
private fun OlderStatus(older: PlayedHistory.Older, onRetry: () -> Unit) {
    when (older) {
        PlayedHistory.Older.LOADING -> LoadingIndicator(Modifier.size(40.dp))
        PlayedHistory.Older.FAILED -> OlderFailed(onRetry)
        else -> Unit
    }
}

@Composable
private fun OlderFailed(onRetry: () -> Unit) {
    FloatingPill(R.drawable.ic_refresh, stringResource(R.string.radio_older_failed) + " · " + stringResource(R.string.action_retry), onRetry)
}
