package nl.agroqirax.top2000.ui.song

import androidx.compose.ui.res.pluralStringResource
import nl.agroqirax.top2000.ui.components.bottomWithOverlay
import android.content.Intent
import nl.agroqirax.top2000.startOrSay
import androidx.compose.animation.animateContentSize
import androidx.annotation.DrawableRes
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import nl.agroqirax.top2000.ui.components.dpadScroll
import nl.agroqirax.top2000.ui.components.tvScrollThrough
import nl.agroqirax.top2000.ui.components.tvFocusStop
import nl.agroqirax.top2000.ui.components.tvVerticalTrap
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ripple
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.sp
import nl.agroqirax.top2000.core.text.CreditArtist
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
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
import nl.agroqirax.top2000.ui.components.CoverSong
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
    val artists by vm.artists.collectAsStateWithLifecycle()
    val settings = LocalAppSettings.current
    val seed = if (settings.colorSource == ColorSource.SONG) rememberCoverSeed(state.track?.coverUrl) else null
    val preview = rememberPreviewPlayer()

    Top2000Theme(settings, seedOverride = seed) {
        Scaffold(
            // Beside the list on a TV: Down from the top bar goes into the song, not to the rail.
            modifier = Modifier.tvVerticalTrap(),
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
            val list = rememberLazyListState()
            LazyColumn(
                state = list,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = padding.bottomWithOverlay(24.dp)),
                verticalArrangement = Arrangement.spacedBy(ITEM_GAP),
                modifier = Modifier.padding(top = padding.calculateTopPadding()).fillMaxSize().dpadScroll(list),
            ) {
                item {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box {
                            CoverImage(track.coverUrl, 200.dp, corner = 40.dp, song = CoverSong(track.artist, track.title))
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
                        ArtistLinks(track.artist, artists, onOpenArtist)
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
 * The song's credit as written, with each artist in it a button of its own: "David Guetta & Sia"
 * opens David Guetta or Sia, "Suzan & Freek" (one artist) opens Suzan & Freek. A name is never
 * split over two lines, and its button is a pill around it, with the ripple and remote focus of
 * any other button.
 */
@Composable
private fun ArtistLinks(credit: String, artists: List<CreditArtist>, onOpenArtist: (String) -> Unit) {
    val parts = artists.ifEmpty { listOf(CreditArtist(credit, 0, credit.length)) }
    val colors = MaterialTheme.colorScheme
    val text = remember(credit, parts, colors.primary) {
        buildAnnotatedString {
            var from = 0
            for (part in parts) {
                append(credit.substring(from, part.start))
                // Non-breaking spaces (same length) keep a name on one line.
                withStyle(SpanStyle(color = colors.primary)) { append(part.name.replace(' ', '\u00A0')) }
                from = part.end
            }
            append(credit.substring(from))
        }
    }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val density = LocalDensity.current
    Box(Modifier.padding(horizontal = 12.dp, vertical = ARTIST_PAD_V)) {
        Text(
            text,
            // Lines as tall as the buttons on them, so buttons on consecutive lines don't overlap.
            style = MaterialTheme.typography.titleMedium.copy(lineHeight = 32.sp),
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
            onTextLayout = { layout = it },
        )
        layout?.let { l ->
            for (part in parts) {
                val box = l.getPathForRange(part.start, part.end).getBounds()
                if (box.isEmpty) continue
                val line = l.getLineForOffset(part.start)
                val padH = with(density) { ARTIST_PAD_H.roundToPx() }
                val top = l.getLineTop(line).toInt()
                val bottom = l.getLineBottom(line).toInt()
                Box(
                    Modifier
                        .offset { IntOffset(box.left.toInt() - padH, top) }
                        .size(with(density) { (box.width.toInt() + 2 * padH).toDp() }, with(density) { (bottom - top).toDp() })
                        .clip(ButtonDefaults.textShape)
                        .clickable(
                            interactionSource = null,
                            indication = ripple(color = colors.primary),
                            role = Role.Button,
                        ) { onOpenArtist(part.name) }
                        .semantics { contentDescription = part.name },
                )
            }
        }
    }
}

/** Room beside a name in its button: little, as ", " is all there is between two names. */
private val ARTIST_PAD_H = 4.dp

/** Above and below the lines (32 dp, as tall as their buttons): 40 dp in all, as a text button. */
private val ARTIST_PAD_V = 4.dp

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
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                modifier = Modifier.tvFocusStop(CardDefaults.shape),
            ) {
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
            // Focused on a TV, tinted from the line above to its own, square: with the list's gap
            // above it, the space is all below the year so the year sits in the middle. Inset from
            // the sides, so the year and position aren't against the tint's edges.
            Column(Modifier.tvFocusStop(RectangleShape, reachUp = ITEM_GAP)) {
                Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = ITEM_GAP), verticalAlignment = Alignment.CenterVertically) {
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

/** The space between the song page's items (in both lists that show [songBody]). */
private val ITEM_GAP = 16.dp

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
    val list = rememberLazyListState()
    LazyColumn(
        state = list,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(ITEM_GAP),
        modifier = modifier.fillMaxSize().dpadScroll(list),
    ) {
        songBody(state)
    }
}

@Composable
private fun ThisEditionCard(state: SongState) {
    val year = state.latestYear ?: return
    val latest = state.latest
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        modifier = Modifier.tvFocusStop(CardDefaults.shape),
    ) {
        Row(Modifier.padding(16.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.song_in_edition, year), style = MaterialTheme.typography.labelLarge)
                if (latest == null) {
                    Text(stringResource(R.string.song_not_in_edition), style = MaterialTheme.typography.titleMedium)
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        latest.plannedTime?.let {
                            Text(stringResource(R.string.song_planned_at, TimeFormat.dayTime(it)), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f, fill = false))
                        }
                        DeltaChip(latest.position, state.previousOfLatest, state.previousOfLatest == null && state.history.size > 1)
                    }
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
            tile { StatTile(stringResource(R.string.stat_biggest_rise), "▲$n", year.toString(), it, movement.riseContainer, movement.onRiseContainer) }
        }
        stats.biggestFall?.let { (year, n) ->
            tile { StatTile(stringResource(R.string.stat_biggest_fall), "▼$n", year.toString(), it, movement.fallContainer, movement.onFallContainer) }
        }
        if (stats.currentStreak > 1) {
            tile { StatTile(stringResource(R.string.stat_streak), stats.currentStreak.toString(), stringResource(R.string.stat_streak_unit), modifier = it) }
        }
    }
}

