package nl.agroqirax.top2000.ui.artist

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import nl.agroqirax.top2000.R
import nl.agroqirax.top2000.container
import nl.agroqirax.top2000.ui.components.AppIcon
import nl.agroqirax.top2000.ui.components.CoverPage
import nl.agroqirax.top2000.ui.components.CoverSong
import nl.agroqirax.top2000.ui.components.PageCover
import nl.agroqirax.top2000.ui.components.PageSectionTitle
import nl.agroqirax.top2000.ui.components.Stat
import nl.agroqirax.top2000.ui.components.StatRow
import nl.agroqirax.top2000.ui.components.TrackRow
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

    val best = state.best
    CoverPage(
        title = state.name,
        cover = best?.let { PageCover(it.coverUrl, CoverSong(it.artist, it.title)) },
        onBack = onBack,
        actions = { container ->
            if (state.all.isNotEmpty()) {
                // The artist's highest songs.
                IconButton(
                    onClick = { onCompare(state.all.filter { it.best != null }.sortedBy { it.best }.take(MAX_SERIES).map { it.trackId }) },
                    colors = IconButtonDefaults.iconButtonColors(containerColor = container),
                ) { AppIcon(R.drawable.ic_compare, stringResource(R.string.compare_title)) }
            }
        },
        header = if (state.loading) null else ({ title -> Header(state, title) }),
        round = true,
        spacing = 8.dp,
    ) {
        if (state.all.isNotEmpty()) {
            item { Stats(state) }
            item { PerEdition(state) }
        }
        if (state.songs.isNotEmpty()) {
            item { PageSectionTitle(stringResource(R.string.artist_songs), TITLE_PADDING) }
            items(state.songs, key = { it.trackId }) { row -> TrackRow(row.toTimelineRow(), onClick = { onOpenSong(row.trackId) }, onToggleFavorite = { vm.toggleFavorite(row) }) }
        }
        if (state.collaborations.isNotEmpty()) {
            item { PageSectionTitle(stringResource(R.string.artist_with_others), TITLE_PADDING) }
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

@Suppress("ModifierParameter") // It's for the title, not for the whole header.
@Composable
private fun Header(state: ArtistState, titleModifier: Modifier) {
    Text(state.name, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, modifier = titleModifier)
    if (state.firstYear != null) {
        Text(
            pluralStringResource(R.plurals.artist_subtitle, state.all.size, state.all.size, state.firstYear),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun Stats(state: ArtistState) {
    StatRow(
        listOfNotNull(
            state.latestYear?.let { Stat(state.inLatest.toString(), stringResource(R.string.song_in_edition, it), stringResource(R.string.artist_songs_unit)) },
            state.best?.let { Stat("#${it.best}", stringResource(R.string.stat_best), it.title) },
            Stat(
                state.totalEntries.toString(),
                stringResource(R.string.artist_entries),
                pluralStringResource(R.plurals.artist_entries_caption, state.editionsWithSongs, state.editionsWithSongs),
            ),
        ),
        Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

@Composable
private fun PerEdition(state: ArtistState) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        PageSectionTitle(stringResource(R.string.artist_per_edition))
        Spacer(Modifier.height(8.dp))
        EditionBars(state.songsPerYear, state.years)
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

private val TITLE_PADDING = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp)
