package nl.agroqirax.top2000.ui.player

import androidx.compose.foundation.layout.size
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.withFrameMillis
import nl.agroqirax.top2000.ui.components.ReturnWhenLeftAlone
import nl.agroqirax.top2000.ui.components.isTv
import kotlin.math.roundToInt
import androidx.compose.material3.InputChip
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import nl.agroqirax.top2000.R
import nl.agroqirax.top2000.core.lyrics.Lyrics
import nl.agroqirax.top2000.ui.components.AppIcon
import nl.agroqirax.top2000.ui.components.FloatingPill
import nl.agroqirax.top2000.ui.components.OnUserScroll
import nl.agroqirax.top2000.ui.components.SelfScroll
import nl.agroqirax.top2000.ui.newyear.NewYearPanel
import nl.agroqirax.top2000.ui.newyear.rememberNewYearStage
import kotlin.math.abs
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.text.TextStyle
import nl.agroqirax.top2000.core.lyrics.LyricLine
import kotlin.math.PI
import kotlin.math.sin

/**
 * Lyrics for the song on air, without a header: the Live page's card, the full-screen lyrics and
 * living-room mode put it in their own frame. While the stream or the visual radio plays the lines
 * follow along (see [LyricsViewModel]); tapping the line being sung fine-tunes the timing.
 *
 * Unsynced lyrics glide by at an even pace when the song's length is known (see [drift]).
 *
 * [livingRoom]: large type, read from across the room. Touch can scroll it (it comes back by
 * itself), a remote can't; its lines can be tapped but never take focus (the remote stays on the
 * controls).
 *
 * [preview]: a glimpse for the Live page's card. It follows along but can't be scrolled or tapped
 * itself, so the page scrolls and the card gets the taps.
 *
 * Once #1 is over on New Year's Eve, the countdown to midnight takes its place (see [NewYearPanel]).
 */
@Composable
fun LyricsContent(
    vm: LyricsViewModel,
    modifier: Modifier = Modifier,
    livingRoom: Boolean = false,
    preview: Boolean = false,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val lyrics = state.lyrics
    val newYear by rememberNewYearStage()
    newYear?.let {
        NewYearPanel(it, livingRoom, modifier)
        return
    }

    Column(modifier) {
        if (!livingRoom && !preview && lyrics != null) SyncStatus(state, lyrics, vm)
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            when {
                state.loading -> LoadingIndicator()
                lyrics == null -> Text(
                    stringResource(if (state.failed) R.string.lyrics_failed else R.string.lyrics_none),
                    style = if (livingRoom) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(32.dp),
                )
                else -> Lines(lyrics, state, livingRoom, preview, onTap = { vm.syncTo(it) })
            }
        }
        if (lyrics != null) Credit(if (livingRoom) PaddingValues(top = 4.dp) else PaddingValues(horizontal = 24.dp, vertical = 8.dp), focusable = !livingRoom && !preview)
    }
}

/** Says when the lyrics can't follow along at all, and offers to undo a learned timing offset. */
@Composable
private fun SyncStatus(state: LyricsUiState, lyrics: Lyrics, vm: LyricsViewModel) {
    val unsynced = !lyrics.synced
    val drifting = state.drifts(lyrics)
    val offset = state.sync == LyricsSync.NPO && abs(state.offsetMs) >= 100
    if (!unsynced && !offset) return
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            when {
                drifting -> stringResource(R.string.lyrics_unsynced_drift)
                unsynced -> stringResource(R.string.lyrics_unsynced)
                else -> ""
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        if (offset) {
            InputChip(
                selected = false,
                onClick = { vm.resetOffset() },
                label = { Text(String.format(LocalLocale.current.platformLocale, "%+.1f s", state.offsetMs / 1000.0)) },
                trailingIcon = { AppIcon(R.drawable.ic_close, stringResource(R.string.lyrics_reset_offset)) },
            )
        }
    }
}

/**
 * Unsynced lyrics can still move along: with the song's start and length known they glide by at an
 * even pace (see [DRIFT_START]). Only roughly where the singing is, so no line is highlighted.
 */
private fun LyricsUiState.drifts(lyrics: Lyrics) = !lyrics.synced && anchorMillis != null && (durationMs ?: 0) > 0 && lyrics.lines.size > 1

