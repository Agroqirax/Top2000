package nl.agroqirax.top2000.ui.song

import android.content.Intent
import android.net.Uri
import androidx.annotation.DrawableRes
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import nl.agroqirax.top2000.R
import nl.agroqirax.top2000.container
import nl.agroqirax.top2000.core.text.CreditArtist
import nl.agroqirax.top2000.data.db.TrackDetailsEntity
import nl.agroqirax.top2000.data.db.TrackEntity
import nl.agroqirax.top2000.data.prefs.ColorSource
import nl.agroqirax.top2000.startOrSay
import nl.agroqirax.top2000.ui.components.AppIcon
import nl.agroqirax.top2000.ui.components.CoverPage
import nl.agroqirax.top2000.ui.components.CoverSong
import nl.agroqirax.top2000.ui.components.DeltaChip
import nl.agroqirax.top2000.ui.components.PageCover
import nl.agroqirax.top2000.ui.components.PositionNumber
import nl.agroqirax.top2000.ui.components.PageSectionTitle
import nl.agroqirax.top2000.ui.components.Stat
import nl.agroqirax.top2000.ui.components.StatRow
import nl.agroqirax.top2000.ui.components.TimeFormat
import nl.agroqirax.top2000.ui.components.rememberCoverPageState
import nl.agroqirax.top2000.ui.components.tabular
import nl.agroqirax.top2000.ui.theme.LocalAppSettings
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
        val track = state.track
        val page = rememberCoverPageState()
        val scope = rememberCoroutineScope()
        CoverPage(
            title = track?.title.orEmpty(),
            cover = track?.let { PageCover(it.coverUrl, CoverSong(it.artist, it.title)) },
            onBack = onBack,
            actions = { container ->
                IconButton(onClick = onCompare, colors = IconButtonDefaults.iconButtonColors(containerColor = container)) {
                    AppIcon(R.drawable.ic_compare, stringResource(R.string.compare_title))
                }
                IconToggleButton(
                    checked = state.isFavorite,
                    onCheckedChange = { vm.toggleFavorite() },
                    colors = IconButtonDefaults.iconToggleButtonColors(containerColor = container, checkedContainerColor = container),
                ) {
                    AppIcon(
                        if (state.isFavorite) R.drawable.ic_favorite_filled else R.drawable.ic_favorite,
                        stringResource(if (state.isFavorite) R.string.action_unfavorite else R.string.action_favorite),
                    )
                }
            },
            header = if (track == null) null else ({ title -> SongHeader(state, track, artists, preview, onOpenArtist, title) }),
            state = page,
        ) {
            songBody(state, onCollapseStory = { collapse ->
                scope.launch {
                    page.revealTop(STORY_KEY)
                    collapse()
                }
            })
        }
    }
}

@Composable
private fun SongHeader(
    state: SongState,
    track: TrackEntity,
    artists: List<CreditArtist>,
    preview: PreviewPlayer,
    onOpenArtist: (String) -> Unit,
    titleModifier: Modifier,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(track.title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, modifier = titleModifier)
            ArtistLinks(track.artist, track.releaseYear, artists, onOpenArtist)
        }
        track.previewUrl?.let { PreviewButton(preview, it) }
    }
    ThisEdition(state)
}

