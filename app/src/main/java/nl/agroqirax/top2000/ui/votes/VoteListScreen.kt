package nl.agroqirax.top2000.ui.votes

import androidx.compose.foundation.lazy.rememberLazyListState
import nl.agroqirax.top2000.ui.components.dpadScroll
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
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import nl.agroqirax.top2000.data.db.SearchRow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import nl.agroqirax.top2000.R
import nl.agroqirax.top2000.container
import nl.agroqirax.top2000.core.links.DeepLink
import nl.agroqirax.top2000.openInBrowser
import nl.agroqirax.top2000.ui.components.AppIcon
import nl.agroqirax.top2000.ui.components.CoverImage
import nl.agroqirax.top2000.ui.components.CoverSong
import nl.agroqirax.top2000.ui.components.TrackRow
import nl.agroqirax.top2000.ui.components.bottomWithOverlay
import nl.agroqirax.top2000.ui.search.SearchResultRow

/**
 * A Top 2000 vote list someone shared from npo.nl: the songs they voted for, where those ended up
 * once the new list is out, and a button to follow them all as favourites. Until then each song
 * has a heart rather than last year's position, which says little about this year's.
 */
@Composable
fun VoteListScreen(link: DeepLink.Votes, onOpenSong: (String) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val vm: VoteListViewModel = viewModel(key = "votes:${link.id}") { VoteListViewModel(context.container, link) }
    val state by vm.state.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        state.voter?.let { stringResource(R.string.votes_title_by, it) } ?: stringResource(R.string.votes_title),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) { AppIcon(R.drawable.ic_back, stringResource(R.string.action_back)) }
                },
            )
        },
    ) { padding ->
        val list = rememberLazyListState()
        when {
            state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
            state.failed -> Failed(onRetry = vm::retry, onOpenInBrowser = { context.openInBrowser(link.url) })
            else -> LazyColumn(
                state = list,
                contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = padding.bottomWithOverlay(24.dp)),
                modifier = Modifier.fillMaxSize().dpadScroll(list),
            ) {
                item { Header(state, onAddAll = { vm.addAll() }) }
                if (state.listOut) {
                    val inList = state.inList
                    val notInList = state.notInList
                    if (inList.isNotEmpty()) {
                        item { SectionTitle(stringResource(R.string.votes_in_list_title, state.year ?: 0)) }
                        items(inList) { item ->
                            val row = item.inList!!
                            TrackRow(row, onClick = { onOpenSong(row.trackId) }, onToggleFavorite = { vm.toggleFavorite(row) })
                        }
                    }
                    if (notInList.isNotEmpty()) {
                        item { SectionTitle(stringResource(R.string.votes_not_in_list_title)) }
                        items(notInList) { SongRow(it, onOpenSong, vm::toggleFavorite) }
                    }
                } else {
                    items(state.items) { SongRow(it, onOpenSong, vm::toggleFavorite) }
                }
            }
        }
    }
}

@Composable
private fun Header(state: VoteListState, onAddAll: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val summary = when {
            state.listOut && state.year != null ->
                pluralStringResource(R.plurals.votes_in_list, state.inList.size, state.inList.size, state.items.size, state.year)
            else -> null
        }
        summary?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
        if (state.items.any { it.trackId != null }) {
            val toAdd = state.toAdd.size
            FilledTonalButton(onClick = onAddAll, enabled = toAdd > 0, contentPadding = ButtonDefaults.ButtonWithIconContentPadding) {
                AppIcon(if (toAdd > 0) R.drawable.ic_favorite else R.drawable.ic_favorite_filled, null, Modifier.size(ButtonDefaults.IconSize))
                Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                Text(if (toAdd > 0) pluralStringResource(R.plurals.votes_add_favorites, toAdd, toAdd) else stringResource(R.string.votes_all_favorites))
            }
        }
    }
}

/** A song voted for outside the list (or before it's out): with its history if it was ever in the Top 2000. */
@Composable
private fun SongRow(item: VotedItem, onOpenSong: (String) -> Unit, onToggleFavorite: (SearchRow) -> Unit) {
    val known = item.known
    if (known != null) {
        SearchResultRow(known, onClick = { onOpenSong(known.trackId) }, onToggleFavorite = { onToggleFavorite(known) })
        return
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        CoverImage(item.song.coverUrl, 48.dp, song = CoverSong(item.song.artist, item.song.title))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(item.song.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${item.song.artist} · " + stringResource(R.string.votes_never_in_list),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun Failed(onRetry: () -> Unit, onOpenInBrowser: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(R.string.votes_failed), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onOpenInBrowser) { Text(stringResource(R.string.action_open_in_browser)) }
            FilledTonalButton(onClick = onRetry) { Text(stringResource(R.string.action_retry)) }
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
