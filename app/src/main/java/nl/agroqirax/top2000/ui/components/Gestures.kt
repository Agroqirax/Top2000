package nl.agroqirax.top2000.ui.components

import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import kotlin.math.abs
import kotlin.math.sign
import androidx.compose.ui.unit.dp

/** How far a swipe has to go, or how fast it has to be flung, to count. */
private val SWIPE_DISTANCE = 56.dp
internal val SWIPE_VELOCITY = 600.dp // per second

/**
 * A swipe along [orientation]: [onSwipe] gets +1 (down or right) or -1 (up or left) once a drag
 * is released far or fast enough. Scrolling content inside wins: it takes the drag first.
 * While dragged towards one of [directions], it moves along with the finger (slower, so it's
 * clearly not being moved somewhere), with a tick once letting go would count; it springs back
 * when let go.
 */
@Composable
fun Modifier.onSwipe(
    orientation: Orientation,
    enabled: Boolean = true,
    /** The directions that do something: -1, +1 or both. */
    directions: Set<Int> = setOf(-1, 1),
    onSwipe: (direction: Int) -> Unit,
): Modifier {
    val density = LocalDensity.current
    val distance = with(density) { SWIPE_DISTANCE.toPx() }
    val fling = with(density) { SWIPE_VELOCITY.toPx() }
    val callback by rememberUpdatedState(onSwipe)
    val haptics = LocalHapticFeedback.current
    var moved by remember { mutableFloatStateOf(0f) }
    val drag = rememberDraggableState { delta ->
        val before = moved
        moved += delta
        if (abs(before) <= distance && abs(moved) > distance && moved.sign.toInt() in directions) {
            haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
        }
    }
    return draggable(
        drag,
        orientation,
        enabled = enabled,
        onDragStarted = { moved = 0f },
        onDragStopped = { velocity ->
            val total = moved
            val direction = when {
                total > distance || (velocity > fling && total > 0) -> 1
                total < -distance || (velocity < -fling && total < 0) -> -1
                else -> 0
            }
            if (direction in directions) callback(direction)
            animate(moved, 0f) { value, _ -> moved = value }
        },
    ).graphicsLayer {
        // Half the finger's way, at most a swipe's distance: feedback, not a move.
        val shown = if (moved.sign.toInt() in directions) (moved / 2).coerceIn(-distance, distance) else 0f
        if (orientation == Orientation.Vertical) translationY = shown else translationX = shown
    }
}

/**
 * Lets a full-screen sheet be pulled down with the finger and [onDismiss]ed when let go far or
 * fast enough; otherwise it springs back. Pulling up does nothing.
 */
@Composable
fun Modifier.pullDownToDismiss(onDismiss: () -> Unit): Modifier {
    val density = LocalDensity.current
    val distance = with(density) { DISMISS_DISTANCE.toPx() }
    val fling = with(density) { SWIPE_VELOCITY.toPx() }
    val dismiss by rememberUpdatedState(onDismiss)
    var offset by remember { mutableFloatStateOf(0f) }
    val drag = rememberDraggableState { offset = (offset + it).coerceAtLeast(0f) }
    // The drag is measured outside the moving layer, so the sheet tracks the finger 1:1.
    return draggable(
        drag,
        Orientation.Vertical,
        onDragStopped = { velocity ->
            if (offset > 0f && (offset > distance || velocity > fling)) {
                dismiss()
            } else {
                animate(offset, 0f) { value, _ -> offset = value }
            }
        },
    ).graphicsLayer { translationY = offset }
}

private val DISMISS_DISTANCE = 160.dp
