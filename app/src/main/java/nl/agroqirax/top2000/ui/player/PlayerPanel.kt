package nl.agroqirax.top2000.ui.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import nl.agroqirax.top2000.R
import nl.agroqirax.top2000.core.text.SongTitle
import nl.agroqirax.top2000.data.live.NowPlaying
import nl.agroqirax.top2000.data.live.PlaybackStatus
import nl.agroqirax.top2000.ui.components.AppIcon
import nl.agroqirax.top2000.ui.components.CoverImage
import nl.agroqirax.top2000.ui.components.DeltaChip
import nl.agroqirax.top2000.ui.components.FitText
import nl.agroqirax.top2000.ui.components.TimeFormat
import nl.agroqirax.top2000.ui.components.marquee
import nl.agroqirax.top2000.ui.components.tabular

/** What the player's buttons do; the same on the Live page, over the full-screen lyrics and in living-room mode. */
class PlayerActions(
    val toggle: () -> Unit,
    val toggleFavorite: () -> Unit,
    /** Opens a song's page (and closes what covers the app). */
    val openSong: (String) -> Unit,
    /** Opens an artist's page (and closes what covers the app). */
    val openArtist: (String) -> Unit,
    /** Starts the audio stream, e.g. when the visual radio stops. */
    val playAudio: () -> Unit,
)

/**
 * Visual radio on or off. The video has the radio sound too, so the audio stream pauses (audio
 * focus) while it plays; switching it off goes back to the audio stream, unless the video was
 * paused.
 */
internal fun switchVisualRadio(video: VisualRadioPlayer, actions: PlayerActions) {
    if (video.on) video.switchToAudio(actions.playAudio) else video.start()
}

@Composable
private fun VisualRadioToggle(video: VisualRadioPlayer, actions: PlayerActions) {
    IconToggleButton(
        checked = video.on,
        onCheckedChange = { switchVisualRadio(video, actions) },
    ) {
        AppIcon(R.drawable.ic_live_tv, stringResource(if (video.on) R.string.visual_radio_audio_only else R.string.visual_radio_watch))
    }
}

/**
 * The player itself, on the Live page: cover (or the visual radio), what's on, progress and the
 * controls. When there's little height (a phone in landscape), the square cover moves beside the
 * song info so it stays big enough to see. The visual radio is wide, so it stays on top with the info below it.
 */
@Composable
internal fun PlayerPanel(
    state: PlayerState,
    now: () -> Long,
    video: VisualRadioPlayer,
    actions: PlayerActions,
    onLivingRoom: () -> Unit,
    modifier: Modifier = Modifier,
    /** Something over the app shows the video now (see [VisualRadioFrame]). */
    videoElsewhere: Boolean = false,
) {
    val np = state.nowPlaying
    val progress = rememberProgress(np.onAir, now)
    BoxWithConstraints(modifier) {
        val short = maxHeight < 440.dp
        Column(
            Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(if (short) 8.dp else 16.dp),
        ) {
            Text(
                nowLabel(np),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val videoOn = video.status != VisualRadioPlayer.Status.OFF
            if (short && !videoOn) {
                Row(Modifier.weight(1f).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Artwork(np, video, Modifier.weight(1f).fillMaxHeight(), videoElsewhere)
                    StackedSongInfo(np, actions, Modifier.weight(1f))
                }
            } else {
                Artwork(np, video, Modifier.weight(1f).fillMaxWidth(), videoElsewhere)
                SongInfo(np, actions)
            }
            if (progress != null) {
                Column(Modifier.fillMaxWidth().widthIn(max = 560.dp)) {
                    LinearWavyProgressIndicator(progress = progress, modifier = Modifier.fillMaxWidth())
                    Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                        Text(TimeFormat.time(np.onAir?.start ?: 0), style = MaterialTheme.typography.labelMedium)
                        Spacer(Modifier.weight(1f))
                        Text(TimeFormat.time(np.onAir?.end ?: 0), style = MaterialTheme.typography.labelMedium)
                    }
                }
            } else {
                val expected = np.onAir?.start
                if (np.onAir?.pending == true && expected != null) {
                    Text(stringResource(R.string.player_expected_at, TimeFormat.time(expected)), style = MaterialTheme.typography.bodyMedium)
                }
            }
            Controls(state, video, actions, onLivingRoom, if (short) 64 else 80)
        }
    }
}

/** The cover, or the visual radio while it's on, as large as fits in [modifier]. */
@Composable
private fun Artwork(np: NowPlaying, video: VisualRadioPlayer, modifier: Modifier, videoElsewhere: Boolean) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        if (video.status != VisualRadioPlayer.Status.OFF) {
            VisualRadioFrame(video, Modifier.widthIn(max = min(maxWidth, maxHeight * 16f / 9f)), surface = !videoElsewhere)
        } else {
            val side = min(min(maxWidth, maxHeight), 440.dp)
            if (side >= 48.dp) CoverImage(np.coverUrl, side, corner = coverCorner(side))
        }
    }
}

/** The big cover's corners. */
private fun coverCorner(side: Dp) = side / 9

/**
 * Tapping the title opens the song's page and tapping the artist the artist's, when we know the
 * song (not while a programme is on: then the artist line names its presenters).
 */
private class SongLinks(np: NowPlaying, actions: PlayerActions) {
    val song: (() -> Unit)? = np.trackId?.takeIf { np.hasSong }?.let { id -> { actions.openSong(id) } }
    val artist: (() -> Unit)? = np.artist?.takeIf { song != null }?.let { name -> { actions.openArtist(name) } }
}