@Composable
private fun Lines(lyrics: Lyrics, state: LyricsUiState, livingRoom: Boolean, preview: Boolean, onTap: (Long) -> Unit) {
    val listState = rememberLazyListState()
    val following = state.anchorMillis != null && lyrics.synced
    val drifting = state.drifts(lyrics)
    // Ticks only while following along; the index changes a few times per minute.
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(following) {
        while (following) {
            nowMillis = System.currentTimeMillis()
            delay(100)
        }
    }
    val current by remember(lyrics, state) { derivedStateOf { state.positionAt(nowMillis)?.let(lyrics::lineAt) ?: -1 } }

    // Follow the current line unless the user is reading elsewhere. A chip brings it back; in
    // living-room mode it comes back by itself once left alone (and only touch can scroll it there:
    // the remote stays on the controls).
    var autoScroll by remember { mutableStateOf(true) }
    val self = remember { SelfScroll() }
    OnUserScroll(listState, self) { autoScroll = false }
    if (livingRoom) ReturnWhenLeftAlone(listState, away = !autoScroll) { autoScroll = true }
    val scrollable = !preview && (!livingRoom || !isTv())
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // The current line sits a third of the way down, with what's coming below it. Scrolling to
        // an item puts it just below the top padding, so the offset makes up the rest of the third.
        // Below the lines there's room for the last ones to come up that far too.
        val fade = if (livingRoom) maxHeight * LIVING_ROOM_FADE else if (preview) PREVIEW_FADE else FADE
        val topPadding = if (livingRoom) maxHeight / 3 else fade
        val bottomPadding = maxHeight * 2 / 3
        val toThird = with(LocalDensity.current) { (maxHeight / 3 - topPadding).roundToPx() }
        LaunchedEffect(current, autoScroll, toThird) {
            if (autoScroll && current >= 0) self.run { listState.animateScrollToItem(current, scrollOffset = -toThird) }
        }
        if (drifting) {
            LaunchedEffect(lyrics, state.anchorMillis, state.offsetMs, state.durationMs, autoScroll, toThird) {
                if (autoScroll) drift(listState, self, lyrics, state, toThird)
            }
        }
        LazyColumn(
            state = listState,
            contentPadding = if (livingRoom) {
                PaddingValues(top = topPadding, bottom = bottomPadding)
            } else {
                PaddingValues(start = 24.dp, end = 24.dp, top = topPadding, bottom = bottomPadding)
            },
            verticalArrangement = Arrangement.spacedBy(if (livingRoom) 10.dp else 14.dp),
            userScrollEnabled = scrollable,
            modifier = Modifier.fillMaxSize().fadingEdges(fade),
        ) {
            itemsIndexed(lyrics.lines) { i, line ->
                val scheme = MaterialTheme.colorScheme
                val color by animateColorAsState(
                    when {
                        current < 0 -> scheme.onSurface
                        i == current -> if (livingRoom) scheme.primary else scheme.onSurface
                        i < current -> scheme.onSurfaceVariant.copy(alpha = 0.45f)
                        else -> scheme.onSurfaceVariant
                    },
                    animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
                    label = "lyricColor",
                )
                // Every line is laid out at the current line's size and weight, the others drawn
                // smaller: growing the line by changing its font made it wrap differently and
                // shifted the whole list mid-scroll. Scaling only changes how it's drawn.
                val scale by animateFloatAsState(
                    if (i == current) 1f else if (livingRoom) LIVING_ROOM_REST_SCALE else REST_SCALE,
                    animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                    label = "lyricScale",
                )
                val start = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 0f else 1f
                val style = if (livingRoom) MaterialTheme.typography.displaySmall else MaterialTheme.typography.headlineSmall
                val lineModifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = TransformOrigin(start, 0.5f)
                    }
                    .then(
                        if (preview) {
                            Modifier
                        } else {
                            Modifier
                                .focusProperties { canFocus = !livingRoom }
                                .clickable(enabled = lyrics.synced && state.playing) {
                                    onTap(line.startMs)
                                    autoScroll = true
                                }
                        },
                    )
                when {
                    line.text.isNotBlank() -> Text(line.text, style = style, fontWeight = FontWeight.Bold, color = color, modifier = lineModifier)
                    // Unsynced lyrics: an empty line is only a break between verses, as on paper.
                    !lyrics.synced -> Spacer(Modifier.height(VERSE_GAP))
                    else -> PauseDots(line, state, active = i == current && following, done = i < current, color, style, lineModifier)
                }
            }
        }
        if (!livingRoom && !preview && !autoScroll && (following || drifting)) {
            FloatingPill(
                R.drawable.ic_my_location,
                stringResource(R.string.lyrics_follow),
                { autoScroll = true },
                Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
            )
        }
    }
}

