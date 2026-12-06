package nl.agroqirax.top2000.ui.song

import androidx.compose.ui.res.pluralStringResource
import nl.agroqirax.top2000.ui.components.bottomWithOverlay
import android.content.Intent
import android.content.ActivityNotFoundException
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.core.net.toUri
import nl.agroqirax.top2000.data.db.TrackDetailsEntity
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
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
import androidx.compose.material3.TextButton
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
import nl.agroqirax.top2000.container
import nl.agroqirax.top2000.data.prefs.ColorSource
import nl.agroqirax.top2000.ui.components.AppIcon
import nl.agroqirax.top2000.ui.components.CoverImage
import nl.agroqirax.top2000.ui.components.DeltaChip
import nl.agroqirax.top2000.ui.components.PositionNumber
import nl.agroqirax.top2000.ui.components.StatTile
import nl.agroqirax.top2000.ui.components.TileGrid
import nl.agroqirax.top2000.ui.components.TimeFormat
import nl.agroqirax.top2000.ui.theme.LocalAppSettings
import nl.agroqirax.top2000.ui.theme.LocalMovementColors
import nl.agroqirax.top2000.ui.theme.Top2000Theme
import nl.agroqirax.top2000.ui.theme.rememberCoverSeed

@Composable
fun SongScreen(
    trackId: String,
    onBack: (() -> Unit)?,
    onOpenArtist: (String) -> Unit,
    onCompare: () -> Unit,
) {
    val context = LocalContext.current
    val vm: SongViewModel = viewModel(key = trackId) { SongViewModel(context.container, trackId) }
    val state by vm.state.collectAsStateWithLifecycle()
    val settings = LocalAppSettings.current
    val seed = if (settings.colorSource == ColorSource.SONG) rememberCoverSeed(state.track?.coverUrl) else null
    val preview = rememberPreviewPlayer()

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
                        IconButton(onClick = onCompare) { AppIcon(R.drawable.ic_compare, stringResource(R.string.compare_title)) }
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
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding(), bottom = padding.bottomWithOverlay(24.dp)),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                item {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box {
                            CoverImage(track.coverUrl, 200.dp, corner = 40.dp)
                            track.previewUrl?.let { url ->
                                PreviewButton(preview, url, Modifier.align(Alignment.BottomEnd).padding(6.dp))
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                        Text(
                            track.title,
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                        )
                        TextButton(onClick = { onOpenArtist(track.artist) }) {
                            Text(
                                track.artist,
                                style = MaterialTheme.typography.titleMedium,
                                textAlign = TextAlign.Center,
                            )
                            AppIcon(R.drawable.ic_person, null, Modifier.padding(start = 6.dp).size(18.dp))
                        }
                        track.releaseYear?.let { year ->
                            Text(
                                stringResource(R.string.song_released, year),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                songBody(state)
            }
        }
    }
}

/**
 * Everything on the song page below its header (cover, title, artist, release year): what the
 * player's About tab shows, since the player already shows that header.
 */
internal fun LazyListScope.songBody(state: SongState) {
    val track = state.track ?: return
    item { ThisEditionCard(state) }
    item { ListenButtons(track.artist, track.title, state.details) }
    state.details?.summary?.let { summary -> item { SummaryCard(summary) } }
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

/** The song page without its header, for the player's About tab. */
@Composable
fun SongAbout(trackId: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    // Its own store, cleared when the song changes: the player is open for hours and would
    // otherwise keep one view model per song that played.
    val owner = remember(trackId) {
        object : ViewModelStoreOwner {
            override val viewModelStore = ViewModelStore()
        }
    }
    DisposableEffect(owner) { onDispose { owner.viewModelStore.clear() } }
    val vm: SongViewModel = viewModel(viewModelStoreOwner = owner) { SongViewModel(context.container, trackId) }
    val state by vm.state.collectAsStateWithLifecycle()
    if (state.track == null) return
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = modifier.fillMaxSize(),
    ) {
        songBody(state)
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

@Composable
private fun StatsTiles(stats: SongStats) {
    val movement = LocalMovementColors.current
    TileGrid {
        tile { StatTile(stringResource(R.string.stat_best), "#${stats.best.position}", stats.best.year.toString(), modifier = it) }
        tile { StatTile(stringResource(R.string.stat_lowest), "#${stats.worst.position}", stats.worst.year.toString(), modifier = it) }
        tile {
            StatTile(stringResource(R.string.stat_editions), "${stats.editions}/${stats.totalEditions}", stringResource(R.string.stat_since, stats.firstYear), modifier = it)
        }
        tile {
            StatTile(
                stringResource(R.string.stat_average),
                "#${stats.average}",
                pluralStringResource(R.plurals.stat_average_editions, stats.editions, stats.editions),
                modifier = it,
            )
        }
        stats.biggestRise?.let { (year, n) ->
            tile { StatTile(stringResource(R.string.stat_biggest_rise), "▲$n", year.toString(), movement.riseContainer, movement.onRiseContainer, it) }
        }
        stats.biggestFall?.let { (year, n) ->
            tile { StatTile(stringResource(R.string.stat_biggest_fall), "▼$n", year.toString(), movement.fallContainer, movement.onFallContainer, it) }
        }
        if (stats.currentStreak > 1) {
            tile { StatTile(stringResource(R.string.stat_streak), stats.currentStreak.toString(), stringResource(R.string.stat_streak_unit), modifier = it) }
        }
    }
}

/**
 * Open the song elsewhere: direct links when the NPO song page has them (YouTube id, Spotify
 * URL), otherwise a search in that app. Other services sit in an overflow menu.
 */
@Composable
private fun ListenButtons(artist: String, title: String, details: TrackDetailsEntity?) {
    val context = LocalContext.current
    val query = Uri.encode("$artist $title")
    fun open(url: String) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
        } catch (_: ActivityNotFoundException) {
            // No browser at all; nothing sensible to fall back to.
        }
    }
    var more by remember { mutableStateOf(false) }
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        FilledTonalButton(
            onClick = {
                open(details?.youtubeId?.let { "https://music.youtube.com/watch?v=$it" } ?: "https://music.youtube.com/search?q=$query")
            },
            modifier = Modifier.weight(1f),
        ) {
            AppIcon(R.drawable.ic_headphones, null, Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            Text(stringResource(R.string.listen_ytm), maxLines = 1)
        }
        OutlinedButton(
            onClick = { open(details?.spotifyUrl ?: "https://open.spotify.com/search/$query") },
            modifier = Modifier.weight(1f),
        ) {
            AppIcon(R.drawable.ic_open_in_new, null, Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            Text(stringResource(R.string.listen_spotify), maxLines = 1)
        }
        Box {
            IconButton(onClick = { more = true }) { AppIcon(R.drawable.ic_more_vert, stringResource(R.string.listen_more)) }
            DropdownMenu(expanded = more, onDismissRequest = { more = false }) {
                listOf(
                    "YouTube" to (details?.youtubeId?.let { "https://www.youtube.com/watch?v=$it" } ?: "https://www.youtube.com/results?search_query=$query"),
                    "Apple Music" to "https://music.apple.com/search?term=$query",
                    "Deezer" to "https://www.deezer.com/search/$query",
                    "Tidal" to "https://listen.tidal.com/search?q=$query",
                ).forEach { (name, url) ->
                    DropdownMenuItem(text = { Text(name) }, onClick = { more = false; open(url) })
                }
            }
        }
    }
}

/** NPO's background story for the song (Dutch only), collapsed to a few lines when it's longer. */
@Composable
private fun SummaryCard(summary: String) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    // Whether the collapsed text is cut off; only then is there more to read.
    var truncated by remember(summary) { mutableStateOf(false) }
    Card(
        onClick = { expanded = !expanded },
        enabled = expanded || truncated,
        // Not tappable when it all fits, but it shouldn't look disabled.
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
            disabledContentColor = MaterialTheme.colorScheme.onSurface,
        ),
    ) {
        Column(Modifier.padding(16.dp).animateContentSize()) {
            Text(stringResource(R.string.song_story), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.song_story_source),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                summary,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = if (expanded) Int.MAX_VALUE else 4,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { if (!expanded) truncated = it.hasVisualOverflow },
            )
            if (!expanded && truncated) {
                Text(
                    stringResource(R.string.action_read_more),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}
