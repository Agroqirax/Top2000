package nl.agroqirax.top2000.ui.player

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.DragInteraction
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.delay
import nl.agroqirax.top2000.R
import nl.agroqirax.top2000.container
import nl.agroqirax.top2000.core.lyrics.Lyrics
import nl.agroqirax.top2000.ui.components.AppIcon
import nl.agroqirax.top2000.ui.newyear.NewYearPanel
import nl.agroqirax.top2000.ui.newyear.rememberNewYearStage
import kotlin.math.abs

/**
 * Lyrics for the song on air, without a header: the player's Lyrics tab and living-room mode put
 * it in their own frame. While the stream or the visual radio plays the lines follow along (see
 * [LyricsViewModel]); tapping the line being sung fine-tunes the timing.
 *
 * [livingRoom]: large type, read from across the room. It can't be scrolled, and its lines can be
 * tapped but never take focus (the remote stays on the controls).
 *
 * Once #1 is over on New Year's Eve, the countdown to midnight takes its place (see [NewYearPanel]).
 */
@Composable
fun LyricsContent(modifier: Modifier = Modifier, livingRoom: Boolean = false) {
    val context = LocalContext.current
    val vm: LyricsViewModel = viewModel { LyricsViewModel(context.container) }
    val state by vm.state.collectAsStateWithLifecycle()
    val lyrics = state.lyrics
    val newYear by rememberNewYearStage()
    newYear?.let {
        NewYearPanel(it, livingRoom, modifier)
        return
    }

    Column(modifier) {
        if (!livingRoom && lyrics != null) SyncStatus(state, lyrics, vm)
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
                else -> Lines(lyrics, state, livingRoom, onTap = { vm.syncTo(it) })
            }
        }
        if (lyrics != null) Credit(if (livingRoom) PaddingValues(top = 4.dp) else PaddingValues(horizontal = 24.dp, vertical = 8.dp))
    }
}

/** Says when the lyrics can't follow along at all, and offers to undo a learned timing offset. */
@Composable
private fun SyncStatus(state: LyricsUiState, lyrics: Lyrics, vm: LyricsViewModel) {
    val unsynced = !lyrics.synced
    val offset = state.sync == LyricsSync.NPO && abs(state.offsetMs) >= 100
    if (!unsynced && !offset) return
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            if (unsynced) stringResource(R.string.lyrics_unsynced) else "",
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

@Composable
private fun Lines(lyrics: Lyrics, state: LyricsUiState, livingRoom: Boolean, onTap: (Long) -> Unit) {
    val listState = rememberLazyListState()
    val following = state.anchorMillis != null && lyrics.synced
    // Ticks only while following along; the index changes a few times per minute.
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(following) {
        while (following) {
            nowMillis = System.currentTimeMillis()
            delay(100)
        }
    }
    val current by remember(lyrics, state) { derivedStateOf { state.positionAt(nowMillis)?.let(lyrics::lineAt) ?: -1 } }

    // Follow the current line unless the user is reading elsewhere; a chip brings it back.
    var autoScroll by remember { mutableStateOf(true) }
    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collect { if (it is DragInteraction.Start) autoScroll = false }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // The current line sits a third of the way down, with what's coming below it. Scrolling to
        // an item puts it just below the top padding, so the offset makes up the rest of the third.
        // Below the lines there's room for the last ones to come up that far too.
        val topPadding = if (livingRoom) maxHeight / 3 else 48.dp
        val bottomPadding = maxHeight * 2 / 3
        val toThird = with(LocalDensity.current) { (maxHeight / 3 - topPadding).roundToPx() }
        LaunchedEffect(current, autoScroll, toThird) {
            if (autoScroll && current >= 0) listState.animateScrollToItem(current, scrollOffset = -toThird)
        }
        LazyColumn(
            state = listState,
            contentPadding = if (livingRoom) {
                PaddingValues(top = topPadding, bottom = bottomPadding)
            } else {
                PaddingValues(start = 24.dp, end = 24.dp, top = topPadding, bottom = bottomPadding)
            },
            verticalArrangement = Arrangement.spacedBy(if (livingRoom) 10.dp else 14.dp),
            userScrollEnabled = !livingRoom,
            modifier = Modifier.fillMaxSize(),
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
                Text(
                    line.text.ifBlank { "♪" },
                    style = if (livingRoom) MaterialTheme.typography.displaySmall else MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = color,
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            transformOrigin = TransformOrigin(start, 0.5f)
                        }
                        .focusProperties { canFocus = !livingRoom }
                        .clickable(enabled = lyrics.synced && state.playing) {
                            onTap(line.startMs)
                            autoScroll = true
                        },
                )
            }
        }
        if (!autoScroll && following) {
            // Solid with a shadow: it floats over the lyrics, so an outlined chip let the text show through.
            FilledTonalButton(
                onClick = { autoScroll = true },
                elevation = ButtonDefaults.filledTonalButtonElevation(defaultElevation = 3.dp, pressedElevation = 3.dp),
                contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
            ) {
                AppIcon(R.drawable.ic_my_location, null, Modifier.size(ButtonDefaults.IconSize))
                Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                Text(stringResource(R.string.lyrics_follow))
            }
        }
    }
}

/** How big the other lines are drawn next to the current one (as titleLarge was next to headlineSmall). */
private const val REST_SCALE = 0.9f

/** In living-room mode: the other lines stand back further, so the current one reads from across the room. */
private const val LIVING_ROOM_REST_SCALE = 0.8f

/** Credit with a link to the source. */
@Composable
private fun Credit(padding: PaddingValues) {
    val link = TextLinkStyles(SpanStyle(color = MaterialTheme.colorScheme.primary))
    val from = stringResource(R.string.lyrics_from)
    val text = buildAnnotatedString {
        append("$from ")
        withLink(LinkAnnotation.Url("https://lrclib.net", link)) { append("LRCLIB") }
    }
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(padding),
    )
}
