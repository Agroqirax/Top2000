package nl.agroqirax.top2000.ui.player

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.delay
import nl.agroqirax.top2000.R
import nl.agroqirax.top2000.container
import nl.agroqirax.top2000.core.lyrics.Lyrics
import nl.agroqirax.top2000.core.lyrics.LyricsSource
import nl.agroqirax.top2000.data.live.PlaybackStatus
import nl.agroqirax.top2000.ui.components.AppIcon
import java.util.Locale
import kotlin.math.abs

/**
 * Lyrics for the song on air. While the stream plays they follow along: synced from the moment
 * the stream's title changed (see [LyricsViewModel]); tapping a line fine-tunes the timing.
 */
@Composable
fun LyricsPane(playback: PlaybackStatus, onToggle: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val vm: LyricsViewModel = viewModel { LyricsViewModel(context.container) }
    val state by vm.state.collectAsStateWithLifecycle()
    val lyrics = state.lyrics

    Column(Modifier.fillMaxWidth().fillMaxHeight(0.92f)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { AppIcon(R.drawable.ic_back, stringResource(R.string.action_back)) }
            Column(Modifier.weight(1f)) {
                Text(state.title ?: stringResource(R.string.station_name), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                state.artist?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
            PlayPauseButton(playback, onToggle, 48)
        }
        SyncStatus(state, lyrics, vm)
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            when {
                state.loading -> LoadingIndicator()
                lyrics == null -> Text(
                    stringResource(if (state.failed) R.string.lyrics_failed else R.string.lyrics_none),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(32.dp),
                )
                else -> Lines(lyrics, state, onTap = { vm.syncTo(it) })
            }
        }
        if (lyrics != null) Credit(lyrics)
    }
}

@Composable
private fun SyncStatus(state: LyricsUiState, lyrics: Lyrics?, vm: LyricsViewModel) {
    if (lyrics == null) return
    val text = when {
        !lyrics.synced -> stringResource(R.string.lyrics_unsynced)
        !state.playing -> stringResource(R.string.lyrics_listen_to_follow)
        state.sync == LyricsSync.STREAM -> stringResource(R.string.lyrics_synced_stream)
        state.sync == LyricsSync.TAPPED -> stringResource(R.string.lyrics_synced_tap)
        else -> stringResource(R.string.lyrics_tap_to_sync)
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        if (state.sync == LyricsSync.STREAM && abs(state.offsetMs) >= 100) {
            InputChip(
                selected = false,
                onClick = { vm.resetOffset() },
                label = { Text(String.format(Locale.getDefault(), "%+.1f s", state.offsetMs / 1000.0)) },
                trailingIcon = { AppIcon(R.drawable.ic_close, stringResource(R.string.lyrics_reset_offset)) },
            )
        }
    }
}

@Composable
private fun Lines(lyrics: Lyrics, state: LyricsUiState, onTap: (Long) -> Unit) {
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
    val third = with(LocalDensity.current) { 160.dp.roundToPx() }
    LaunchedEffect(current, autoScroll) {
        if (autoScroll && current >= 0) listState.animateScrollToItem(current, scrollOffset = -third)
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 48.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            itemsIndexed(lyrics.lines) { i, line ->
                val color by animateColorAsState(
                    when {
                        current < 0 || i == current -> MaterialTheme.colorScheme.onSurface
                        i < current -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    label = "lyric",
                )
                Text(
                    line.text.ifBlank { "♪" },
                    style = if (i == current) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge,
                    fontWeight = if (i == current) FontWeight.Bold else FontWeight.Medium,
                    color = color,
                    modifier = Modifier
                        .fillMaxWidth()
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

/** Required credit (ODbL for Unison) with links to the source. */
@Composable
private fun Credit(lyrics: Lyrics) {
    val link = TextLinkStyles(SpanStyle(color = MaterialTheme.colorScheme.primary))
    val from = stringResource(R.string.lyrics_from)
    val by = stringResource(R.string.lyrics_by)
    val text = buildAnnotatedString {
        append("$from ")
        when (lyrics.source) {
            LyricsSource.LRCLIB -> withLink(LinkAnnotation.Url("https://lrclib.net", link)) { append("LRCLIB") }
            LyricsSource.UNISON -> {
                val songUrl = lyrics.videoId?.let { "https://unison.betterlyrics.org/song/$it" } ?: "https://unison.betterlyrics.org"
                withLink(LinkAnnotation.Url(songUrl, link)) { append("Unison") }
                lyrics.submitter?.let { name ->
                    append(" · $by ")
                    val curator = lyrics.submitterId?.let { "https://unison.betterlyrics.org/curator/$it" }
                    if (curator != null) withLink(LinkAnnotation.Url(curator, link)) { append(name) } else append(name)
                }
            }
        }
    }
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
    )
}
