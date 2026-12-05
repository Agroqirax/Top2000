package nl.agroqirax.top2000.ui.song

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import nl.agroqirax.top2000.data.db.HistoryPoint
import kotlin.math.ln
import kotlin.math.max

/**
 * Chart position per edition. The y axis is logarithmic (#1 at the top) so movement in the top
 * 100 stays visible next to the full 1–2000 range; missing editions break the line.
 */
@Composable
fun RankChart(points: List<HistoryPoint>, years: List<Int>, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = colors.onSurfaceVariant)
    val best = points.minByOrNull { it.position }

    Canvas(modifier.fillMaxWidth().height(220.dp)) {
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

        val byYear = points.associateBy { it.year }
        val path = Path()
        var drawing = false
        for (yr in years) {
            val point = byYear[yr]
            if (point == null) {
                drawing = false
                continue
            }
            if (drawing) path.lineTo(x(yr), y(point.position)) else path.moveTo(x(yr), y(point.position))
            drawing = true
        }
        drawPath(path, colors.primary, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        for (point in points) {
            drawCircle(colors.primary, radius = 3.5.dp.toPx(), center = Offset(x(point.year), y(point.position)))
        }
        if (best != null) {
            val c = Offset(x(best.year), y(best.position))
            drawCircle(colors.tertiary, radius = 7.dp.toPx(), center = c)
            drawCircle(colors.onTertiary, radius = 3.dp.toPx(), center = c)
        }
    }
}
