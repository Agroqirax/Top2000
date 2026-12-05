package nl.agroqirax.top2000.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import nl.agroqirax.top2000.R
import nl.agroqirax.top2000.data.db.TimelineRow

/** One song in a chart list: position, cover, title/artist/year, movement, time and favourite toggle. */
@Composable
fun TrackRow(
    row: TimelineRow,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier,
    showTime: Boolean = true,
    played: Boolean = false,
    highlighted: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier
            .clickable(onClick = onClick)
            .background(if (highlighted) colors.primaryContainer.copy(alpha = 0.45f) else Color.Transparent)
            .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)
            .alpha(if (played) 0.55f else 1f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (row.position > 0) {
            PositionNumber(row.position, Modifier.widthIn(min = 52.dp))
        } else {
            Spacer(Modifier.width(52.dp))
        }
        Spacer(Modifier.width(12.dp))
        CoverImage(row.coverUrl, 48.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                row.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = if (highlighted) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = if (highlighted) colors.primary else colors.onSurface,
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (row.position > 0) DeltaChip(row.position, row.previousPosition, row.isReentry)
                Text(
                    row.artist,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                row.releaseYear?.let { year ->
                    Text(
                        "· $year",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }
        if (showTime && row.plannedTime != null) {
            Text(
                TimeFormat.time(row.plannedTime),
                style = MaterialTheme.typography.labelLarge.tabular(),
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
        IconToggleButton(checked = row.isFavorite, onCheckedChange = { onToggleFavorite() }) {
            AppIcon(
                if (row.isFavorite) R.drawable.ic_favorite_filled else R.drawable.ic_favorite,
                stringResource(if (row.isFavorite) R.string.action_unfavorite else R.string.action_favorite),
            )
        }
    }
}
