package nl.agroqirax.top2000.ui.components

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import kotlin.math.abs
import nl.agroqirax.top2000.data.prefs.ListSort

/**
 * Keeps the song in the middle of the screen where it is when [sort] changes. Left to itself the
 * list looks for its first row only nearby, and otherwise stays at the same index: with the order
 * turned around, that's the other end. A list at the very top stays at the top.
 *
 * Call it next to the list, so it runs between the new [items] and their layout. [songKey] is an
 * item's key in the list, null for anything but a song. Not [enabled], it leaves the scrolling to
 * something else.
 */
@Composable
fun <T> KeepPlaceOnSort(state: LazyListState, items: List<T>, sort: ListSort, enabled: Boolean = true, songKey: (T) -> Any?) {
    val shown = remember { arrayOf(sort) }
    SideEffect {
        if (shown[0] == sort) return@SideEffect
        shown[0] = sort
        if (!enabled) return@SideEffect
        if (state.firstVisibleItemIndex == 0 && state.firstVisibleItemScrollOffset == 0) {
            state.requestScrollToItem(0)
            return@SideEffect
        }
        // Still the layout of the old order.
        val layout = state.layoutInfo
        val middle = (layout.viewportStartOffset + layout.viewportEndOffset) / 2
        val indices = HashMap<Any, Int>(items.size * 2)
        items.forEachIndexed { i, item -> songKey(item)?.let { indices[it] = i } }
        val song = layout.visibleItemsInfo.filter { it.key in indices }.minByOrNull { abs(it.offset + it.size / 2 - middle) } ?: return@SideEffect
        state.requestScrollToItem(indices.getValue(song.key), -song.offset)
    }
}
