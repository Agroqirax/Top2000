package nl.agroqirax.top2000.ui.components

import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material.ripple.RippleAlpha
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.RippleConfiguration
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalFocusManager
import kotlinx.coroutines.launch
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/*
 * Remote control (D-pad) support, for Android TV and keyboards.
 *
 * Compose makes clickables focusable only outside touch mode, so on phones and tablets none of
 * this shows: the ring appears once someone uses arrow keys (a TV remote, a keyboard). What only
 * a TV needs ([dpadScroll], [tvScrollThrough], the stronger focus in [RemoteFocusTheme]) is off
 * elsewhere.
 */

/** Running on a TV (Android TV / Google TV), where the remote is the only input. */
@Composable
fun isTv(): Boolean {
    LocalConfiguration.current // re-read when the configuration changes
    val context = LocalContext.current
    return context.isTv()
}

/** [isTv], outside composition. */
fun Context.isTv(): Boolean =
    resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK == Configuration.UI_MODE_TYPE_TELEVISION ||
        packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)

/**
 * Shows which control the remote is on: it grows a little and gets a ring. Put it before the
 * control's own clickable (e.g. in a button's modifier).
 */
fun Modifier.remoteFocusRing(shape: Shape, ring: Color? = null, grow: Float = 1.1f): Modifier = composed {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) grow else 1f, label = "focusScale")
    val color = ring ?: MaterialTheme.colorScheme.onSurface
    this
        .onFocusChanged { focused = it.isFocused || it.hasFocus }
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .border(3.dp, if (focused) color else Color.Transparent, shape)
}

/**
 * Keeps the remote out of what's underneath an overlay: while [covered], focus can't move into
 * this part of the screen. Put it on a container (it makes a focus group).
 */
fun Modifier.blockFocusWhen(covered: Boolean): Modifier = focusProperties {
    if (covered) onEnter = { cancelFocusChange() }
}.focusGroup()

/**
 * On a TV, where the remote's focus is all there is to go by: every Material control and ripple
 * shows focus as a clear tint instead of Material's faint one.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemoteFocusTheme(content: @Composable () -> Unit) {
    if (!isTv()) return content()
    val ripple = RippleConfiguration(rippleAlpha = RippleAlpha(draggedAlpha = 0.16f, focusedAlpha = 0.3f, hoveredAlpha = 0.08f, pressedAlpha = 0.2f))
    CompositionLocalProvider(LocalRippleConfiguration provides ripple) {
        // An OK that nothing used (the repeats while it's held, say) would move focus into what's
        // focused: from a song's row onto its heart, which the OK let go of then pressed.
        Box(
            Modifier.onKeyEvent { it.key == Key.DirectionCenter || it.key == Key.Enter || it.key == Key.NumPadEnter },
            propagateMinConstraints = true,
        ) { content() }
    }
}

/**
 * On a TV, makes something that does nothing when pressed (a chart, a card of figures, a row of a
 * table) a stop for the remote: Up and Down step through the page from one to the next and it
 * scrolls along, so everything can be reached. Focused, it's tinted in its [shape] (no ring: it's
 * something to read, not a button). Without them a page whose lower part has nothing to press
 * couldn't be read to the end. Put [tvScrollThrough] before it when it can be taller than the
 * screen. Elsewhere it does nothing.
 */
fun Modifier.tvFocusStop(
    shape: Shape,
    /** How far the tint reaches up beyond it: over the gap to what's above, for rows of a list. */
    reachUp: Dp = 0.dp,
): Modifier = composed {
    if (!isTv()) return@composed this
    var focused by remember { mutableStateOf(false) }
    val tint by animateColorAsState(
        if (focused) MaterialTheme.colorScheme.onSurface.copy(alpha = FOCUS_TINT) else Color.Transparent,
        label = "focusTint",
    )
    this
        .onFocusChanged { focused = it.isFocused }
        .drawWithContent {
            drawContent()
            if (tint.alpha > 0f) {
                val up = reachUp.toPx()
                translate(top = -up) { drawOutline(shape.createOutline(Size(size.width, size.height + up), layoutDirection, this), tint) }
            }
        }
        .focusable()
}

