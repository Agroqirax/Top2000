package nl.agroqirax.top2000.ui.list

import androidx.compose.animation.core.animate
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import nl.agroqirax.top2000.ui.player.CompactPlayer
import nl.agroqirax.top2000.ui.player.PlayerCard
import nl.agroqirax.top2000.ui.player.PlayerTheme
import nl.agroqirax.top2000.ui.player.PlayerUi
import nl.agroqirax.top2000.ui.player.compactPlayerHeight
import nl.agroqirax.top2000.ui.player.playerCardHeight

/**
 * How far the player pinned over a list is shrunk to one row. Scrolling [list] either way shrinks
 * it along with the finger; pulling the list down at its start grows it again, as does [expand].
 * Let go halfway, it goes on to the nearest of the two.
 */
@Stable
internal class PlayerCollapse(
    private val list: LazyListState,
    private val scope: CoroutineScope,
    state: MutableFloatState,
) : NestedScrollConnection {
    /** 1: the whole card, 0: one row. */
    var fraction by state
        private set

    /** The difference in height between the two, in px. */
    var range = 0f

    private var animation: Job? = null

    fun expand() = animateTo(1f)

    fun collapse() = animateTo(0f)

    /** Halfway once the scrolling is over: the nearest end. */
    fun settle() {
        if (animation?.isActive != true && fraction > 0f && fraction < 1f) animateTo(if (fraction < 0.5f) 0f else 1f)
    }

    private fun animateTo(target: Float) {
        animation?.cancel()
        if (fraction == target) return
        animation = scope.launch { animate(fraction, target) { value, _ -> fraction = value.coerceIn(0f, 1f) } }
    }

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        val dy = available.y
        if (dy == 0f || fraction <= 0f || range <= 0f) return Offset.Zero
        val room = minOf(abs(dy), fraction * range)
        if (dy < 0) {
            // Down the list: the rows move up because the player above them shrinks.
            shrink(room)
            return Offset(0f, -room)
        }
        // Up the list: the player shrinks too, which takes the rows up with it. The list makes up
        // for that, so they still move down with the finger.
        if (!list.canScrollBackward) return Offset.Zero
        shrink(abs(list.dispatchRawDelta(-room)))
        return Offset.Zero
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (available.y <= 0f || fraction >= 1f || range <= 0f) return Offset.Zero
        val room = minOf(available.y, (1f - fraction) * range)
        shrink(-room)
        return Offset(0f, room)
    }

    private fun shrink(px: Float) {
        animation?.cancel()
        fraction = (fraction - px / range).coerceIn(0f, 1f)
    }
}

@Composable
internal fun rememberPlayerCollapse(list: LazyListState): PlayerCollapse {
    val scope = rememberCoroutineScope()
    // Saved: coming back from a song, it's as it was left.
    val fraction = rememberSaveable { mutableFloatStateOf(1f) }
    val collapse = remember(list, fraction) { PlayerCollapse(list, scope, fraction) }
    LaunchedEffect(collapse) {
        snapshotFlow { list.isScrollInProgress }.collect { scrolling -> if (!scrolling) collapse.settle() }
    }
    return collapse
}

/** The player pinned over the list, [width] wide, as tall as [collapse] says. [onExpand]: its one row was tapped. */
@Composable
internal fun CollapsingPlayer(ui: PlayerUi, collapse: PlayerCollapse, width: Dp, onExpand: () -> Unit, modifier: Modifier = Modifier) {
    val expandedHeight = playerCardHeight(width)
    val compactHeight = compactPlayerHeight()
    val compact by remember(collapse) { derivedStateOf { collapse.fraction < 0.5f } }
    PlayerTheme(ui.state.nowPlaying.coverUrl) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface,
            shape = RoundedCornerShape(28.dp),
            // The height is read while laying out, so scrolling doesn't recompose the player.
            modifier = modifier.fillMaxWidth().layout { measurable, constraints ->
                val low = compactHeight.toPx()
                collapse.range = expandedHeight.toPx() - low
                val height = (low + collapse.range * collapse.fraction).roundToInt()
                val placeable = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
                layout(placeable.width, height) { placeable.place(0, 0) }
            },
        ) {
            // One fades out before the other fades in: the video can only be in one of them.
            Box {
                if (compact) {
                    CompactPlayer(
                        ui,
                        onClick = onExpand,
                        color = Color.Transparent,
                        modifier = Modifier.graphicsLayer { alpha = (1f - 2 * collapse.fraction).coerceIn(0f, 1f) },
                    )
                } else {
                    PlayerCard(
                        ui,
                        Modifier
                            .fillMaxWidth()
                            .wrapContentHeight(Alignment.Bottom, unbounded = true)
                            .height(expandedHeight)
                            .graphicsLayer { alpha = (2 * collapse.fraction - 1f).coerceIn(0f, 1f) },
                    )
                }
            }
        }
    }
}
