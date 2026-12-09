package nl.agroqirax.top2000.ui.artist

import nl.agroqirax.top2000.ui.components.tvFocusStop
import nl.agroqirax.top2000.ui.components.TrackRow
import androidx.compose.foundation.lazy.rememberLazyListState
import nl.agroqirax.top2000.ui.components.dpadScroll

import nl.agroqirax.top2000.ui.components.bottomWithOverlay
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import nl.agroqirax.top2000.R
import nl.agroqirax.top2000.container
import nl.agroqirax.top2000.ui.components.AppIcon
import nl.agroqirax.top2000.ui.components.CoverImage
import nl.agroqirax.top2000.ui.components.CoverSong
import nl.agroqirax.top2000.ui.components.StatTile
import nl.agroqirax.top2000.ui.components.TileGrid
import nl.agroqirax.top2000.ui.theme.MAX_SERIES

@Composable
fun ArtistScreen(
    name: String,
    onOpenSong: (String) -> Unit,
    onCompare: (List<String>) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val vm: ArtistViewModel = viewModel(key = "artist:$name") { ArtistViewModel(context.container, name) }
    val state by vm.state.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = {},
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
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(top = padding.calculateTopPadding()).fillMaxSize().dpadScroll(list),
        ) {
            item { Header(state) }
            if (state.all.isNotEmpty()) {
                item { Tiles(state) }
                item { PerEditionCard(state) }
                if (state.all.size > 1) {
                    item {
                        FilledTonalButton(
                            onClick = { onCompare(state.all.filter { it.best != null }.sortedBy { it.best }.take(MAX_SERIES).map { it.trackId }) },
                            modifier = Modifier.padding(horizontal = 16.dp),
                        ) {
                            AppIcon(R.drawable.ic_compare, null, Modifier.size(18.dp))
                            Spacer(Modifier.size(8.dp))
                            Text(stringResource(R.string.artist_compare_top, minOf(MAX_SERIES, state.all.size)))
                        }
                    }
                }
            }
            if (state.songs.isNotEmpty()) {
                item { SectionTitle(stringResource(R.string.artist_songs)) }
                items(state.songs, key = { it.trackId }) { row -> TrackRow(row.toTimelineRow(), onClick = { onOpenSong(row.trackId) }, onToggleFavorite = { vm.toggleFavorite(row) }) }
            }
            if (state.collaborations.isNotEmpty()) {
                item { SectionTitle(stringResource(R.string.artist_with_others)) }
                items(state.collaborations, key = { "with:" + it.trackId }) { row -> TrackRow(row.toTimelineRow(), onClick = { onOpenSong(row.trackId) }, onToggleFavorite = { vm.toggleFavorite(row) }) }
            }
            if (!state.loading && state.all.isEmpty()) {
                item {
                    Text(
                        stringResource(R.string.artist_not_found),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun Header(state: ArtistState) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (state.best != null) {
            CoverImage(state.best.coverUrl, 128.dp, corner = 64.dp, song = CoverSong(state.best.artist, state.best.title))
            Spacer(Modifier.height(16.dp))
        }
        Text(state.name, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        if (state.firstYear != null) {
            Text(
                pluralStringResource(R.plurals.artist_subtitle, state.all.size, state.all.size, state.firstYear),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun Tiles(state: ArtistState) {
    TileGrid(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        state.latestYear?.let { year ->
            tile { StatTile(stringResource(R.string.song_in_edition, year), state.inLatest.toString(), stringResource(R.string.artist_songs_unit), modifier = it) }
        }
        state.best?.let { best ->
            tile { StatTile(stringResource(R.string.stat_best), "#${best.best}", best.title, modifier = it) }
        }
        tile {
            StatTile(stringResource(R.string.artist_entries), state.totalEntries.toString(), pluralStringResource(R.plurals.artist_entries_caption, state.editionsWithSongs, state.editionsWithSongs), modifier = it)
        }
    }
}

@Composable
private fun PerEditionCard(state: ArtistState) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.padding(horizontal = 16.dp).tvFocusStop(CardDefaults.shape),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(R.string.artist_per_edition), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            EditionBars(state.songsPerYear, state.years)
        }
    }
}

/** Songs per edition as bars, one per year (gaps for editions without any). */
@Composable
private fun EditionBars(counts: Map<Int, Int>, years: List<Int>) {
    val colors = MaterialTheme.colorScheme
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = colors.onSurfaceVariant)
    val max = (counts.values.maxOrNull() ?: 0).coerceAtLeast(1)
    Canvas(Modifier.fillMaxWidth().height(120.dp)) {
        if (years.isEmpty()) return@Canvas
        val left = 24.dp.toPx()
        val bottom = size.height - 20.dp.toPx()
        val top = 4.dp.toPx()
        val slot = (size.width - left) / years.size
        val bar = (slot * 0.7f).coerceAtMost(14.dp.toPx())
        val maxText = measurer.measure(max.toString(), labelStyle)
        drawText(maxText, topLeft = Offset(left - maxText.size.width - 6.dp.toPx(), top))
        drawLine(colors.outlineVariant, Offset(left, bottom), Offset(size.width, bottom), strokeWidth = 1.dp.toPx())
        years.forEachIndexed { i, year ->
            val n = counts[year] ?: 0
            if (n == 0) return@forEachIndexed
            val h = (bottom - top) * n / max
            val x = left + slot * i + (slot - bar) / 2
            drawRoundRect(
                colors.primary,
                topLeft = Offset(x, bottom - h),
                size = Size(bar, h),
                cornerRadius = CornerRadius(bar / 2, bar / 2),
            )
        }
        val labels = listOf(years.first(), years.last()).distinct()
        labels.forEach { year ->
            val i = years.indexOf(year)
            val text = measurer.measure(year.toString(), labelStyle)
            val cx = (left + slot * i + slot / 2 - text.size.width / 2f).coerceIn(left, size.width - text.size.width)
            drawText(text, topLeft = Offset(cx, bottom + 4.dp.toPx()))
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