/**
 * An instrumental break in synced lyrics: three dots that light up one by one as it goes on, and
 * pulse one after the other while it's the line being "sung". [active]: it's the current line and the lyrics follow
 * along; [done]: the break is over. Animates on each frame only while active (drawn, not composed).
 */
@Composable
private fun PauseDots(line: LyricLine, state: LyricsUiState, active: Boolean, done: Boolean, color: Color, style: TextStyle, modifier: Modifier) {
    var progress by remember { mutableFloatStateOf(0f) }
    // Where the pulse is, in cycles; null when the dots stand still.
    var pulse by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(active, line, state) {
        pulse = null
        if (!active) return@LaunchedEffect
        val end = line.endMs
        while (true) {
            val position = state.positionAt(System.currentTimeMillis()) ?: break
            // The last line has no end: then the dots only pulse.
            progress = if (end != null && end > line.startMs) ((position - line.startMs).toFloat() / (end - line.startMs)).coerceIn(0f, 1f) else 0f
            val frame = withFrameMillis { it }
            pulse = (frame % PAUSE_PULSE_MS).toFloat() / PAUSE_PULSE_MS
        }
    }
    val density = LocalDensity.current
    val height = with(density) { style.lineHeight.toDp() }
    val diameter = with(density) { style.fontSize.toDp() } * PAUSE_DOT_SIZE
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Canvas(modifier.height(height)) {
        val d = diameter.toPx()
        val gap = d * PAUSE_DOT_GAP
        val width = 3 * d + 2 * gap
        val left = if (rtl) size.width - width else 0f
        val shown = if (active) progress else if (done) 1f else 0f
        val cycle = pulse
        for (k in 0 until 3) {
            // Each dot lights up over its third of the break, and pulses a third of a cycle after
            // the one before it, so the pulse runs along them in reading order.
            val lit = (shown * 3 - k).coerceIn(0f, 1f)
            val grow = if (cycle == null) 1f else 1f + PAUSE_PULSE * sin(2 * PI * (cycle - k / 3f)).toFloat()
            val x = left + d / 2 + (if (rtl) 2 - k else k) * (d + gap)
            drawCircle(color.copy(alpha = color.alpha * (PAUSE_DIM + (1f - PAUSE_DIM) * lit)), radius = d / 2 * grow, center = Offset(x, size.height / 2))
        }
    }
}

/** Pause dots: diameter as a part of the font size, the space between them as a part of that. */
private const val PAUSE_DOT_SIZE = 0.4f
private const val PAUSE_DOT_GAP = 0.7f

/** Pause dots: how bright a dot that hasn't lit up yet is. */
private const val PAUSE_DIM = 0.3f

/** Pause dots: how much each grows and shrinks while pulsing, and how long one pulse takes. */
private const val PAUSE_PULSE = 0.2f
private const val PAUSE_PULSE_MS = 1500L

/** The space an empty line leaves between verses of unsynced lyrics (on top of the spacing between lines). */
private val VERSE_GAP = 8.dp

/**
 * Scrolls unsynced lyrics at an even pace through the song, for as long as it runs: the point
 * reached sits where the current line would, a third of the way down. Moves on each frame (none
 * are drawn in the background), but only lays the list out again when it's moved a pixel.
 */
