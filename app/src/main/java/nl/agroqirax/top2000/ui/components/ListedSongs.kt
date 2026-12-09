package nl.agroqirax.top2000.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import nl.agroqirax.top2000.R
import nl.agroqirax.top2000.data.db.SearchRow

/**
 * A song on someone's list: a vote list, an imported playlist. [known] is the Top 2000 song it is,
 * with where it stands in the edition the list is held against; null when it isn't one (or
 * wasn't recognised as one).
 */
data class ListedSong(val artist: String, val title: String, val coverUrl: String?, val known: SearchRow?)

/** The Top 2000 songs of [songs] that aren't favourites yet, once each. */
fun List<ListedSong>.notYetFavorites(): List<String> = mapNotNull { it.known?.takeUnless { k -> k.isFavorite }?.trackId }.distinct()

/**
 * Someone's list of songs, held against [year]'s list: how many are in it, a button to like all
 * the Top 2000 songs on it, and each song with its heart. Once [year]'s list is out ([listOut])
 * the songs in it come first, in its order; the others keep the list's own order. Songs that
 * aren't Top 2000 songs go last, folded away unless [unknownOpen]. Their covers are looked up
 * as they come on screen, as for any song without one.
 */
@Composable
fun ListedSongs(
    songs: List<ListedSong>,
    year: Int?,
    listOut: Boolean,
    onOpenSong: (String) -> Unit,
    onToggleFavorite: (SearchRow) -> Unit,
    onLikeAll: () -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    unknownOpen: Boolean = true,
) {
    val known = songs.mapNotNull { it.known }.distinctBy { it.trackId }
    val unknown = songs.filter { it.known == null }
    val inList = if (listOut) known.filter { it.position != null }.sortedBy { it.position } else emptyList()
    val others = if (listOut) known.filter { it.position == null } else known
    var showUnknown by rememberSaveable { mutableStateOf(unknownOpen) }
    val list = rememberLazyListState()
    LazyColumn(state = list, contentPadding = contentPadding, modifier = modifier.fillMaxSize().dpadScroll(list)) {
        item { Header(songs.size, inList.size, year.takeIf { listOut }, known.isNotEmpty(), songs.notYetFavorites().size, onLikeAll) }
        if (inList.isNotEmpty()) {
            item { SectionTitle(stringResource(R.string.votes_in_list_title, year ?: 0)) }
            items(inList, key = { "in:" + it.trackId }) { row ->
                TrackRow(row.toTimelineRow(), onClick = { onOpenSong(row.trackId) }, onToggleFavorite = { onToggleFavorite(row) })
            }
        }
        if (others.isNotEmpty()) {
            if (inList.isNotEmpty()) item { SectionTitle(stringResource(R.string.votes_not_in_list_title)) }
            items(others, key = { "out:" + it.trackId }) { row ->
                TrackRow(row.toTimelineRow(), onClick = { onOpenSong(row.trackId) }, onToggleFavorite = { onToggleFavorite(row) })
            }
        }
        if (unknown.isNotEmpty()) {
            item {
                Row(
                    Modifier.fillMaxWidth().clickable { showUnknown = !showUnknown }.padding(end = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.weight(1f)) { SectionTitle(pluralStringResource(R.plurals.import_section_missing, unknown.size, unknown.size)) }
                    AppIcon(R.drawable.ic_expand_more, null, Modifier.rotate(if (showUnknown) 180f else 0f))
                }
            }
            if (showUnknown) {
                items(unknown.size, key = { "unknown:$it" }) { i ->
                    val song = unknown[i]
                    UnknownSongRow(song.artist, song.title, song.coverUrl)
                }
            }
        }
    }
}

/** How many are in [year]'s list (null: none to say, it isn't out), and the button to like them all. */
@Composable
private fun Header(total: Int, inList: Int, year: Int?, anyKnown: Boolean, toAdd: Int, onLikeAll: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        year?.let { Text(pluralStringResource(R.plurals.votes_in_list, inList, inList, total, it), style = MaterialTheme.typography.bodyLarge) }
        if (anyKnown) {
            FilledTonalButton(onClick = onLikeAll, enabled = toAdd > 0, contentPadding = ButtonDefaults.ButtonWithIconContentPadding) {
                AppIcon(if (toAdd > 0) R.drawable.ic_favorite else R.drawable.ic_favorite_filled, null, Modifier.size(ButtonDefaults.IconSize))
                Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                Text(if (toAdd > 0) pluralStringResource(R.plurals.votes_add_favorites, toAdd, toAdd) else stringResource(R.string.votes_all_favorites))
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}
