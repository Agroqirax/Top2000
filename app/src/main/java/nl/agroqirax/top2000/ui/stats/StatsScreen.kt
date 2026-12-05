package nl.agroqirax.top2000.ui.stats

import nl.agroqirax.top2000.ui.components.bottomWithOverlay
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import nl.agroqirax.top2000.ui.components.tabular
import nl.agroqirax.top2000.container
import nl.agroqirax.top2000.data.db.TimelineRow
import nl.agroqirax.top2000.ui.components.AppIcon
import nl.agroqirax.top2000.ui.components.CoverImage
import nl.agroqirax.top2000.ui.components.DeltaChip
import nl.agroqirax.top2000.ui.components.YearPicker

@Composable
fun StatsScreen(
    onOpenSong: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenSearch: () -> Unit,
    requestedYear: Int? = null,
    onRequestedYearShown: () -> Unit = {},
) {
    val context = LocalContext.current
    val vm: StatsViewModel = viewModel { StatsViewModel(context.container) }
    val state by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(requestedYear) {
        if (requestedYear != null) {
            vm.selectYear(requestedYear)
            onRequestedYearShown()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { YearPicker(state.year, state.years, vm::selectYear) },
                actions = {
                    IconButton(onClick = onOpenSearch) { AppIcon(R.drawable.ic_search, stringResource(R.string.action_search)) }
                },
            )
        },
    ) { padding ->
        LazyVerticalStaggeredGrid(
            columns = StaggeredGridCells.Adaptive(340.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding() + 8.dp, bottom = padding.bottomWithOverlay(16.dp)),
            verticalItemSpacing = 12.dp,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            state.summary?.let { s ->
                item(span = StaggeredGridItemSpan.FullLine) {
                    SummaryCard(
                        title = stringResource(R.string.stats_compared_to, state.previousYear ?: 0),
                        tiles = listOf(
                            s.newEntries to R.string.stats_new,
                            s.reentries to R.string.stats_reentries,
                            s.risers to R.string.stats_risers,
                            s.fallers to R.string.stats_fallers,
                            s.unchanged to R.string.stats_unchanged,
                            s.dropouts to R.string.stats_dropouts,
                        ),
                    )
                }
            }
            state.decades?.let { d -> item { DecadesCard(d, onOpenSong) } }
            if (state.risers.isNotEmpty()) item {
                SongListCard(stringResource(R.string.stats_biggest_risers), state.risers.map { it.row }, onOpenSong, showDelta = true)
            }
            if (state.fallers.isNotEmpty()) item {
                SongListCard(stringResource(R.string.stats_biggest_fallers), state.fallers.map { it.row }, onOpenSong, showDelta = true)
            }
            if (state.newEntries.isNotEmpty() && state.previousYear != null) item {
                SongListCard(stringResource(R.string.stats_highest_new), state.newEntries, onOpenSong)
            }
            if (state.reentries.isNotEmpty()) item {
                SongListCard(stringResource(R.string.stats_highest_reentries), state.reentries, onOpenSong)
            }
            if (state.dropouts.isNotEmpty()) item {
                SongListCard(
                    stringResource(R.string.stats_dropouts_title, state.previousYear ?: 0),
                    state.dropouts,
                    onOpenSong,
                )
            }
            if (state.topArtists.isNotEmpty()) item {
                StatCard(stringResource(R.string.stats_top_artists)) {
                    state.topArtists.forEachIndexed { i, a ->
                        Row(
                            Modifier.fillMaxWidth().clickable { onOpenArtist(a.artist) }.padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("${i + 1}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black, textAlign = TextAlign.End, modifier = Modifier.widthIn(min = 28.dp))
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(a.artist, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(stringResource(R.string.stats_artist_best, a.best), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(
                                pluralStringResource(R.plurals.stats_songs, a.songs, a.songs),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
            if (state.everPresent.isNotEmpty()) item {
                SongListCard(
                    stringResource(R.string.stats_ever_present, state.everPresent.size, state.totalEditions),
                    state.everPresent,
                    onOpenSong,
                    showDelta = true,
                )
            }
        }
    }
}

@Composable
private fun StatCard(title: String, content: @Composable () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer), shape = MaterialTheme.shapes.large) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
            content()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SummaryCard(title: String, tiles: List<Pair<Int, Int>>) {
    StatCard(title) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            tiles.forEach { (value, label) ->
                Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.medium) {
                    Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp).widthIn(min = 72.dp)) {
                        Text(value.toString(), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black)
                        Text(stringResource(label), style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun SongListCard(title: String, rows: List<TimelineRow>, onOpenSong: (String) -> Unit, showDelta: Boolean = false) {
    StatCard(title) {
        rows.forEach { row ->
            SongLine(row, onOpenSong) {
                if (showDelta) DeltaChip(row.position, row.previousPosition, row.isReentry, Modifier.padding(start = 8.dp))
            }
        }
    }
}

/** Position, cover, title and artist; [trailing] goes at the end. */
@Composable
private fun SongLine(row: TimelineRow, onOpenSong: (String) -> Unit, trailing: @Composable () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().clickable { onOpenSong(row.trackId) }.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            row.position.toString(),
            style = MaterialTheme.typography.titleMedium.tabular(),
            fontWeight = FontWeight.Black,
            textAlign = TextAlign.End,
            modifier = Modifier.widthIn(min = 44.dp),
        )
        Spacer(Modifier.width(12.dp))
        CoverImage(row.coverUrl, 40.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(row.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(row.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        trailing()
    }
}

/** Songs per decade as bars, the average year, and the oldest and newest song. */
@Composable
private fun DecadesCard(d: DecadeStats, onOpenSong: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    StatCard(stringResource(R.string.stats_decades)) {
        Text(
            stringResource(R.string.stats_average_year, d.averageYear) +
                if (d.dated < d.total) " · " + stringResource(R.string.stats_years_known, d.dated, d.total) else "",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 12.dp),
        )
        val max = d.decades.maxOf { it.second }.coerceAtLeast(1)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            d.decades.forEach { (decade, count) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        decadeLabel(decade),
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        modifier = Modifier.width(76.dp),
                    )
                    Box(Modifier.weight(1f).height(16.dp)) {
                        if (count > 0) {
                            Box(
                                Modifier
                                    .fillMaxWidth(count.toFloat() / max)
                                    .fillMaxHeight()
                                    .clip(CircleShape)
                                    .background(colors.primary),
                            )
                        }
                    }
                    Text(
                        count.toString(),
                        style = MaterialTheme.typography.labelLarge.tabular(),
                        textAlign = TextAlign.End,
                        modifier = Modifier.widthIn(min = 40.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        listOf(R.string.stats_oldest to d.oldest, R.string.stats_newest to d.newest).forEach { (label, row) ->
            Text(
                stringResource(label),
                style = MaterialTheme.typography.labelLarge,
                color = colors.primary,
                modifier = Modifier.padding(top = 4.dp),
            )
            SongLine(row, onOpenSong) {
                Text(
                    row.releaseYear.toString(),
                    style = MaterialTheme.typography.titleMedium.tabular(),
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
    }
}

/** "1960s"; in Dutch "jaren '60", but "jaren 2020" so it can't be mistaken for the 1920s. */
@Composable
private fun decadeLabel(decade: Int): String =
    if (decade < 2000) stringResource(R.string.decade_20th, decade, decade % 100) else stringResource(R.string.decade_21st, decade)