private suspend fun drift(listState: LazyListState, self: SelfScroll, lyrics: Lyrics, state: LyricsUiState, toThird: Int) {
    val duration = state.durationMs ?: return
    val last = lyrics.lines.lastIndex
    var shown: Pair<Int, Int>? = null
    while (true) {
        val position = state.positionAt(System.currentTimeMillis()) ?: return
        val progress = ((position - duration * DRIFT_START) / (duration * (DRIFT_END - DRIFT_START))).toFloat().coerceIn(0f, 1f)
        val line = progress * last
        val index = line.toInt().coerceAtMost(last)
        val info = listState.layoutInfo
        val visible = info.visibleItemsInfo
        val height = visible.firstOrNull { it.index == index }?.size ?: visible.map { it.size }.average().takeIf { !it.isNaN() }?.toInt() ?: 0
        val target = index to ((line - index) * (height + info.mainAxisItemSpacing)).roundToInt() - toThird
        if (target != shown) {
            // The first move (a song joined halfway, or back from reading elsewhere) glides there.
            self.run { if (shown == null) listState.animateScrollToItem(target.first, target.second) else listState.scrollToItem(target.first, target.second) }
            shown = target
        }
        withFrameMillis { }
    }
}

/**
 * Where unsynced lyrics start and finish, as parts of the song's length: most songs have an intro
 * and an outro without singing, so the first lines don't scroll away while it hasn't started.
 */
private const val DRIFT_START = 0.05
private const val DRIFT_END = 0.95

/** How big the other lines are drawn next to the current one (as titleLarge was next to headlineSmall). */
private const val REST_SCALE = 0.9f

/** In living-room mode: the other lines stand back further, so the current one reads from across the room. */
private const val LIVING_ROOM_REST_SCALE = 0.8f

/** How far the lines fade out at the top and the bottom: no further than the top padding, so the first line isn't faded at rest. */
private val FADE = 48.dp

/** The same in the Live page's card, which is small. */
private val PREVIEW_FADE = 24.dp

/** In living-room mode: how much of the height fades out at the top and at the bottom (the current line sits at a third). */
private const val LIVING_ROOM_FADE = 0.2f

/** Fades the content out over [edge] at the top and the bottom, instead of cutting it off. */
private fun Modifier.fadingEdges(edge: Dp): Modifier = this
    // Offscreen, so the mask only takes away from the content and not from what's behind it.
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val fade = edge.toPx().coerceAtMost(size.height / 2)
        if (fade <= 0f) return@drawWithContent
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black), startY = 0f, endY = fade), size = Size(size.width, fade), blendMode = BlendMode.DstIn)
        drawRect(
            Brush.verticalGradient(listOf(Color.Black, Color.Transparent), startY = size.height - fade, endY = size.height),
            topLeft = Offset(0f, size.height - fade),
            size = Size(size.width, fade),
            blendMode = BlendMode.DstIn,
        )
    }

/**
 * Credit with a link to the source. In living-room mode and the Live page's card it's not
 * [focusable]: it can be tapped but the remote stays on the controls or the card (and a TV may
 * have no browser to open it in).
 */
@Composable
private fun Credit(padding: PaddingValues, focusable: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val uriHandler = LocalUriHandler.current
    // Focused (by a keyboard) it's filled in, so it can be seen where focus went.
    val link = TextLinkStyles(
        style = SpanStyle(color = scheme.primary),
        focusedStyle = SpanStyle(color = scheme.onPrimary, background = scheme.primary, textDecoration = TextDecoration.Underline),
    )
    val from = stringResource(R.string.lyrics_from)
    val text = buildAnnotatedString {
        append("$from ")
        // A link in the text takes focus by itself, so then the whole credit is the link.
        if (!focusable) {
            withStyle(link.style!!) { append("LRCLIB") }
        } else {
            withLink(LinkAnnotation.Url(LRCLIB_URL, link)) { append("LRCLIB") }
        }
    }
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = scheme.onSurfaceVariant,
        modifier = if (!focusable) {
            Modifier
                .padding(padding)
                .focusProperties { canFocus = false }
                .clickable {
                    // Nothing to open it in (no browser): then the tap does nothing.
                    try {
                        uriHandler.openUri(LRCLIB_URL)
                    } catch (_: IllegalArgumentException) {
                    }
                }
        } else {
            Modifier.fillMaxWidth().padding(padding)
        },
    )
}

private const val LRCLIB_URL = "https://lrclib.net"
