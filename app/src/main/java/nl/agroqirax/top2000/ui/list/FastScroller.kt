package nl.agroqirax.top2000.ui.list

import androidx.compose.foundation.layout.width
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Shorter lists scroll quickly enough without a handle. */
private const val MIN_ITEMS = 60
private const val HIDE_AFTER_MS = 1_500L

private val THUMB_HEIGHT = 56.dp

/**
 * A handle on the right edge for dragging through a long list, as in a photo gallery. It shows
 * while the list scrolls and fades out after. While it's dragged, a bubble shows [label] of the
 * item under it and the list jumps to [target] of that item (e.g. the header of its hour), with a
 * tick each time the target changes. [onScrub] runs when a drag starts.
 *
 * Only the handle takes touches: the rest of this full-size overlay leaves them to the list.
 */
@Composable
internal fun FastScroller(
    listState: LazyListState,
    itemCount: Int,
    label: (Int) -> String,
    target: (Int) -> Int,
    onScrub: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (itemCount < MIN_ITEMS) return
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val currentLabel by rememberUpdatedState(label)
    val currentTarget by rememberUpdatedState(target)
    val currentOnScrub by rememberUpdatedState(onScrub)
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var scrubTarget by remember { mutableIntStateOf(-1) }
    var visible by remember { mutableStateOf(false) }

    val scrolling = listState.isScrollInProgress
    LaunchedEffect(scrolling, dragging) {
        if (scrolling || dragging) {
            visible = true
        } else {
            delay(HIDE_AFTER_MS)
            visible = false
        }
    }
    // Where the list is, 0..1: the first visible item over the items that can come first.
    val listFraction by remember(listState, itemCount) {
        derivedStateOf {
            val shown = listState.layoutInfo.visibleItemsInfo.size
            val scrollable = (itemCount - shown).coerceAtLeast(1)
            (listState.firstVisibleItemIndex.toFloat() / scrollable).coerceIn(0f, 1f)
        }
    }

    BoxWithConstraints(modifier.fillMaxSize()) {
        val thumbPx = with(LocalDensity.current) { THUMB_HEIGHT.toPx() }
        val trackPx = (constraints.maxHeight - thumbPx).coerceAtLeast(1f)
        val fraction = if (dragging) dragFraction else listFraction
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn() + slideInHorizontally { it / 4 },
            exit = fadeOut() + slideOutHorizontally { it / 4 },
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset { IntOffset(0, (fraction * trackPx).roundToInt()) },
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (dragging && scrubTarget >= 0) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        shape = RoundedCornerShape(16.dp),
                        shadowElevation = 3.dp,
                    ) {
                        Text(
                            currentLabel(scrubTarget),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        )
                    }
                }
                // The touch target is wider than the pill drawn in it.
                Box(
                    Modifier
                        .size(width = 36.dp, height = THUMB_HEIGHT)
                        .pointerInput(itemCount, trackPx) {
                            detectVerticalDragGestures(
                                onDragStart = {
                                    dragFraction = listFraction
                                    scrubTarget = -1
                                    dragging = true
                                    currentOnScrub()
                                },
                                onDragEnd = { dragging = false },
                                onDragCancel = { dragging = false },
                            ) { change, dy ->
                                change.consume()
                                dragFraction = (dragFraction + dy / trackPx).coerceIn(0f, 1f)
                                val index = (dragFraction * (itemCount - 1)).roundToInt()
                                val next = currentTarget(index)
                                if (next != scrubTarget) {
                                    scrubTarget = next
                                    haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                                    scope.launch { listState.scrollToItem(next) }
                                }
                            }
                        },
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    Surface(
                        color = if (dragging) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
                        shape = RoundedCornerShape(4.dp),
                        modifier = Modifier.padding(end = 4.dp).size(width = 8.dp, height = THUMB_HEIGHT - 8.dp),
                    ) {}
                }
            }
        }
    }
}
