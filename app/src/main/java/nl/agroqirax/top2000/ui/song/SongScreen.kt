package nl.agroqirax.top2000.ui.song

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import nl.agroqirax.top2000.R
import nl.agroqirax.top2000.ui.components.tabular
import nl.agroqirax.top2000.container
import nl.agroqirax.top2000.data.prefs.ColorSource
import nl.agroqirax.top2000.ui.components.AppIcon
import nl.agroqirax.top2000.ui.components.CoverImage
import nl.agroqirax.top2000.ui.components.DeltaChip
import nl.agroqirax.top2000.ui.components.PositionNumber
import nl.agroqirax.top2000.ui.components.TimeFormat
import nl.agroqirax.top2000.ui.theme.LocalAppSettings
import nl.agroqirax.top2000.ui.theme.Top2000Theme
import nl.agroqirax.top2000.ui.theme.rememberCoverSeed

@Composable
fun SongScreen(trackId: String, onBack: (() -> Unit)?) {
    val context = LocalContext.current
    val vm: SongViewModel = viewModel(key = trackId) { SongViewModel(context.container, trackId) }
    val state by vm.state.collectAsStateWithLifecycle()
    val settings = LocalAppSettings.current
    val seed = if (settings.colorSource == ColorSource.SONG) rememberCoverSeed(state.track?.coverUrl) else null

    Top2000Theme(settings, seedOverride = seed) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {},
                    navigationIcon = {
                        if (onBack != null) {
                            IconButton(onClick = onBack) { AppIcon(R.drawable.ic_back, stringResource(R.string.action_back)) }
                        }
                    },
                    actions = {
                        IconToggleButton(checked = state.isFavorite, onCheckedChange = { vm.toggleFavorite() }) {
                            AppIcon(
                                if (state.isFavorite) R.drawable.ic_favorite_filled else R.drawable.ic_favorite,
                                stringResource(if (state.isFavorite) R.string.action_unfavorite else R.string.action_favorite),
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                )
            },
        ) { padding ->
            val track = state.track ?: return@Scaffold
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding(), bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                item {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        CoverImage(track.coverUrl, 200.dp, corner = 40.dp)
                        Spacer(Modifier.height(16.dp))
                        Text(
                            track.title,
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            track.artist,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                item { ThisEditionCard(state) }
                item { ListenButtons(track.artist, track.title) }
                if (state.history.isNotEmpty()) {
                    item {
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                            Column(Modifier.padding(16.dp)) {
                                Text(stringResource(R.string.song_history), style = MaterialTheme.typography.titleMedium)
                                Spacer(Modifier.height(8.dp))
                                RankChart(state.history, state.years)
                            }
                        }
                    }
                }
                state.stats?.let { stats -> item { StatsTiles(stats) } }
                if (state.history.isNotEmpty()) {
                    item { Text(stringResource(R.string.song_per_edition), style = MaterialTheme.typography.titleMedium) }
                    val byYear = state.history.associateBy { it.year }
                    items(state.history.asReversed(), key = { it.year }) { point ->
                        val prevYear = state.years.lastOrNull { it < point.year }
                        val prev = prevYear?.let(byYear::get)?.position
                        val reentry = prev == null && state.history.any { it.year < point.year }
                        Column {
                            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(point.year.toString(), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                DeltaChip(point.position, prev, reentry)
                                Spacer(Modifier.size(12.dp))
                                PositionNumber(point.position, Modifier.widthIn(min = 56.dp))
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ThisEditionCard(state: SongState) {
    val year = state.latestYear ?: return
    val latest = state.latest
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
        Row(Modifier.padding(16.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.song_in_edition, year), style = MaterialTheme.typography.labelLarge)
                if (latest == null) {
                    Text(stringResource(R.string.song_not_in_edition), style = MaterialTheme.typography.titleMedium)
                } else {
                    latest.plannedTime?.let {
                        Text(stringResource(R.string.song_planned_at, TimeFormat.dayTime(it)), style = MaterialTheme.typography.bodyMedium)
                    }
                    Spacer(Modifier.height(4.dp))
                    DeltaChip(latest.position, state.previousOfLatest, state.previousOfLatest == null && state.history.size > 1)
                }
            }
            if (latest != null) PositionNumber(latest.position, large = true)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StatsTiles(stats: SongStats) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        StatTile(stringResource(R.string.stat_best), "#${stats.best.position}", stats.best.year.toString())
        StatTile(stringResource(R.string.stat_lowest), "#${stats.worst.position}", stats.worst.year.toString())
        StatTile(stringResource(R.string.stat_editions), "${stats.editions}/${stats.totalEditions}", stringResource(R.string.stat_since, stats.firstYear))
        StatTile(stringResource(R.string.stat_average), "#${stats.average}", null)
        stats.biggestRise?.let { (year, n) -> StatTile(stringResource(R.string.stat_biggest_rise), "▲$n", year.toString()) }
        stats.biggestFall?.let { (year, n) -> StatTile(stringResource(R.string.stat_biggest_fall), "▼$n", year.toString()) }
        if (stats.currentStreak > 1) StatTile(stringResource(R.string.stat_streak), stats.currentStreak.toString(), stringResource(R.string.stat_streak_unit))
    }
}

@Composable
private fun StatTile(label: String, value: String, caption: String?) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = Modifier.widthIn(min = 104.dp),
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium)
            Text(value, style = MaterialTheme.typography.headlineSmall.tabular(), fontWeight = FontWeight.Black)
            if (caption != null) Text(caption, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun ListenButtons(artist: String, title: String) {
    val context = LocalContext.current
    val query = Uri.encode("$artist $title")
    fun open(url: String) = context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        FilledTonalButton(onClick = { open("https://music.youtube.com/search?q=$query") }, modifier = Modifier.weight(1f)) {
            AppIcon(R.drawable.ic_headphones, null, Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            Text(stringResource(R.string.listen_ytm))
        }
        OutlinedButton(onClick = { open("https://open.spotify.com/search/$query") }, modifier = Modifier.weight(1f)) {
            AppIcon(R.drawable.ic_open_in_new, null, Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            Text(stringResource(R.string.listen_spotify))
        }
    }
}
