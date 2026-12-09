package nl.agroqirax.top2000.ui.components

import android.animation.ValueAnimator
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints

/**
 * For a line of text with no room to wrap: when it doesn't fit, it scrolls by slowly, like the
 * sign on a bus, pausing at the start each time. With "Remove animations" on it stays put, and
 * the text's own ellipsis cuts it off instead.
 *
 * Only for a few lines at a time (the song on air), not for every row of a list.
 */
@Composable
fun Modifier.marquee(): Modifier {
    val motion = remember { ValueAnimator.areAnimatorsEnabled() }
    return if (motion) basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = MARQUEE_PAUSE_MS, repeatDelayMillis = MARQUEE_PAUSE_MS) else this
}

private const val MARQUEE_PAUSE_MS = 2_500

/**
 * One line of [text], and [shorter] in its place only when [text] doesn't fit (a title without
 * its version tag, see SongTitle). When even that doesn't fit, it scrolls ([marquee]).
 * [style] says all about the text's look, as the width is measured with it.
 */
@Composable
fun FitText(text: String, shorter: String, style: TextStyle, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier) {
        val measurer = rememberTextMeasurer()
        val merged = LocalTextStyle.current.merge(style)
        val maxWidth = constraints.maxWidth
        val shown = remember(text, shorter, merged, maxWidth) {
            val fits = shorter == text || maxWidth == Constraints.Infinity ||
                !measurer.measure(text, merged, maxLines = 1, softWrap = false, constraints = Constraints(maxWidth = maxWidth)).hasVisualOverflow
            if (fits) text else shorter
        }
        Text(shown, style = merged, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.marquee())
    }
}
