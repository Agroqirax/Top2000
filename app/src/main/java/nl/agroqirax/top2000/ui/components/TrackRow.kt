package nl.agroqirax.top2000.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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

/**
 * The row for a song, wherever songs are listed: position, cover, title, then movement, artist and
 * release year, the planned time and a heart. A song not in the list has no position (nor
 * movement or time), and its cover moves up into the position's place.
 *
 * [onToggleFavorite] null: no heart, where picking a song is all a row is for. [showDelta] false
 * where the movement would mislead (a song that dropped out shows the year before's position).
 */
@Composable
fun TrackRow(
    row: TimelineRow,
    onClick: () -> Unit,
    onToggleFavorite: (() -> Unit)?,
    modifier: Modifier = Modifier,
    showTime: Boolean = true,
    showDelta: Boolean = true,
    played: Boolean = false,
    highlighted: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    // The heart answers at once, and the list catches up: it takes a moment to come back with
    // the change (on a TV box well after the remote's OK is let go). Reset when it does.
    var favorite by remember(row.isFavorite) { mutableStateOf(row.isFavorite) }
    val toggleFavorite = onToggleFavorite?.let { toggle ->
        {
            favorite = !favorite
            toggle()
        }
    }
    Row(
        modifier
            // On a TV, holding OK likes the song: quicker than moving over to the heart.
            .combinedClickable(onClick = onClick, onLongClick = toggleFavorite?.takeIf { isTv() })
            .background(if (highlighted) colors.primaryContainer.copy(alpha = 0.45f) else Color.Transparent)
            .padding(start = if (row.position > 0) 12.dp else 16.dp, end = if (toggleFavorite != null) 4.dp else 16.dp, top = 6.dp, bottom = 6.dp)
            .alpha(if (played) 0.55f else 1f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Lead(row.position, row.coverUrl, CoverSong(row.artist, row.title))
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
                if (showDelta && row.position > 0) DeltaChip(row.position, row.previousPosition, row.isReentry)
                SecondLine(row.artist, row.releaseYear?.let { "· $it" })
            }
        }
        if (showTime && row.position > 0 && row.plannedTime != null) {
            Text(
                TimeFormat.time(row.plannedTime),
                style = MaterialTheme.typography.labelLarge.tabular(),
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
        if (toggleFavorite != null) {
            IconToggleButton(checked = favorite, onCheckedChange = { toggleFavorite() }) {
                AppIcon(
                    if (favorite) R.drawable.ic_favorite_filled else R.drawable.ic_favorite,
                    stringResource(if (favorite) R.string.action_unfavorite else R.string.action_favorite),
                )
            }
        }
    }
}

/**
 * A [TrackRow] for a song that isn't a Top 2000 song (or wasn't recognised as one), under a
 * heading that says so: no heart, as only Top 2000 songs can be favourites. Without [coverUrl] a
 * cover is looked up, as for any song.
 */
@Composable
fun UnknownSongRow(artist: String, title: String, coverUrl: String?, modifier: Modifier = Modifier) {
    Row(
        modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Lead(0, coverUrl, CoverSong(artist, title))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (artist.isNotBlank()) Row { SecondLine(artist, null) }
        }
    }
}

/**
 * A song the radio played, laid out as a [TrackRow] without a position: cover, title, artist and
 * the time it started. [onClick] null: a song we don't know, which opens nothing.
 */
@Composable
fun PlayedSongRow(
    artist: String,
    title: String,
    coverUrl: String?,
    startTime: Long,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    played: Boolean = false,
    highlighted: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier
            .then(if (onClick != null) Modifier.combinedClickable(onClick = onClick) else Modifier)
            .background(if (highlighted) colors.primaryContainer.copy(alpha = 0.45f) else Color.Transparent)
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .alpha(if (played) 0.55f else 1f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Lead(0, coverUrl, CoverSong(artist, title))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = if (highlighted) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = if (highlighted) colors.primary else colors.onSurface,
            )
            if (artist.isNotBlank()) Row { SecondLine(artist, null) }
        }
        Text(
            TimeFormat.time(startTime),
            style = MaterialTheme.typography.labelLarge.tabular(),
            color = colors.onSurfaceVariant,
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

/** Position, if there is one, and the cover. */
@Composable
private fun Lead(position: Int, coverUrl: String?, song: CoverSong?) {
    if (position > 0) {
        PositionNumber(position, Modifier.widthIn(min = 52.dp))
        Spacer(Modifier.width(12.dp))
    }
    CoverImage(coverUrl, 48.dp, song = song)
    Spacer(Modifier.width(12.dp))
}

/** Artist, cut off first, then [after] (the release year), which always shows. In a row spaced by 6 dp. */
@Composable
private fun RowScope.SecondLine(artist: String?, after: String?) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    artist?.let {
        Text(it, style = MaterialTheme.typography.bodyMedium, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
    }
    after?.let {
        Text(it, style = MaterialTheme.typography.bodyMedium, color = color, maxLines = 1)
    }
}
