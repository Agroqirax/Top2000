package nl.agroqirax.top2000.ui.list

import androidx.compose.foundation.focusable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.composed
import kotlin.math.abs
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import nl.agroqirax.top2000.ui.components.isTv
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

/** Songs per jump for the remote in a list without hours. */
private const val TV_STEP = 25
private val THUMB_HEIGHT = 56.dp

/**
 * A handle on the right edge for dragging through a long list, as in a photo gallery. It shows
 * while the list scrolls and fades out after. While it's dragged, a bubble shows [label] of the
 * item under it and the list jumps to [target] of that item (e.g. the header of its hour), with a
 * tick each time the target changes. [onScrub] runs when a drag starts.
 *
 * Only the handle takes touches: the rest of this full-size overlay leaves them to the list.
 *
 * On a TV it always shows, and the remote can stop on the right edge (Right from a row): Up and
 * Down then jump to the previous or next [target] (an hour in the broadcast), or [TV_STEP] songs
 * where every item is its own target, with the bubble showing where; Left goes back into the list.
 * Holding Up or Down in the list itself does the same: see [remoteFastScroll].
 */
@Composable
internal fun FastScroller(
    listState: LazyListState,
    itemCount: Int,
    label: (Int) -> String,
    target: (Int) -> Int,
    onScrub: () -> Unit,
    modifier: Modifier = Modifier,
    /** The remote is held down in the list (see [remoteFastScroll]): show where it is. */
    remote: RemoteFastScroll? = null,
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
    val tv = isTv()
    var focused by remember { mutableStateOf(false) }
    val sectioned = remember(itemCount) { isSectioned(itemCount, target) }

    /** The remote's Up (-1) or Down (+1) on the edge: the previous or next target. */
    fun jump(direction: Int): Boolean {
        val next = jumpTarget(listState.firstVisibleItemIndex, direction, itemCount, currentTarget, sectioned) ?: return false
        currentOnScrub()
        scrubTarget = next
        scope.launch { listState.scrollToItem(next) }
        return true
    }

    val scrolling = listState.isScrollInProgress
    LaunchedEffect(scrolling, dragging, tv) {
        if (tv || scrolling || dragging) {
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
        if (tv) {
            // The whole edge, so it's there for Right from any row (the handle moves).
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .width(36.dp)
                    .fillMaxHeight()
                    .onFocusChanged {
                        focused = it.isFocused
                        if (focused) scrubTarget = currentTarget(listState.firstVisibleItemIndex)
                    }
                    .onKeyEvent { e ->
                        if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                        when (e.key) {
                            Key.DirectionUp -> jump(-1)
                            Key.DirectionDown -> jump(1)
                            else -> false
                        }
                    }
                    .focusable(),
            )
        }
        val held = remote?.active == true
        val active = dragging || focused || held
        val shownTarget = if (held) currentTarget(listState.firstVisibleItemIndex) else scrubTarget
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn() + slideInHorizontally { it / 4 },
            exit = fadeOut() + slideOutHorizontally { it / 4 },
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset { IntOffset(0, (fraction * trackPx).roundToInt()) },
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (active && shownTarget >= 0) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        shape = RoundedCornerShape(16.dp),
                        shadowElevation = 3.dp,
                    ) {
                        Text(
                            currentLabel(shownTarget),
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
                        color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
                        shape = RoundedCornerShape(4.dp),
                        modifier = Modifier.padding(end = 4.dp).size(width = if (focused) 12.dp else 8.dp, height = THUMB_HEIGHT - 8.dp),
                    ) {}
                }
            }
        }
    }
}

/** Whether items share targets (hours); if not, the remote jumps [TV_STEP] songs at a time. */
private fun isSectioned(itemCount: Int, target: (Int) -> Int): Boolean = (0 until minOf(itemCount, 50)).any { target(it) != it }