/** A place to listen to the song: [direct] when NPO's song page links to it, else a [search] there. */
private class ListenService(val name: String, @DrawableRes val icon: Int, val tint: Color?, val direct: String?, val search: String)

/**
 * Open the song elsewhere: a scrollable row of chips, one per service, with the services NPO
 * links to directly (YouTube id, Spotify URL) first. The others open a search in that service.
 */
@Composable
private fun ListenButtons(artist: String, title: String, details: TrackDetailsEntity?) {
    val context = LocalContext.current
    val query = Uri.encode("$artist $title")
    fun open(url: String) = context.startOrSay(Intent(Intent.ACTION_VIEW, url.toUri()))
    val youtubeId = details?.youtubeId
    // TIDAL's logo is black or white in its brand colours, so: the chip's text colour (not the
    // icon colour, which is the theme's primary and makes it look like one of the app's own icons).
    val tidalTint = MaterialTheme.colorScheme.onSurface
    val services = listOf(
        ListenService("YouTube Music", R.drawable.ic_logo_youtube_music, YOUTUBE_RED, youtubeId?.let { "https://music.youtube.com/watch?v=$it" }, "https://music.youtube.com/search?q=$query"),
        ListenService("Spotify", R.drawable.ic_logo_spotify, SPOTIFY_GREEN, details?.spotifyUrl, "https://open.spotify.com/search/$query"),
        ListenService("YouTube", R.drawable.ic_logo_youtube, YOUTUBE_RED, youtubeId?.let { "https://www.youtube.com/watch?v=$it" }, "https://www.youtube.com/results?search_query=$query"),
        ListenService("Apple Music", R.drawable.ic_logo_apple_music, APPLE_MUSIC_RED, null, "https://music.apple.com/search?term=$query"),
        ListenService("Deezer", R.drawable.ic_logo_deezer, DEEZER_PURPLE, null, "https://www.deezer.com/search/$query"),
        ListenService("Tidal", R.drawable.ic_logo_tidal, tidalTint, null, "https://listen.tidal.com/search?q=$query"),
    ).sortedByDescending { it.direct != null } // stable: keeps this order within each group
    val inset = 16.dp
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(horizontal = inset),
        // Scrolls under the screen's side padding, edge to edge, while the first chip lines up with the content.
        modifier = Modifier.layout { measurable, constraints ->
            val bleed = inset.roundToPx()
            val wide = constraints.copy(minWidth = constraints.maxWidth + 2 * bleed, maxWidth = constraints.maxWidth + 2 * bleed)
            val row = measurable.measure(wide)
            layout(constraints.maxWidth, row.height) { row.place(-bleed, 0) }
        },
    ) {
        items(services, key = { it.name }) { service ->
            AssistChip(
                onClick = { open(service.direct ?: service.search) },
                label = { Text(service.name) },
                leadingIcon = {
                    Icon(
                        painterResource(service.icon),
                        null,
                        Modifier.size(AssistChipDefaults.IconSize),
                        tint = service.tint ?: LocalContentColor.current,
                    )
                },
            )
        }
    }
}

private val YOUTUBE_RED = Color(0xFFFF0000)
private val SPOTIFY_GREEN = Color(0xFF1DB954)
private val APPLE_MUSIC_RED = Color(0xFFFA243C)
private val DEEZER_PURPLE = Color(0xFFA238FF)

/** NPO's background story for the song (Dutch only), collapsed to a few lines when it's longer. */
@Composable
private fun SummaryCard(summary: String) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    // Whether the collapsed text is cut off; only then is there more to read.
    var truncated by remember(summary) { mutableStateOf(false) }
    Card(
        onClick = { expanded = !expanded },
        enabled = expanded || truncated,
        // On a TV: the remote stops on it even when there's nothing more to read (then it can't be
        // pressed, so it's a plain stop), and scrolls through it when it's open and taller than the screen.
        modifier = Modifier.tvScrollThrough().then(if (expanded || truncated) Modifier else Modifier.tvFocusStop(CardDefaults.shape)),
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
