package nl.agroqirax.top2000.ui.components

import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** A labelled number ("Best · #1 · 1999") in a tonal card. */
@Composable
fun StatTile(
    label: String,
    value: String,
    caption: String?,
    modifier: Modifier = Modifier,
    container: Color = MaterialTheme.colorScheme.secondaryContainer,
    content: Color = MaterialTheme.colorScheme.onSecondaryContainer,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = container, contentColor = content),
        // On a TV a stop for the remote, so the rest of the page below can be reached.
        modifier = modifier.tvFocusStop(CardDefaults.shape),
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium)
            Text(value, style = MaterialTheme.typography.headlineSmall.tabular(), fontWeight = FontWeight.Black)
            // Always three lines, so tiles in a grid line up even when one has no caption.
            Text(caption.orEmpty(), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Collects the tiles of a [TileGrid]; each gets the modifier that sizes it. */
class TileGridScope internal constructor() {
    internal val tiles = mutableListOf<@Composable (Modifier) -> Unit>()

    fun tile(content: @Composable (Modifier) -> Unit) {
        tiles += content
    }
}

/**
 * Tiles in equal columns, as many as fit at [minTileWidth] (at most [maxColumns]), each row as
 * tall as its tallest tile. A short last row keeps the same tile width instead of stretching.
 */
@Composable
fun TileGrid(
    modifier: Modifier = Modifier,
    minTileWidth: Dp = 104.dp,
    maxColumns: Int = 4,
    spacing: Dp = 8.dp,
    content: TileGridScope.() -> Unit,
) {
    val tiles = TileGridScope().apply(content).tiles
    BoxWithConstraints(modifier) {
        val columns = ((maxWidth + spacing) / (minTileWidth + spacing)).toInt().coerceIn(1, maxColumns)
        Column(verticalArrangement = Arrangement.spacedBy(spacing)) {
            tiles.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(spacing)) {
                    row.forEach { tile -> tile(Modifier.weight(1f).fillMaxHeight()) }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}
