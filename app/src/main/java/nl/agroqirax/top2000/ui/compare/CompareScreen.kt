package nl.agroqirax.top2000.ui.compare

import nl.agroqirax.top2000.ui.search.clearFocusOnDrag
import nl.agroqirax.top2000.ui.components.tvFocusStop
import nl.agroqirax.top2000.ui.components.tvScrollThrough
import nl.agroqirax.top2000.ui.components.tvVerticalTrap
import nl.agroqirax.top2000.ui.search.SearchChips
import nl.agroqirax.top2000.ui.search.SearchField
import nl.agroqirax.top2000.ui.components.TrackRow
import androidx.compose.foundation.lazy.rememberLazyListState
import nl.agroqirax.top2000.ui.components.dpadScroll

import nl.agroqirax.top2000.ui.components.bottomWithOverlay
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import nl.agroqirax.top2000.R
import nl.agroqirax.top2000.container
import nl.agroqirax.top2000.ui.components.AppIcon
import nl.agroqirax.top2000.ui.components.EmptyState
import nl.agroqirax.top2000.ui.components.tabular
import nl.agroqirax.top2000.ui.search.SearchViewModel
import nl.agroqirax.top2000.ui.song.RankChart
import nl.agroqirax.top2000.ui.song.RankSeries
import nl.agroqirax.top2000.ui.theme.MAX_SERIES
import nl.agroqirax.top2000.ui.theme.rememberSeriesColors

@Composable
fun CompareScreen(initial: List<String>, onOpenSong: (String) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val vm: CompareViewModel = viewModel(key = "compare:" + initial.joinToString(",")) { CompareViewModel(context.container, initial) }
    val state by vm.state.collectAsStateWithLifecycle()
    val palette = rememberSeriesColors()
    var adding by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        // Beside the list on a TV: Down from the top bar goes into the comparison, not to the rail.
        modifier = Modifier.tvVerticalTrap(),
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
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = padding.bottomWithOverlay(24.dp)),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(top = padding.calculateTopPadding()).fillMaxSize().dpadScroll(list),
        ) {
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    state.songs.forEach { song ->
                        InputChip(
                            selected = false,
                            onClick = { onOpenSong(song.track.id) },
                            label = { Text(song.track.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            leadingIcon = { Dot(palette[song.slot]) },
                            trailingIcon = {
                                IconButton(onClick = { vm.remove(song.track.id) }, modifier = Modifier.size(24.dp)) {
                                    AppIcon(R.drawable.ic_close, stringResource(R.string.compare_remove, song.track.title), Modifier.size(18.dp))
                                }
                            },
                        )
                    }
                    if (state.canAdd) {
                        AssistChip(
                            onClick = { adding = true },
                            label = { Text(stringResource(R.string.compare_add)) },
                            leadingIcon = { AppIcon(R.drawable.ic_add, null, Modifier.size(18.dp)) },
                        )
                    }
                }
            }
            if (state.songs.isEmpty()) {
                item {
                    Box(Modifier.fillMaxWidth().padding(top = 48.dp), contentAlignment = Alignment.Center) {
                        EmptyState(R.drawable.ic_compare, stringResource(R.string.compare_title), stringResource(R.string.compare_empty, MAX_SERIES))
                    }
                }
                return@LazyColumn
            }
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    modifier = Modifier.tvFocusStop(CardDefaults.shape),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text(stringResource(R.string.song_history), style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(8.dp))
                        RankChart(
                            series = state.songs.map { RankSeries(it.positions, palette[it.slot]) },
                            years = state.years,
                            height = 260.dp,
                        )
                    }
                }
            }
            item { CompareTable(state, palette) }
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

@Composable
private fun Dot(color: Color, size: Int = 12) {
    Box(Modifier.size(size.dp).background(color, CircleShape))
}

/** Position per edition, one column per song; the best of each year is bold. */
@Composable
private fun CompareTable(state: CompareState, palette: List<Color>) {
    val numberStyle = MaterialTheme.typography.bodyLarge.tabular()
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    // On a TV the remote stops on it and scrolls through it a screen at a time.
    Column(Modifier.tvScrollThrough().tvFocusStop(MaterialTheme.shapes.medium)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.compare_year), style = MaterialTheme.typography.labelLarge, color = muted, modifier = Modifier.width(64.dp))
            state.songs.forEach { song ->
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { Dot(palette[song.slot], 14) }
            }
        }
        SummaryRow(stringResource(R.string.stat_best), state.songs.map { it.best?.let { b -> "#$b" } ?: "–" })
        SummaryRow(stringResource(R.string.stat_average), state.songs.map { it.average?.let { a -> "#$a" } ?: "–" })
        SummaryRow(stringResource(R.string.stat_editions), state.songs.map { it.positions.size.toString() })
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(vertical = 4.dp))
        state.tableYears.forEach { year ->
            val cells = state.songs.map { it.positions[year] }
            val best = cells.filterNotNull().minOrNull()
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(year.toString(), style = MaterialTheme.typography.titleSmall, modifier = Modifier.width(64.dp))
                cells.forEach { position ->
                    Text(
                        position?.toString() ?: "–",
                        style = numberStyle,
                        fontWeight = if (position != null && position == best && cells.size > 1) FontWeight.Black else null,
                        color = if (position == null) muted else MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun SummaryRow(label: String, values: List<String>) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(64.dp))
        values.forEach {
            Text(it, style = MaterialTheme.typography.titleSmall.tabular(), fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
        }
    }
}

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
        SearchChips(state, search)
        Spacer(Modifier.height(4.dp))
        LazyColumn(Modifier.fillMaxWidth().height(420.dp).clearFocusOnDrag()) {
            items(state.results.filter { it.trackId !in exclude }, key = { it.trackId }) { row ->
                TrackRow(row.toTimelineRow(), onClick = { onPick(row.trackId) }, onToggleFavorite = null)
            }
        }
    }
}