@Composable
private fun Modifier.link(onClick: (() -> Unit)?, label: String): Modifier =
    if (onClick == null) this else clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = label, role = Role.Button, onClick = onClick)

/** Position, title, and artist · release year with the change since last year, on few lines. */
@Composable
private fun SongInfo(np: NowPlaying, actions: PlayerActions, modifier: Modifier = Modifier) {
    val links = SongLinks(np, actions)
    val row = np.row
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (row != null) {
            Text(
                row.position.toString(),
                style = MaterialTheme.typography.displaySmall.tabular(),
                fontWeight = FontWeight.Black,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Column(Modifier.weight(1f, fill = false)) {
            // One line: wrapped, the title left a word or two on a line of their own next to the position.
            val title = np.title ?: stringResource(R.string.station_name)
            FitText(
                title,
                SongTitle.short(title),
                MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                Modifier.link(links.song, stringResource(R.string.action_song_details)),
            )
            val artist = listOfNotNull(np.artist, row?.releaseYear?.toString()).joinToString(" · ")
            if (artist.isNotEmpty() || row != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (artist.isNotEmpty()) {
                        Text(
                            artist,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false).link(links.artist, stringResource(R.string.action_artist_page)).marquee(),
                        )
                    }
                    if (row != null) DeltaChip(row.position, row.previousPosition, row.isReentry)
                }
            }
        }
    }
}

/** [SongInfo] for a narrow column beside the cover: position and change, title, artist · year. */
@Composable
private fun StackedSongInfo(np: NowPlaying, actions: PlayerActions, modifier: Modifier = Modifier) {
    val links = SongLinks(np, actions)
    val row = np.row
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (row != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    row.position.toString(),
                    style = MaterialTheme.typography.displaySmall.tabular(),
                    fontWeight = FontWeight.Black,
                    color = MaterialTheme.colorScheme.primary,
                )
                DeltaChip(row.position, row.previousPosition, row.isReentry)
            }
        }
        Text(
            np.title ?: stringResource(R.string.station_name),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.link(links.song, stringResource(R.string.action_song_details)),
        )
        val artist = listOfNotNull(np.artist, row?.releaseYear?.toString()).joinToString(" · ")
        if (artist.isNotEmpty()) {
            Text(
                artist,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.link(links.artist, stringResource(R.string.action_artist_page)),
            )
        }
    }
}

/** Favourite and song info around play, with the two other ways to follow along: video and living-room mode. */
@Composable
private fun Controls(state: PlayerState, video: VisualRadioPlayer, actions: PlayerActions, onLivingRoom: () -> Unit, playSize: Int) {
    val np = state.nowPlaying
    Row(
        Modifier.widthIn(max = 400.dp).fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        IconToggleButton(checked = state.isFavorite, onCheckedChange = { actions.toggleFavorite() }, enabled = np.trackId != null) {
            AppIcon(
                if (state.isFavorite) R.drawable.ic_favorite_filled else R.drawable.ic_favorite,
                stringResource(if (state.isFavorite) R.string.action_unfavorite else R.string.action_favorite),
            )
        }
        VisualRadioToggle(video, actions)
        PlayButton(state.playback, video, actions, playSize)
        IconButton(onClick = onLivingRoom) { AppIcon(R.drawable.ic_living_room, stringResource(R.string.living_room_open)) }
        IconButton(onClick = { np.trackId?.let(actions.openSong) }, enabled = np.trackId != null) {
            AppIcon(R.drawable.ic_info, stringResource(R.string.action_song_details))
        }
    }
}

/** Play/pause for whatever plays: the visual radio while it's on, otherwise the audio stream. */
@Composable
internal fun PlayButton(
    playback: PlaybackStatus,
    video: VisualRadioPlayer,
    actions: PlayerActions,
    size: Int,
    modifier: Modifier = Modifier,
    focusRequester: androidx.compose.ui.focus.FocusRequester? = null,
) {
    if (video.on) {
        val shown = when (video.status) {
            VisualRadioPlayer.Status.LOADING -> PlaybackStatus.BUFFERING
            VisualRadioPlayer.Status.PAUSED -> PlaybackStatus.STOPPED
            else -> PlaybackStatus.PLAYING
        }
        PlayPauseButton(shown, video::toggle, size, modifier, focusRequester)
    } else {
        PlayPauseButton(playback, actions.toggle, size, modifier, focusRequester)
    }
}

/** The player in one row, over the full-screen lyrics; tapping it ([onClick]) goes back to the whole player. */
@Composable
internal fun CompactPlayer(
    state: PlayerState,
    now: () -> Long,
    video: VisualRadioPlayer,
    actions: PlayerActions,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val np = state.nowPlaying
    val progress = rememberProgress(np.onAir, now)
    Surface(onClick = onClick, shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = modifier.fillMaxWidth()) {
        Column {
            Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (video.status != VisualRadioPlayer.Status.OFF) {
                    VisualRadioFrame(video, Modifier.width(96.dp))
                } else {
                    CoverImage(np.coverUrl, 56.dp, corner = 14.dp)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    val position = np.position
                    val title = np.title ?: stringResource(R.string.station_name)
                    val prefix = position?.let { "$it · " }.orEmpty()
                    FitText(prefix + title, prefix + SongTitle.short(title), MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                    Text(
                        np.artist ?: nowLabel(np),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.marquee(),
                    )
                }
                PlayButton(state.playback, video, actions, 52)
            }
            if (progress != null) {
                LinearProgressIndicator(
                    progress = progress,
                    strokeCap = StrokeCap.Round,
                    gapSize = 0.dp,
                    drawStopIndicator = {},
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 8.dp).height(3.dp),
                )
            }
        }
    }
}
