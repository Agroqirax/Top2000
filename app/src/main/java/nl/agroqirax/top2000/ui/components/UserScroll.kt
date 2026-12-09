package nl.agroqirax.top2000.ui.components

import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.lazy.LazyListState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow

/**
 * The app's own scrolls of a list (following the song on air, the lyrics), told apart from the
 * user's: see [OnUserScroll].
 */
@Stable
class SelfScroll {
    private var running = 0

    val active: Boolean get() = running > 0

    /** Scrolls the list from code: [block] doesn't count as the user scrolling. */
    suspend fun <T> run(block: suspend () -> T): T {
        running++
        try {
            return block()
        } finally {
            running--
        }
    }
}

/**
 * Calls [onUserScroll] when [state] scrolls other than through [self]: a drag or fling, but also
 * a mouse wheel, a touchpad, the keyboard or a remote, which don't show up as drag interactions.
 */
@Composable
fun OnUserScroll(state: LazyListState, self: SelfScroll, onUserScroll: () -> Unit) {
    val callback by rememberUpdatedState(onUserScroll)
    LaunchedEffect(state, self) {
        snapshotFlow { state.isScrollInProgress }.collect { scrolling -> if (scrolling && !self.active) callback() }
    }
}

/** How long a scroll is left alone before [ReturnWhenLeftAlone] goes back. */
const val RETURN_AFTER_MS = 10_000L

/**
 * While [away] (the user scrolled [state] elsewhere), waits until it has been left alone for
 * [RETURN_AFTER_MS], a new scroll starting the wait over, then calls [onReturn]. For living-room
 * mode, which is read from across the room: no one walks up to tap a button to bring it back.
 */
@Composable
fun ReturnWhenLeftAlone(state: ScrollableState, away: Boolean, onReturn: () -> Unit) {
    val callback by rememberUpdatedState(onReturn)
    LaunchedEffect(state, away) {
        if (!away) return@LaunchedEffect
        snapshotFlow { state.isScrollInProgress }.collectLatest { scrolling ->
            if (!scrolling) {
                delay(RETURN_AFTER_MS)
                callback()
            }
        }
    }
}

/**
 * Keeps [state] at item [anchor] while the user leaves it alone, also when its items change
 * ([items], say their keys). Scrolled elsewhere by the user, it goes back [RETURN_AFTER_MS] after.
 */
@Composable
fun HoldAt(state: LazyListState, anchor: Int, items: Any?) {
    val self = remember { SelfScroll() }
    var away by remember { mutableStateOf(false) }
    OnUserScroll(state, self) { away = true }
    ReturnWhenLeftAlone(state, away) { away = false }
    LaunchedEffect(state, anchor, items, away) {
        if (!away) self.run { state.animateScrollToItem(anchor) }
    }
}
