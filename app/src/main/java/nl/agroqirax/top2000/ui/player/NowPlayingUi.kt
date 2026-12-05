package nl.agroqirax.top2000.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.activity.compose.BackHandler
import androidx.compose.material3.FilledTonalButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import nl.agroqirax.top2000.R
import nl.agroqirax.top2000.data.db.TimelineRow
import nl.agroqirax.top2000.data.live.NowPlaying
import nl.agroqirax.top2000.data.live.PlaybackStatus
import nl.agroqirax.top2000.ui.components.AppIcon
import nl.agroqirax.top2000.ui.components.CoverImage
import nl.agroqirax.top2000.ui.components.DeltaChip
import nl.agroqirax.top2000.ui.components.TimeFormat
import nl.agroqirax.top2000.ui.components.TrackRow
import nl.agroqirax.top2000.ui.components.tabular

/** Song progress 0..1 from the expected start/end, ticking every second. */
@Composable
private fun rememberProgress(np: NowPlaying, now: () -> Long): Float? {
    var t by remember { mutableLongStateOf(now()) }
    LaunchedEffect(np.onAir) {
        while (true) {
            t = now()
            delay(1_000)
        }
    }
    return np.onAir?.progress(t)
}

@Composable
internal fun PlayPauseButton(playback: PlaybackStatus, onClick: () -> Unit, size: Int) {
    FilledIconButton(onClick = onClick, modifier = Modifier.size(size.dp)) {
        AnimatedContent(playback, label = "playPause") { status ->
            when (status) {
                PlaybackStatus.BUFFERING -> LoadingIndicator(Modifier.size((size * 0.6f).dp))
                PlaybackStatus.PLAYING -> AppIcon(R.drawable.ic_pause, stringResource(R.string.action_pause), Modifier.size((size * 0.45f).dp))
                PlaybackStatus.STOPPED -> AppIcon(R.drawable.ic_play, stringResource(R.string.action_listen_live), Modifier.size((size * 0.45f).dp))
            }
        }
    }
}

@Composable
private fun nowLabel(np: NowPlaying): String = when {
    np.onAir?.pending == true -> stringResource(R.string.player_coming_up)
    np.position != null && np.onAir?.confirmed == true -> stringResource(R.string.player_on_air)
    np.position != null -> stringResource(R.string.player_on_air_scheduled)
    np.hasSong -> stringResource(R.string.player_on_radio2)
    else -> stringResource(R.string.station_name)
}

