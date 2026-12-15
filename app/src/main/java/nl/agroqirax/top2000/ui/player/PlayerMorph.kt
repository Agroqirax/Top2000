package nl.agroqirax.top2000.ui.player

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.util.lerp

/**
 * The phone player's two forms, and the copies of [Part]s moving between them. The rest of each
 * form just fades.
 */
internal enum class Form { FULL, COMPACT, MOVING }

/** What both forms of the phone player show, and how it gets from one to the other. */
internal enum class Part {
    /**
     * Drawn once, all the time, over the forms' own (empty) frames: handing the video to the
     * other frame's view left both black for a moment.
     */
    VIDEO,

    /** Drawn once, by a [Form.MOVING] copy, while both forms are shown; theirs are hidden meanwhile. */
    COVER,
}

/**
 * How the phone player's full form (progress 0) and compact form (1, above an open tab) turn into
 * each other. Each form marks where it shows a [Part] with [anchor]; places are taken relative to
 * the root, so the forms needn't know where the other one is.
 *
 * Whether a part moves is decided in drawing, from which anchors are there: a form's anchors go
 * when it does, and the moving copy's once it's composed and placed, so the moving copy and the
 * forms' own copies never show (or hide) at once, nor leave a frame with neither.
 */
@Stable
internal class PlayerMorph(progress: Float) {
    /** 0: the full player, 1: the compact one. Read in layout and drawing only. */
    var progress by mutableFloatStateOf(progress)

    private data class Spot(val rect: Rect, val corner: Float)

    private var origin by mutableStateOf(Offset.Zero)
    private val spots = mutableStateMapOf<Pair<Form, Part>, Spot>()

    /** On the layout the forms are placed in: [videoRect] is relative to it. */
    val originModifier = Modifier.onGloballyPositioned { origin = it.positionInRoot() }

    /**
     * Where [form] shows [part], and its cover's [corner] radius if it should round off to it as it
     * moves. Goes on the outside of the part (before its own size and clip).
     */
    @Composable
    fun anchor(form: Form, part: Part, corner: Dp = 0.dp): Modifier {
        val key = form to part
        val cornerPx = with(LocalDensity.current) { corner.toPx() }
        DisposableEffect(form, part) { onDispose { spots.remove(key) } }
        // Outside the layer below: where it is, not where it's drawn.
        val track = Modifier.onGloballyPositioned {
            val spot = Spot(it.rectInRoot(), cornerPx)
            if (spots[key] != spot) spots[key] = spot
        }
        return when {
            form == Form.MOVING -> track.graphicsLayer { move(part) }
            part == Part.VIDEO -> track
            else -> track.graphicsLayer { if (moving(part)) alpha = 0f }
        }
    }

    /** How wide [part] is in the full form, once it was placed: the size a moving copy is made at. */
    @Composable
    fun fullWidth(part: Part): Dp? = spots[Form.FULL to part]?.let { with(LocalDensity.current) { it.rect.width.toDp() } }

    /** Where the video goes, relative to [originModifier]: between its frames, or in the one that's there. */
    fun videoRect(): Rect? {
        val full = spots[Form.FULL to Part.VIDEO]?.rect
        val compact = spots[Form.COMPACT to Part.VIDEO]?.rect
        val rect = if (full != null && compact != null) lerp(full, compact, progress) else full ?: compact
        return rect?.translate(-origin)
    }

    private fun moving(part: Part) =
        Form.entries.all { (it to part) in spots }

    /** The moving copy, made at the full form's size: moved and scaled to between the forms' copies. */
    private fun GraphicsLayerScope.move(part: Part) {
        val own = spots[Form.MOVING to part]?.rect
        val full = spots[Form.FULL to part]
        val compact = spots[Form.COMPACT to part]
        if (own == null || full == null || compact == null || own.width <= 0f || own.height <= 0f) {
            alpha = 0f
            return
        }
        val to = lerp(full.rect, compact.rect, progress)
        transformOrigin = TransformOrigin(0f, 0f)
        translationX = to.left - own.left
        translationY = to.top - own.top
        scaleX = to.width / own.width
        scaleY = to.height / own.height
        if (full.corner > 0f || compact.corner > 0f) {
            // In the layer's own (unscaled) size: rounder than the copy's own corners all the way.
            shape = RoundedCornerShape(lerp(full.corner, compact.corner, progress) / scaleX)
            clip = true
        }
    }

    // Not boundsInRoot: that's clipped, and the full player is clipped above the card as it grows.
    private fun LayoutCoordinates.rectInRoot() = Rect(positionInRoot(), size.toSize())
}
