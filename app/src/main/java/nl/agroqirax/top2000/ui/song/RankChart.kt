package nl.agroqirax.top2000.ui.song

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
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
 * Chart position per edition. The y axis is logarithmic (#1 at the top) so movement in the top
 * 100 stays visible next to the full 1–2000 range; missing editions break the line.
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

    Canvas(modifier.fillMaxWidth().height(height)) {
        if (years.isEmpty()) return@Canvas
        val left = 44.dp.toPx()
        val right = size.width - 12.dp.toPx()
        val top = 10.dp.toPx()
        val bottom = size.height - 24.dp.toPx()
        val first = years.first()
        val last = years.last()
        fun x(year: Int) = left + (right - left) * (year - first) / max(1, last - first).toFloat()
        fun y(position: Int) = top + (bottom - top) * (ln(position.toFloat()) / ln(2000f))

        for (p in listOf(1, 10, 100, 1000, 2000)) {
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
