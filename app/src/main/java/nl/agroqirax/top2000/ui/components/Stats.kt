package nl.agroqirax.top2000.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** A number with what it is and, smaller, when or of what: "#1 · Highest · 1999". */
data class Stat(val value: String, val label: String, val caption: String? = null)

/** [stats] in equal columns, straight on the page. */
@Composable
fun StatRow(stats: List<Stat>, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        for (stat in stats) {
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
                Text(stat.value, style = MaterialTheme.typography.headlineSmall.tabular(), fontWeight = FontWeight.Black, maxLines = 1)
                Text(stat.label, style = MaterialTheme.typography.labelLarge)
                if (stat.caption != null) {
                    Text(
                        stat.caption,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
