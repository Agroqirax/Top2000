package nl.agroqirax.top2000.ui.player

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import nl.agroqirax.top2000.AppContainer
import nl.agroqirax.top2000.R
import nl.agroqirax.top2000.container
import nl.agroqirax.top2000.core.live.Play
import nl.agroqirax.top2000.ui.components.EmptyState
import nl.agroqirax.top2000.ui.components.FloatingPill
import nl.agroqirax.top2000.ui.components.PlayedSongRow
import nl.agroqirax.top2000.ui.list.rememberLiveFollow

/** A song NPO played, with our track id when it's one we know (then it opens), and whether it's on now. */
data class RadioPlay(val play: Play, val trackId: String?, val onAir: Boolean)

/** The songs NPO played that the listener has heard start, oldest first (as the Top 2000 list runs). */
@OptIn(ExperimentalCoroutinesApi::class)
class RadioListViewModel(private val container: AppContainer) : ViewModel() {
    private val repo = container.nowPlaying

    /** NPO track id → ours, null for songs we don't know. */
    private val trackIds = HashMap<String, String?>()

    // The song on air changes when the listener hears the next one start: no clock of its own needed.
    val plays: StateFlow<List<RadioPlay>> = combine(repo.history, repo.state) { history, np -> history to np }
        .mapLatest { (history, np) ->
            val heard = container.clock.heard()
            val onAir = np.onAir?.play?.key
            // The listener is 30 s behind NPO: a song listed but not heard yet stays out.
            history.filter { it.start <= heard }.asReversed().map { play ->
                val trackId = play.npoId?.let { id -> trackIds.getOrPut(id) { container.db.tracks().trackIdForNpoId(id) } }
                RadioPlay(play, trackId, play.key == onAir)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
}

/**
 * The player's List tab outside the Top 2000: the songs NPO Radio 2 played, in the Top 2000 list's
 * format (oldest first, the song on now highlighted and followed). NPO lists only the last few,
 * so it grows while the app is open (see [NowPlayingRepository.history]).
 */
@Composable
fun RadioListContent(onOpenSong: (String) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val vm: RadioListViewModel = viewModel { RadioListViewModel(context.container) }
    val plays by vm.plays.collectAsStateWithLifecycle()
    if (plays.isEmpty()) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            EmptyState(R.drawable.ic_radio, stringResource(R.string.radio_empty_title), stringResource(R.string.radio_empty_body))
        }
        return
    }
    val liveIndex = plays.indexOfFirst { it.onAir }
    val listState = rememberLazyListState()
    val follow = rememberLiveFollow(listState, liveIndex, enabled = true)
    Box(modifier.fillMaxSize()) {
        LazyColumn(state = listState, contentPadding = PaddingValues(bottom = 80.dp), modifier = Modifier.fillMaxSize()) {
            itemsIndexed(plays, key = { _, it -> it.play.key }) { i, item ->
                val play = item.play
                PlayedSongRow(
                    artist = play.artist,
                    title = play.title,
                    coverUrl = play.coverUrl,
                    startTime = play.start,
                    onClick = item.trackId?.let { id -> { onOpenSong(id) } },
                    played = liveIndex >= 0 && i < liveIndex,
                    highlighted = item.onAir,
                    modifier = Modifier.animateItem(),
                )
            }
        }
        if (liveIndex >= 0 && !follow.following) {
            FloatingPill(
                R.drawable.ic_my_location,
                stringResource(R.string.action_jump_to_now),
                follow::jump,
                Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
            )
        }
    }
}