/** How strongly a focused [tvFocusStop] is tinted: as the focus ripple in [RemoteFocusTheme]. */
private const val FOCUS_TINT = 0.2f

/**
 * On a TV, for a pane beside another one (the song next to the list): Up and Down stay in it.
 * Left and Right still go to the other pane and the navigation rail. Without it, Down from the
 * pane's top bar went to whatever was a little lower on the screen, the rail or the other pane,
 * instead of into the pane. Elsewhere it does nothing (it makes a focus group).
 */
fun Modifier.tvVerticalTrap(): Modifier = composed {
    if (!isTv()) return@composed this
    focusProperties {
        onExit = {
            if (requestedFocusDirection == FocusDirection.Up || requestedFocusDirection == FocusDirection.Down) cancelFocusChange()
        }
    }.focusGroup()
}

/**
 * On a TV, for something focusable that can be taller than the screen (a long text): while part
 * of it is off screen, Up and Down scroll it into view a bit at a time before the remote moves on
 * to what's next. Put it before the focusable (or clickable). Elsewhere it does nothing.
 */
fun Modifier.tvScrollThrough(): Modifier = composed {
    if (!isTv()) return@composed this
    val requester = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    this
        .bringIntoViewRequester(requester)
        .onGloballyPositioned { coords = it }
        .onPreviewKeyEvent { e ->
            if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            val down = when (e.key) {
                Key.DirectionDown -> true
                Key.DirectionUp -> false
                else -> return@onPreviewKeyEvent false
            }
            val c = coords?.takeIf { it.isAttached } ?: return@onPreviewKeyEvent false
            // The part on screen, in this item's own coordinates.
            val shown = c.boundsInRoot()
            val top = c.positionInRoot().y
            val visibleTop = shown.top - top
            val visibleBottom = shown.bottom - top
            val height = c.size.height.toFloat()
            val step = (visibleBottom - visibleTop) * 0.6f
            val width = c.size.width.toFloat()
            val next = when {
                down && visibleBottom < height - 1 -> Rect(0f, visibleBottom, width, (visibleBottom + step).coerceAtMost(height))
                !down && visibleTop > 1 -> Rect(0f, (visibleTop - step).coerceAtLeast(0f), width, visibleTop)
                else -> return@onPreviewKeyEvent false
            }
            scope.launch { requester.bringIntoView(next) }
            true
        }
}

/**
 * On a TV, for a scrolling list or page: Up and Down move to what can be focused, as usual, but
 * scroll a third of the way on instead when there's nothing more to focus that way, or when focus
 * would leave the list (for the top bar, say) while there's still more of it to see. So what can't
 * be focused (a chart, a text) can still be read, without making it a stop that does nothing.
 * Elsewhere it does nothing.
 *
 * The list must start below the screen's top bar (padded, not scrolling behind it under
 * contentPadding): otherwise it isn't below the bar's buttons, and Down from them can't get in.
 */
fun Modifier.dpadScroll(state: ScrollableState): Modifier = composed {
    if (!isTv()) return@composed this
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    var height by remember { mutableIntStateOf(0) }
    // Set when leaving was turned into a scroll, while moveFocus runs.
    val scrolledInstead = remember { BooleanArray(1) }
    fun scroll(sign: Int): Boolean {
        val can = if (sign > 0) state.canScrollForward else state.canScrollBackward
        if (can) scope.launch { state.animateScrollBy(sign * height / 3f) }
        return can
    }
    this
        .onSizeChanged { height = it.height }
        .onKeyEvent { e ->
            if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
            val direction = when (e.key) {
                Key.DirectionDown -> FocusDirection.Down
                Key.DirectionUp -> FocusDirection.Up
                else -> return@onKeyEvent false
            }
            scrolledInstead[0] = false
            val moved = focus.moveFocus(direction)
            if (moved || scrolledInstead[0]) return@onKeyEvent true
            scroll(if (direction == FocusDirection.Down) 1 else -1)
        }
        .focusProperties {
            onExit = {
                val sign = when (requestedFocusDirection) {
                    FocusDirection.Down -> 1
                    FocusDirection.Up -> -1
                    else -> 0
                }
                if (sign != 0 && scroll(sign)) {
                    scrolledInstead[0] = true
                    cancelFocusChange()
                }
            }
        }
        .focusGroup()
}
