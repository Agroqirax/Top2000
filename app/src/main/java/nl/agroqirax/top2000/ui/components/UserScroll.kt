package nl.agroqirax.top2000.ui.components

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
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
