package nl.agroqirax.top2000.ui.song

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import nl.agroqirax.top2000.data.db.HistoryPoint
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max

/** One line in a [RankChart]: position per edition year. */
data class RankSeries(val positions: Map<Int, Int>, val color: Color)

/** A single song's history, with its best edition marked. */
@Composable
fun RankChart(points: List<HistoryPoint>, years: List<Int>, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val best = points.minByOrNull { it.position }
    RankChart(
        series = listOf(RankSeries(points.associate { it.year to it.position }, colors.primary)),
        years = years,
        modifier = modifier,
        highlight = best?.let { it.year to it.position },
    )
}

/**
 * Chart position per edition; missing editions break the line. The y axis is logarithmic (#1 at
 * the top), so movement in the top 100 stays visible next to that lower down, and spans only the
 * positions shown (see [rankAxis]).
 */
@Composable
fun RankChart(
    series: List<RankSeries>,
    years: List<Int>,
    modifier: Modifier = Modifier,
    highlight: Pair<Int, Int>? = null,
    height: Dp = 220.dp,
) {
    val colors = MaterialTheme.colorScheme
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = colors.onSurfaceVariant)
    val lineWidth = if (series.size > 1) 2.5.dp else 3.dp
    val axis = remember(series) { rankAxis(series.flatMap { it.positions.values }) }

    Canvas(modifier.fillMaxWidth().height(height)) {
        if (years.isEmpty()) return@Canvas
        val left = 44.dp.toPx()
        val right = size.width - 12.dp.toPx()
        val top = 10.dp.toPx()
        val bottom = size.height - 24.dp.toPx()
        val first = years.first()
        val last = years.last()
        fun x(year: Int) = left + (right - left) * (year - first) / max(1, last - first).toFloat()
        val lnTop = ln(axis.first.toFloat())
        val lnSpan = ln(axis.last.toFloat()) - lnTop
        fun y(position: Int) = top + (bottom - top) * (ln(position.coerceIn(axis).toFloat()) - lnTop) / lnSpan

        // Roundest first, each only where its label has room.
        val gap = measurer.measure("#1", labelStyle).size.height + 4.dp.toPx()
        val grid = mutableListOf<Int>()
        for (p in rankGridCandidates(axis)) if (grid.none { abs(y(it) - y(p)) < gap }) grid += p
        for (p in grid) {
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
        if (highlight != null) {
            val c = Offset(x(highlight.first), y(highlight.second))
            drawCircle(colors.tertiary, radius = 7.dp.toPx(), center = c)
            drawCircle(colors.onTertiary, radius = 3.dp.toPx(), center = c)
        }
    }
}

/** Round positions the y axis may start or end at, and draw gridlines at. */
private val AXIS_STEPS = listOf(1, 2, 5, 10, 20, 50, 100, 200, 500, 1000, 1500, 2000)

/** Fewest [AXIS_STEPS] the axis spans, so that a move of a place or two doesn't fill the chart. */
private const val MIN_AXIS_STEPS = 2

/**
 * The y axis' range for these [positions]: from the step at or above the best to the one at or
 * below the worst. Over the full 1–2000 a song's line sits near the top (the top 100 takes 60% of
 * the height) or is squeezed into the bottom (#1000–#2000 is its last 9%).
 */
internal fun rankAxis(positions: Collection<Int>): IntRange {
    if (positions.isEmpty()) return 1..2000
    var lo = AXIS_STEPS.indexOfLast { it <= positions.min() }.coerceAtLeast(0)
    var hi = AXIS_STEPS.indexOfFirst { it >= positions.max() }.let { if (it < 0) AXIS_STEPS.lastIndex else it }
    // Grows downwards first: there's more room for a line at the bottom than above #1.
    while (hi - lo < MIN_AXIS_STEPS) if (hi < AXIS_STEPS.lastIndex) hi++ else lo--
    return AXIS_STEPS[lo]..AXIS_STEPS[hi]
}

/** Where gridlines may go on [axis], most wanted first: its ends, then powers of ten, fives, twos. */
internal fun rankGridCandidates(axis: IntRange): List<Int> {
    fun roundness(p: Int): Int {
        var lead = p
        while (lead >= 10 && lead % 10 == 0) lead /= 10
        return when (lead) {
            1 -> 0
            5 -> 1
            2 -> 2
            else -> 3
        }
    }
    return (listOf(axis.first, axis.last) + AXIS_STEPS.filter { it in axis }.sortedBy(::roundness)).distinct()
}