/** Compact player above the navigation bar. */
@Composable
fun MiniPlayer(state: PlayerState, now: () -> Long, onToggle: () -> Unit, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val np = state.nowPlaying
    val progress = rememberProgress(np, now)
    Surface(
        onClick = onOpen,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(24.dp),
        shadowElevation = 6.dp,
        modifier = modifier
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .fillMaxWidth(),
    ) {
        Column {
            Row(Modifier.padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                CoverImage(np.coverUrl, 44.dp, corner = 12.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    val position = np.position
                    Text(
                        when {
                            np.title == null -> stringResource(R.string.station_name)
                            position != null -> "$position · ${np.title}"
                            else -> np.title
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        np.artist ?: stringResource(R.string.action_listen_live),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                PlayPauseButton(state.playback, onToggle, 48)
            }
            if (progress != null) {
                LinearProgressIndicator(
                    progress = { progress },
                    strokeCap = StrokeCap.Round,
                    gapSize = 0.dp,
                    drawStopIndicator = {},
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 6.dp).height(3.dp),
                )
            }
        }
    }
}

/** Full now-playing view as a bottom sheet. */
@Composable
fun NowPlayingSheet(
    state: PlayerState,
    now: () -> Long,
    onToggle: () -> Unit,
    onToggleFavorite: () -> Unit,
    onToggleRowFavorite: (TimelineRow) -> Unit,
    onOpenSong: (String) -> Unit,
    onDismiss: () -> Unit,
    onPlayAudio: () -> Unit = {},
) {
    val np = state.nowPlaying
    val progress = rememberProgress(np, now)
    var lyricsOpen by rememberSaveable { mutableStateOf(false) }
    // The video has the radio sound too, so the audio stream pauses (audio focus) while it plays.
    // Closing the sheet, leaving the app or "Audio only" switch back to the audio stream; the
    // play/pause button stops whatever plays.
    val video = rememberVisualRadio(onHandOver = onPlayAudio)
    val audioOnly = {
        video.stop()
        onPlayAudio()
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberBottomSheetState(SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))) {
        if (lyricsOpen) {
            BackHandler { lyricsOpen = false }
            LyricsPane(state.playback, onToggle, onClose = { lyricsOpen = false })
            return@ModalBottomSheet
        }
        LazyColumn(
            contentPadding = PaddingValues(start = 24.dp, end = 24.dp, bottom = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { Text(nowLabel(np), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary) }
            item {
                if (video.status != VisualRadioPlayer.Status.OFF) {
                    VisualRadioFrame(video, Modifier.widthIn(max = 640.dp))
                } else {
                    Box(Modifier.widthIn(max = 360.dp).fillMaxWidth().aspectRatio(1f)) {
                        CoverImage(np.coverUrl, 360.dp, Modifier.fillMaxWidth().aspectRatio(1f), corner = 32.dp)
                    }
                }
            }
            item {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    val row = np.row
                    if (row != null) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(row.position.toString(), style = MaterialTheme.typography.displayMedium.tabular(), fontWeight = FontWeight.Black)
                            DeltaChip(row.position, row.previousPosition, row.isReentry)
                        }
                    }
                    Text(
                        np.title ?: stringResource(R.string.station_name),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                    )
                    np.artist?.let { Text(it, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center) }
                }
            }
            if (progress != null) {
                item {
                    Column(Modifier.fillMaxWidth()) {
                        LinearWavyProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                            Text(TimeFormat.time(np.onAir?.start ?: 0), style = MaterialTheme.typography.labelMedium)
                            Spacer(Modifier.weight(1f))
                            Text(TimeFormat.time(np.onAir?.end ?: 0), style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            } else if (np.onAir?.pending == true && np.onAir.start != null) {
                val expected = np.onAir.start!!
                item {
                    Text(
                        stringResource(R.string.player_expected_at, TimeFormat.time(expected)),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    IconToggleButton(checked = state.isFavorite, onCheckedChange = { onToggleFavorite() }, enabled = np.trackId != null) {
                        AppIcon(
                            if (state.isFavorite) R.drawable.ic_favorite_filled else R.drawable.ic_favorite,
                            stringResource(if (state.isFavorite) R.string.action_unfavorite else R.string.action_favorite),
                        )
                    }
                    if (video.active) {
                        val shown = if (video.status == VisualRadioPlayer.Status.LOADING) PlaybackStatus.BUFFERING else PlaybackStatus.PLAYING
                        PlayPauseButton(shown, video::stop, 80)
                    } else {
                        PlayPauseButton(state.playback, onToggle, 80)
                    }
                    IconButton(onClick = { np.trackId?.let(onOpenSong) }, enabled = np.trackId != null) {
                        AppIcon(R.drawable.ic_info, stringResource(R.string.action_song_details))
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (np.hasSong) {
                        FilledTonalButton(onClick = { lyricsOpen = true }) {
                            AppIcon(R.drawable.ic_music_note, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.lyrics_title))
                        }
                    }
                    FilledTonalButton(
                        onClick = {
                            if (video.active) audioOnly() else video.start()
                        },
                    ) {
                        AppIcon(R.drawable.ic_live_tv, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(if (video.active) R.string.visual_radio_audio_only else R.string.visual_radio_watch))
                    }
                }
            }
            if (np.position != null && np.onAir?.confirmed == false) {
                item {
                    Text(
                        stringResource(R.string.player_schedule_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            if (np.upNext.isNotEmpty()) {
                item {
                    Text(
                        stringResource(R.string.live_up_next),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    )
                }
                np.upNext.forEach { row ->
                    item(key = row.position) {
                        TrackRow(row, onClick = { onOpenSong(row.trackId) }, onToggleFavorite = { onToggleRowFavorite(row) }, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }
}