/** The position in the latest edition, as the biggest thing on the page. */
@Composable
private fun ThisEdition(state: SongState) {
    val year = state.latestYear ?: return
    val latest = state.latest
    if (latest == null) {
        Text(
            stringResource(R.string.widget_not_in_list, year),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 8.dp),
        )
        return
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("#${latest.position}", style = MaterialTheme.typography.displayMedium.tabular(), fontWeight = FontWeight.Black, maxLines = 1)
        DeltaChip(latest.position, state.previousOfLatest, state.previousOfLatest == null && state.history.size > 1)
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.song_in_edition, year), style = MaterialTheme.typography.labelLarge)
            latest.plannedTime?.let {
                Text(TimeFormat.dayTime(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/**
 * The song's credit as written, with each artist in it a button of its own: "David Guetta & Sia"
 * opens David Guetta or Sia, "Suzan & Freek" (one artist) opens Suzan & Freek. A name is never
 * split over two lines, and its button is a pill around it, with the ripple and remote focus of
 * any other button. The release [year] follows the names.
 */
@Composable
private fun ArtistLinks(credit: String, year: Int?, artists: List<CreditArtist>, onOpenArtist: (String) -> Unit) {
    val parts = artists.ifEmpty { listOf(CreditArtist(credit, 0, credit.length)) }
    val colors = MaterialTheme.colorScheme
    val text = remember(credit, year, parts, colors.primary) {
        buildAnnotatedString {
            var from = 0
            for (part in parts) {
                append(credit.substring(from, part.start))
                // Non-breaking spaces (same length) keep a name on one line.
                withStyle(SpanStyle(color = colors.primary)) { append(part.name.replace(' ', '\u00A0')) }
                from = part.end
            }
            append(credit.substring(from))
            if (year != null) append(" ·\u00A0$year")
        }
    }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val density = LocalDensity.current
    Box(Modifier.padding(vertical = ARTIST_PAD_V)) {
        Text(
            text,
            // Lines as tall as the buttons on them, so buttons on consecutive lines don't overlap.
            style = MaterialTheme.typography.titleMedium.copy(lineHeight = 32.sp),
            color = colors.onSurfaceVariant,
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

private const val STORY_KEY = "story"

/** Everything on the song page below its header. [onCollapseStory] gets what collapses the story. */
private fun LazyListScope.songBody(state: SongState, onCollapseStory: (() -> Unit) -> Unit) {
    val track = state.track ?: return
    item { ListenButtons(track.artist, track.title, state.details) }
    // Of a single edition they'd all be the same number.
    state.stats?.takeIf { it.editions > 1 }?.let { stats -> item { Stats(stats, Modifier.padding(horizontal = SIDE)) } }
    if (state.history.isNotEmpty()) {
        item {
            Column(Modifier.padding(start = SIDE, end = SIDE, top = 8.dp)) {
                PageSectionTitle(stringResource(R.string.song_history))
                Spacer(Modifier.height(8.dp))
                RankChart(state.history, state.years)
            }
        }
    }
    state.details?.summary?.let { summary ->
        item(key = STORY_KEY) { StoryCard(summary, onCollapseStory, Modifier.padding(horizontal = SIDE)) }
    }
    if (state.history.isNotEmpty()) {
        item { PageSectionTitle(stringResource(R.string.song_per_edition), Modifier.padding(start = SIDE, end = SIDE, top = 8.dp)) }
        val byYear = state.history.associateBy { it.year }
        items(state.history.asReversed(), key = { it.year }) { point ->
            val prevYear = state.years.lastOrNull { it < point.year }
            val prev = prevYear?.let(byYear::get)?.position
            val reentry = prev == null && state.history.any { it.year < point.year }
            Column(Modifier.padding(horizontal = SIDE)) {
                Row(Modifier.fillMaxWidth().padding(bottom = ITEM_GAP), verticalAlignment = Alignment.CenterVertically) {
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

/** The space between the song page's items. */
private val ITEM_GAP = 16.dp

/** Beside the page's content; the header and the row of links go edge to edge. */
private val SIDE = 16.dp

/** Always the same six in the same places, so each is found without reading the others. */
@Composable
private fun Stats(stats: SongStats, modifier: Modifier = Modifier) {
    val none = "–"
    Column(modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        StatRow(
            listOf(
                Stat("#${stats.best.position}", stringResource(R.string.stat_best), stats.best.year.toString()),
                Stat("#${stats.average}", stringResource(R.string.stat_average)),
                Stat("#${stats.worst.position}", stringResource(R.string.stat_lowest), stats.worst.year.toString()),
            ),
        )
        StatRow(
            listOf(
                Stat(
                    "${stats.editions}/${stats.totalEditions}",
                    stringResource(R.string.stat_editions),
                    if (stats.currentStreak in 2..<stats.editions) {
                        stringResource(R.string.stat_streak, stats.currentStreak)
                    } else {
                        stringResource(R.string.stat_since, stats.firstYear)
                    },
                ),
                Stat(stats.biggestRise?.let { "▲${it.second}" } ?: none, stringResource(R.string.stat_biggest_rise), stats.biggestRise?.first?.toString()),
                Stat(stats.biggestFall?.let { "▼${it.second}" } ?: none, stringResource(R.string.stat_biggest_fall), stats.biggestFall?.first?.toString()),
            ),
        )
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
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(horizontal = SIDE),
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

/** Lines of a story shown at first, and how many more there must be before the rest is hidden. */
private const val STORY_LINES = 4
private const val MIN_HIDDEN_LINES = 3

/**
 * NPO's background story for the song (Dutch only). A long one starts collapsed to a few lines;
 * one that's only a little longer than that shows whole, as the button would take as much room.
 * [onCollapse] gets what collapses it, to first scroll back to its start.
 */
@Composable
private fun StoryCard(summary: String, onCollapse: (() -> Unit) -> Unit, modifier: Modifier = Modifier) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val style = MaterialTheme.typography.bodyMedium
    val measurer = rememberTextMeasurer()
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = CardDefaults.shape,
        modifier = modifier.fillMaxWidth(),
    ) {
        BoxWithConstraints {
            val textWidth = constraints.maxWidth - with(LocalDensity.current) { STORY_PADDING.roundToPx() * 2 }
            val lines = remember(summary, style, textWidth, measurer) {
                measurer.measure(summary, style, constraints = Constraints(maxWidth = textWidth.coerceAtLeast(0))).lineCount
            }
            val long = lines >= STORY_LINES + MIN_HIDDEN_LINES
            Column(
                Modifier
                    .fillMaxWidth()
                    .then(if (long) Modifier.clickable(role = Role.Button) { if (expanded) { onCollapse { expanded = false } } else { expanded = true } } else Modifier)
                    .padding(STORY_PADDING)
                    .animateContentSize(),
            ) {
                PageSectionTitle(stringResource(R.string.song_story))
                Text(
                    stringResource(R.string.song_story_source),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    summary,
                    style = style,
                    maxLines = if (long && !expanded) STORY_LINES else Int.MAX_VALUE,
                    overflow = TextOverflow.Ellipsis,
                )
                if (long) {
                    Text(
                        stringResource(if (expanded) R.string.action_read_less else R.string.action_read_more),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        }
    }
}

private val STORY_PADDING = 16.dp
