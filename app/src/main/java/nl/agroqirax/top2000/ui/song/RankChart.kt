package nl.agroqirax.top2000.ui.song

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import nl.agroqirax.top2000.data.db.HistoryPoint

/** One line in a [RankChart]: position per edition year. */
data class RankSeries(val positions: Map<Int, Int>, val color: Color)

/**
 * A single song's history. A tap, or a drag sideways (up and down still scrolls the page), selects
 * the edition nearest to the finger; to TalkBack it's a slider that reads out [description].
 */
@Composable
fun RankChart(
    points: List<HistoryPoint>,
    years: List<Int>,
    selected: Int,
    onSelect: (Int) -> Unit,
    description: String,
    modifier: Modifier = Modifier,
) {
    val edge = with(LocalDensity.current) { EDGE.toPx() }
    val haptics = LocalHapticFeedback.current
    val current by rememberUpdatedState(selected)
    val select by rememberUpdatedState(onSelect)
    val index = years.indexOf(selected).coerceAtLeast(0)
    RankChart(
        series = listOf(RankSeries(points.associate { it.year to it.position }, MaterialTheme.colorScheme.primary)),
        years = years,
        selected = selected,
        modifier = modifier
            // Or a drag from the latest editions is a Back gesture. Only there, and not in the page's
            // margin beside it, so Back still works from the very edge.
            .systemGestureExclusion { Rect(it.size.width - edge, 0f, it.size.width.toFloat(), it.size.height.toFloat()) }
            .semantics {
                stateDescription = description
                progressBarRangeInfo = ProgressBarRangeInfo(index.toFloat(), 0f..years.lastIndex.coerceAtLeast(0).toFloat(), (years.size - 2).coerceAtLeast(0))
                setProgress { target ->
                    val year = years.getOrNull(target.roundToInt())
                    if (year == null || year == current) {
                        false
                    } else {
                        select(year)
                        true
                    }
                }
            }
            .pointerInput(years) {
                detectTapGestures { at -> yearAt(at.x, years)?.let { select(it) } }
            }
            .pointerInput(years) {
                fun dragTo(x: Float) {
                    val year = yearAt(x, years) ?: return
                    if (year == current) return
                    haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    select(year)
                }
                detectHorizontalDragGestures(onDragStart = { dragTo(it.x) }) { change, _ ->
                    change.consume()
                    dragTo(change.position.x)
                }
            },
    )
}

/** How far into the chart, from the right, a drag may not turn into a Back gesture. */
private val EDGE = 40.dp

/** Room for the positions left of the lines, and for half a dot right of them. */
private val PLOT_LEFT = 44.dp
private val PLOT_RIGHT = 12.dp

/** The edition nearest to [x] in a chart that fills this area. */
private fun PointerInputScope.yearAt(x: Float, years: List<Int>): Int? {
    if (years.isEmpty()) return null
    val left = PLOT_LEFT.toPx()
    val right = size.width - PLOT_RIGHT.toPx()
    val year = years.first() + (x - left) / (right - left) * (years.last() - years.first())
    return years.minByOrNull { abs(it - year) }
}

/**
 * Chart position per edition; missing editions break the line. The y axis always runs evenly from
 * #1 at the top to #2000 at the bottom, so a line's height is the song's place in the list.
 * [selected]: the edition to mark.
 */
@Composable
fun RankChart(
    series: List<RankSeries>,
    years: List<Int>,
    modifier: Modifier = Modifier,
    selected: Int? = null,
    height: Dp = 220.dp,
) {
    val colors = MaterialTheme.colorScheme
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = colors.onSurfaceVariant)
    val lineWidth = if (series.size > 1) 2.5.dp else 3.dp

    Canvas(modifier.fillMaxWidth().height(height)) {
        if (years.isEmpty()) return@Canvas
        val left = PLOT_LEFT.toPx()
        val right = size.width - PLOT_RIGHT.toPx()
        val top = 10.dp.toPx()
        val bottom = size.height - 24.dp.toPx()
        val first = years.first()
        val last = years.last()
        fun x(year: Int) = left + (right - left) * (year - first) / max(1, last - first).toFloat()
        fun y(position: Int) = top + (bottom - top) * (position.coerceIn(RANKS) - RANKS.first) / (RANKS.last - RANKS.first).toFloat()

        for (p in GRID) {
            drawLine(colors.outlineVariant, Offset(left, y(p)), Offset(right, y(p)), strokeWidth = 1.dp.toPx())
            val text = measurer.measure("#$p", labelStyle)
            drawText(text, topLeft = Offset(left - text.size.width - 6.dp.toPx(), y(p) - text.size.height / 2f))
        }
        val labelYears = listOf(first, (first + last) / 2, last).distinct()
        for (yr in labelYears) {
            val text = measurer.measure(yr.toString(), labelStyle)
            val cx = (x(yr) - text.size.width / 2f).coerceIn(left - 8f, right - text.size.width.toFloat())
            drawText(text, topLeft = Offset(cx, bottom + 6.dp.toPx()))
        }

        if (selected != null) {
            drawLine(colors.onSurfaceVariant, Offset(x(selected), top), Offset(x(selected), bottom), strokeWidth = 1.5.dp.toPx())
        }

        for (s in series) {
            val path = Path()
            var drawing = false
            for (yr in years) {
                val position = s.positions[yr]
                if (position == null) {
                    drawing = false
                    continue
                }
                if (drawing) path.lineTo(x(yr), y(position)) else path.moveTo(x(yr), y(position))
                drawing = true
            }
            drawPath(path, s.color, style = Stroke(lineWidth.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            for ((yr, position) in s.positions) {
                drawCircle(s.color, radius = 3.5.dp.toPx(), center = Offset(x(yr), y(position)))
            }
        }
        if (selected != null) {
            for (s in series) {
                val c = Offset(x(selected), y(s.positions[selected] ?: continue))
                drawCircle(s.color, radius = 8.dp.toPx(), center = c)
                drawCircle(colors.background, radius = 4.dp.toPx(), center = c)
            }
        }
    }
}

/** The places in the list: the y axis is all of it for every song, so charts compare at a glance. */
private val RANKS = 1..2000

/** Positions with a gridline. */
private val GRID = listOf(1, 500, 1000, 1500, 2000)
