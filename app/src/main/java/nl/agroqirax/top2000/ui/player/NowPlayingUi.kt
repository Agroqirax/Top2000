package nl.agroqirax.top2000.ui.player

import nl.agroqirax.top2000.ui.components.FitText
import nl.agroqirax.top2000.core.text.SongTitle
import nl.agroqirax.top2000.ui.components.marquee
import androidx.compose.foundation.gestures.Orientation
import nl.agroqirax.top2000.ui.components.onSwipe
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameMillis
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import nl.agroqirax.top2000.R
import nl.agroqirax.top2000.core.ads.Muted
import nl.agroqirax.top2000.core.live.LiveDelay
import nl.agroqirax.top2000.playback.label
import nl.agroqirax.top2000.core.live.OnAir
import nl.agroqirax.top2000.data.live.NowPlaying
import nl.agroqirax.top2000.data.live.PlaybackStatus
import nl.agroqirax.top2000.ui.components.AppIcon
import nl.agroqirax.top2000.ui.components.CoverImage

/**
 * Song progress 0..1 from the expected start/end, as a progress indicator's lambda, or null while
 * unknown. [nowMillis] is the app's time in epoch milliseconds; the progress is the listener's,
 * [LiveDelay.LISTENER_MS] behind. The time is taken every frame but only read while the indicator
 * draws, so the bar moves smoothly without recomposing anything.
 */
@Composable
internal fun rememberProgress(onAir: OnAir?, nowMillis: () -> Long): (() -> Float)? {
    val clock by rememberUpdatedState { nowMillis() - LiveDelay.LISTENER_MS }
    val current by rememberUpdatedState(onAir)
    val time = remember { mutableLongStateOf(clock()) }
    val known = onAir?.progressMillis(time.longValue) != null
    LaunchedEffect(known) {
        while (known) withFrameMillis { time.longValue = clock() }
    }
    return if (known) remember { { current?.progressMillis(time.longValue) ?: 0f } } else null
}

/**
 * Play/pause that changes shape with the state: round while stopped, a rounded square while
 * playing.
 */
@Composable
internal fun PlayPauseButton(
    playback: PlaybackStatus,
    onClick: () -> Unit,
    size: Int,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
) {
    val corner by animateDpAsState(if (playback == PlaybackStatus.STOPPED) (size / 2f).dp else (size * 0.3f).dp, label = "playShape")
    val shape = RoundedCornerShape(corner)
    FilledIconButton(
        onClick = onClick,
        shape = shape,
        modifier = modifier
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .size(size.dp),
    ) {
        AnimatedContent(playback, label = "playPause") { status ->
            when (status) {
                PlaybackStatus.BUFFERING -> LoadingIndicator(Modifier.size((size * 0.6f).dp), color = LocalContentColor.current)
                PlaybackStatus.PLAYING -> AppIcon(R.drawable.ic_pause, stringResource(R.string.action_pause), Modifier.size((size * 0.45f).dp))
                PlaybackStatus.STOPPED -> AppIcon(R.drawable.ic_play, stringResource(R.string.action_listen_live), Modifier.size((size * 0.45f).dp))
            }
        }
    }
}

@Composable
internal fun nowLabel(np: NowPlaying): String = when {
    np.onAir?.pending == true -> stringResource(R.string.player_coming_up)
    np.position != null && np.onAir?.confirmed == true -> stringResource(R.string.player_on_air)
    np.position != null -> stringResource(R.string.player_on_air_scheduled)
    np.hasSong || np.isProgramme -> stringResource(R.string.player_on_radio2)
    else -> stringResource(R.string.station_name)
}

/** That the sound is off for the ads, in place of the artist (or presenters): it isn't broken. */
@Composable
internal fun MutedLine(muted: Muted, style: TextStyle, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.primary) {
            AppIcon(R.drawable.ic_volume_off, null, Modifier.size(with(LocalDensity.current) { style.fontSize.toDp() * 1.2f }))
        }
        Spacer(Modifier.width(6.dp))
        Text(stringResource(muted.label), style = style, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * Progress as the lower edge of a player in one row: from side to side, cut off by its rounded
 * corners. It lies over the space below the cover, so what's in the row stays in the middle.
 */
@Composable
internal fun EdgeProgress(progress: () -> Float, modifier: Modifier = Modifier) {
    LinearProgressIndicator(
        progress = progress,
        strokeCap = StrokeCap.Butt,
        gapSize = 0.dp,
        drawStopIndicator = {},
        modifier = modifier.fillMaxWidth().height(4.dp),
    )
}

/** Compact player floating over the pages opened from the list, leading back to it; the caller sets its width. */
@Composable
fun MiniPlayer(state: PlayerState, now: () -> Long, onToggle: () -> Unit, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val np = state.nowPlaying
    val progress = rememberProgress(np.onAir, now)
    Surface(
        onClick = onOpen,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(24.dp),
        shadowElevation = 6.dp,
        modifier = modifier
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
            .padding(horizontal = 8.dp, vertical = 6.dp)
            // Swipe up goes to the player, like tapping it.
            .onSwipe(Orientation.Vertical, directions = setOf(-1)) { onOpen() },
    ) {
        Box {
            Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                CoverImage(np.coverUrl, 44.dp, corner = 12.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    val position = np.position
                    val title = np.title ?: stringResource(R.string.station_name)
                    val prefix = position?.let { "$it · " }.orEmpty()
                    FitText(prefix + title, prefix + SongTitle.short(title), MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                    state.muted?.let { MutedLine(it, MaterialTheme.typography.bodySmall) } ?: Text(
                        np.artist ?: stringResource(R.string.action_listen_live),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.marquee(),
                    )
                }
                PlayPauseButton(state.playback, onToggle, 48)
            }
            if (progress != null) EdgeProgress(progress, Modifier.align(Alignment.BottomCenter))
        }
    }
}