/** Where the remote jumps from [first] Up (-1) or Down (+1): the previous or next target; null if nowhere. */
private fun jumpTarget(first: Int, direction: Int, itemCount: Int, target: (Int) -> Int, sectioned: Boolean): Int? {
    val next = if (!sectioned) {
        (first + direction * TV_STEP).coerceIn(0, itemCount - 1)
    } else if (direction > 0) {
        val current = target(first)
        (first + 1 until itemCount).firstOrNull { target(it) == it && it != current } ?: return null
    } else {
        val current = target(first)
        if (first > current) current else target((current - 1).coerceAtLeast(0))
    }
    return next.takeIf { it != first }
}

/** Holding Up or Down at first moves row by row as usual; after this long it jumps. */
private const val HOLD_MS = 900L

/** Time between jumps by how long the key has been held: quicker the longer. */
private fun jumpInterval(heldMs: Long): Long = when {
    heldMs < 2_500 -> 400
    heldMs < 4_500 -> 220
    else -> 110
}

/** The remote held down in a list, shared by [remoteFastScroll] and the [FastScroller] that shows it. */
@Stable
internal class RemoteFastScroll {
    /** Jumping while Up or Down is held. */
    var active by mutableStateOf(false)
        internal set
}

/**
 * On a TV, for the list of a [FastScroller]: holding Up or Down stops going row by row after a
 * moment and jumps from [target] to target instead (an hour of the broadcast; [TV_STEP] songs
 * where every item is its own), quicker the longer it's held, while the scroller shows where.
 * Letting go puts the remote on a row there: [focusRow] is asked for the rows on screen, nearest
 * the top third first, until one takes it. Page or channel Up and Down jump once.
 * [onJump] runs at each jump. Elsewhere it does nothing.
 */
internal fun Modifier.remoteFastScroll(
    listState: LazyListState,
    itemCount: Int,
    target: (Int) -> Int,
    fast: RemoteFastScroll,
    onJump: () -> Unit,
    focusRow: (Int) -> Boolean,
): Modifier = composed {
    if (!isTv() || itemCount < MIN_ITEMS) return@composed this
    val scope = rememberCoroutineScope()
    val currentTarget by rememberUpdatedState(target)
    val currentOnJump by rememberUpdatedState(onJump)
    val currentFocusRow by rememberUpdatedState(focusRow)
    val sectioned = remember(itemCount) { isSectioned(itemCount, target) }
    val lastJump = remember { LongArray(1) }

    fun jump(direction: Int): Boolean {
        val next = jumpTarget(listState.firstVisibleItemIndex, direction, itemCount, currentTarget, sectioned) ?: return false
        currentOnJump()
        scope.launch { listState.scrollToItem(next) }
        return true
    }

    /** Once the list has settled where it jumped to: the row on screen nearest the top third. */
    fun land() = scope.launch {
        withFrameNanos { }
        val info = listState.layoutInfo
        val mark = info.viewportStartOffset + (info.viewportEndOffset - info.viewportStartOffset) / 3
        info.visibleItemsInfo
            .sortedBy { abs(it.offset - mark) }
            .firstOrNull { currentFocusRow(it.index) }
    }

    onKeyEvent { e ->
        val direction = when (e.key) {
            Key.DirectionDown -> 1
            Key.DirectionUp -> -1
            Key.PageDown, Key.ChannelDown -> 2
            Key.PageUp, Key.ChannelUp -> -2
            else -> return@onKeyEvent false
        }
        if (abs(direction) == 2) {
            if (e.type == KeyEventType.KeyDown && jump(direction / 2)) land()
            return@onKeyEvent true
        }
        val native = e.nativeKeyEvent
        when (e.type) {
            KeyEventType.KeyDown -> {
                if (native.repeatCount == 0) fast.active = false
                val held = native.eventTime - native.downTime
                if (held < HOLD_MS) return@onKeyEvent false
                if (!fast.active || native.eventTime - lastJump[0] >= jumpInterval(held)) {
                    fast.active = true
                    lastJump[0] = native.eventTime
                    jump(direction)
                }
                true
            }
            KeyEventType.KeyUp -> {
                if (!fast.active) return@onKeyEvent false
                fast.active = false
                land()
                true
            }
            else -> false
        }
    }
}
