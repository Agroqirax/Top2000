package nl.agroqirax.top2000.ui.compare

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import nl.agroqirax.top2000.R
import nl.agroqirax.top2000.container
import nl.agroqirax.top2000.ui.components.AppIcon
import nl.agroqirax.top2000.ui.components.CoverImage
import nl.agroqirax.top2000.ui.components.CoverSong
import nl.agroqirax.top2000.ui.components.DeltaChip
import nl.agroqirax.top2000.ui.components.EmptyState
import nl.agroqirax.top2000.ui.components.PageSectionTitle
import nl.agroqirax.top2000.ui.components.TrackRow
import nl.agroqirax.top2000.ui.components.bottomWithOverlay
import nl.agroqirax.top2000.ui.components.tabular
import nl.agroqirax.top2000.ui.search.SearchChips
import nl.agroqirax.top2000.ui.search.SearchField
import nl.agroqirax.top2000.ui.search.SearchViewModel
import nl.agroqirax.top2000.ui.search.clearFocusOnDrag
import nl.agroqirax.top2000.ui.song.RankChart
import nl.agroqirax.top2000.ui.song.RankSeries
import nl.agroqirax.top2000.ui.theme.MAX_SERIES
import nl.agroqirax.top2000.ui.theme.rememberSeriesColors

@Composable
fun CompareScreen(initial: List<String>, onOpenSong: (String) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val vm: CompareViewModel = viewModel(key = "compare:" + initial.joinToString(",")) { CompareViewModel(context.container, initial) }
    val state by vm.state.collectAsStateWithLifecycle()
    var adding by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.compare_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { AppIcon(R.drawable.ic_back, stringResource(R.string.action_back)) }
                },
            )
        },
    ) { padding ->
        val list = rememberLazyListState()
        LazyColumn(
            state = list,
            contentPadding = PaddingValues(bottom = padding.bottomWithOverlay(24.dp)),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(top = padding.calculateTopPadding()).fillMaxSize(),
        ) {
            if (state.songs.isEmpty()) {
                item {
                    EmptyState(
                        R.drawable.ic_compare,
                        stringResource(R.string.compare_title),
                        stringResource(R.string.compare_empty, MAX_SERIES),
                        Modifier.fillMaxWidth().padding(top = 48.dp),
                    )
                }
            } else {
                item { Comparison(state, onOpenSong, vm::remove) }
            }
            if (state.canAdd) {
                item {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        FilledTonalButton(onClick = { adding = true }, contentPadding = ButtonDefaults.ButtonWithIconContentPadding) {
                            AppIcon(R.drawable.ic_add, null, Modifier.size(ButtonDefaults.IconSize))
                            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                            Text(stringResource(R.string.compare_add))
                        }
                    }
                }
            }
        }
    }

    if (adding) {
        AddSongSheet(
            exclude = state.songs.map { it.track.id }.toSet(),
            onPick = { vm.add(it); adding = false },
            onDismiss = { adding = false },
        )
    }
}

/**
 * The songs, each with its position in the edition selected in the graph below them: like the song
 * page's, where no finger covers it. The latest edition at first. They stay in the order they were
 * added, so they don't jump about under a drag.
 */
@Composable
private fun Comparison(state: CompareState, onOpenSong: (String) -> Unit, onRemove: (String) -> Unit) {
    val latest = state.years.lastOrNull() ?: return
    val palette = rememberSeriesColors()
    var chosen by rememberSaveable { mutableStateOf<Int?>(null) }
    val year = chosen ?: latest
    val previousYear = state.years.lastOrNull { it < year }
    val inYear = state.songs.mapNotNull { song -> song.positions[year]?.let { "${song.track.title} #$it" } }
    Column {
        Row(Modifier.fillMaxWidth().padding(horizontal = SIDE), verticalAlignment = Alignment.CenterVertically) {
            PageSectionTitle(stringResource(R.string.song_history), Modifier.weight(1f))
            Text(year.toString(), style = MaterialTheme.typography.titleLarge.tabular())
        }
        Spacer(Modifier.height(4.dp))
        state.songs.forEach { song ->
            key(song.track.id) {
                SongRow(song, palette[song.slot], year, previousYear, onClick = { onOpenSong(song.track.id) }, onRemove = { onRemove(song.track.id) })
            }
        }
        Spacer(Modifier.height(8.dp))
        RankChart(
            series = state.songs.map { RankSeries(it.positions, palette[it.slot]) },
            years = state.years,
            selected = year,
            onSelect = { chosen = it },
            description = if (inYear.isEmpty()) stringResource(R.string.widget_not_in_list, year) else "$year: ${inYear.joinToString()}",
            modifier = Modifier.padding(horizontal = SIDE),
            height = 260.dp,
        )
    }
}

/** A song with the [color] of its line, and its position in [year]: a dash if it wasn't in the list. */
@Composable
private fun SongRow(song: CompareSong, color: Color, year: Int, previousYear: Int?, onClick: () -> Unit, onRemove: () -> Unit) {
    val track = song.track
    val position = song.positions[year]
    val previous = song.positions[previousYear]
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = SIDE, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(width = 5.dp, height = 40.dp).background(color, CircleShape))
        Spacer(Modifier.width(10.dp))
        CoverImage(track.coverUrl, 48.dp, song = CoverSong(track.artist, track.title))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(track.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            // As tall without a movement as with one, so the graph stays put under the finger.
            Row(
                Modifier.heightIn(min = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (position != null) {
                    DeltaChip(position, previous, isReentry = previous == null && song.positions.keys.any { it < year })
                }
                Text(track.artist, style = MaterialTheme.typography.bodyMedium, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Text(
            position?.let { "#$it" } ?: "–",
            style = MaterialTheme.typography.titleLarge.tabular(),
            fontWeight = FontWeight.Black,
            color = if (position == null) muted else Color.Unspecified,
            textAlign = TextAlign.End,
            maxLines = 1,
            modifier = Modifier.padding(start = 8.dp).widthIn(min = 68.dp),
        )
        IconButton(onClick = onRemove) {
            AppIcon(R.drawable.ic_close, stringResource(R.string.compare_remove, track.title), Modifier.size(20.dp))
        }
    }
}

/** Beside the page's content; the songs' rows go edge to edge. */
private val SIDE = 16.dp

@Composable
private fun AddSongSheet(exclude: Set<String>, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val search: SearchViewModel = viewModel(key = "compare-search") { SearchViewModel(context.container) }
    val state by search.state.collectAsStateWithLifecycle()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberBottomSheetState(SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)),
    ) {
        SearchField("", search::setQuery, Modifier.padding(horizontal = 16.dp))
        Spacer(Modifier.height(8.dp))
        SearchChips(search)
        Spacer(Modifier.height(4.dp))
        LazyColumn(Modifier.fillMaxWidth().height(420.dp).clearFocusOnDrag()) {
            items(state.results.filter { it.trackId !in exclude }, key = { it.trackId }) { row ->
                TrackRow(row.toTimelineRow(), onClick = { onPick(row.trackId) }, onToggleFavorite = null, showTime = !state.droppedOut, showDelta = !state.droppedOut)
            }
        }
    }
}
