package nl.agroqirax.top2000.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import nl.agroqirax.top2000.R
import nl.agroqirax.top2000.core.text.SongTitle
import nl.agroqirax.top2000.data.live.NowPlaying
import nl.agroqirax.top2000.data.live.PlaybackStatus
import nl.agroqirax.top2000.data.prefs.ColorSource
import nl.agroqirax.top2000.data.prefs.ThemeMode
import nl.agroqirax.top2000.core.ads.Muted
import nl.agroqirax.top2000.playback.label
import nl.agroqirax.top2000.ui.components.AppIcon
import nl.agroqirax.top2000.ui.components.CoverImage
import nl.agroqirax.top2000.ui.components.DeltaChip
import nl.agroqirax.top2000.ui.components.FitText
import nl.agroqirax.top2000.ui.components.TimeFormat
import nl.agroqirax.top2000.ui.components.marquee
import nl.agroqirax.top2000.ui.components.tabular
import nl.agroqirax.top2000.ui.newyear.NewYearPanel
import nl.agroqirax.top2000.ui.newyear.rememberNewYearStage
import nl.agroqirax.top2000.ui.theme.LocalAppSettings
import nl.agroqirax.top2000.ui.theme.Top2000Theme
import nl.agroqirax.top2000.ui.theme.rememberCoverSeed

/** What the player's buttons do, the same in the card, over the lyrics and in living-room mode. */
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

/** What every form of the player shows and does. */
class PlayerUi(
    val state: PlayerState,
    /** The app's time (time travel included) in epoch milliseconds. */
    val now: () -> Long,
    val video: VisualRadioPlayer,
    val actions: PlayerActions,
    val lyricsOpen: Boolean = false,
    val onLyrics: () -> Unit = {},
    /** The full-screen lyrics are over the player, and show the video (see [VisualRadioFrame]). */
    val videoElsewhere: Boolean = false,
)

/**
 * Visual radio on or off. The video has the radio sound too, so the audio stream pauses (audio
 * focus) while it plays; switching it off goes back to the audio stream, unless the video was
 * paused.
 */
internal fun switchVisualRadio(video: VisualRadioPlayer, actions: PlayerActions) {
    if (video.on) video.switchToAudio(actions.playAudio) else video.start()
}

/** What plays, as a play button shows it: the visual radio while it's on, otherwise the audio stream. */
private fun shownPlayback(audio: PlaybackStatus, video: VisualRadioPlayer): PlaybackStatus = when (video.status) {
    VisualRadioPlayer.Status.LOADING -> PlaybackStatus.BUFFERING
    VisualRadioPlayer.Status.PLAYING -> PlaybackStatus.PLAYING
    VisualRadioPlayer.Status.PAUSED -> PlaybackStatus.STOPPED
    VisualRadioPlayer.Status.OFF, VisualRadioPlayer.Status.FAILED -> audio
}

/**
 * The player's colours: after the cover, and dark whatever the app's theme, as its text lies over
 * the cover's faded part.
 */
@Composable
internal fun PlayerTheme(coverUrl: String?, content: @Composable () -> Unit) {
    val seed = rememberCoverSeed(coverUrl)
    Top2000Theme(
        LocalAppSettings.current.copy(colorSource = ColorSource.SONG, themeMode = ThemeMode.DARK, pureBlack = false),
        seedOverride = seed,
        content = content,
    )
}

/** From this width on, the cover or video goes beside the song's details rather than behind or above them. */
private val WIDE_CARD = 640.dp
private val WIDE_HEIGHT = 264.dp

/** The least room for the details beside a video. */
private val WIDE_DETAILS = 300.dp

/** The video's height at most, in a card that has the details below it. */
private val MAX_VIDEO_HEIGHT = 260.dp

/** The card's height over the list at [width]: a 16:9 video and the details; the cover gets the same. */
@Composable
internal fun playerCardHeight(width: Dp): Dp {
    if (width >= WIDE_CARD) return WIDE_HEIGHT
    // The song's two lines (they grow with the font size), then progress, buttons and the space around them.
    val lines = with(LocalDensity.current) { 44.sp.toDp() }
    return min(width * 9f / 16f, MAX_VIDEO_HEIGHT) + lines + 68.dp
}

/** [CompactPlayer]'s height. */
@Composable
internal fun compactPlayerHeight(): Dp = max(56.dp, with(LocalDensity.current) { 44.sp.toDp() }) + 16.dp

/**
 * The player, filling [modifier]'s size: over the list on a phone, or a column of its own beside it.
 *
 * The cover is square, so the details lie over its lower part, which fades out behind them. The
 * visual radio is wide, with something to see all over, so it has them below it. Both take about
 * the same height that way. In a wide, low card (a tablet held upright) they go beside it instead.
 *
 * Tapping the cover or the video plays and pauses (see [PlayArea]). Once #1 is over on New Year's
 * Eve, the countdown to midnight takes the cover's place.
 */
@Composable
internal fun PlayerCard(ui: PlayerUi, modifier: Modifier = Modifier, showTimes: Boolean = false) {
    val np = ui.state.nowPlaying
    val scrim = MaterialTheme.colorScheme.surfaceContainer
    val newYear by rememberNewYearStage()
    val videoShown = ui.video.status != VisualRadioPlayer.Status.OFF
    BoxWithConstraints(modifier) {
        val width = maxWidth
        val height = maxHeight
        val stage = newYear
        when {
            stage != null && !videoShown -> Column(Modifier.fillMaxSize()) {
                PlayArea(ui, Modifier.weight(1f).fillMaxWidth(), mutedAt = Alignment.TopCenter) { NewYearPanel(stage, livingRoom = false) }
                Controls(ui, Modifier.align(Alignment.CenterHorizontally).padding(horizontal = 12.dp, vertical = 4.dp))
            }

            width >= WIDE_CARD && height < width / 2 -> Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                if (videoShown) {
                    val videoWidth = min(height * 16f / 9f, width - WIDE_DETAILS)
                    PlayArea(ui, Modifier.width(videoWidth).fillMaxHeight()) { Video(ui, videoWidth) }
                } else {
                    PlayArea(ui, Modifier.size(height)) {
                        CoverImage(np.coverUrl, height, corner = 0.dp)
                        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0.6f to scrim.copy(alpha = 0f), 1f to scrim)))
                    }
                }
                Column(Modifier.weight(1f).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(cardLabel(np), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Details(ui, InfoSize.NORMAL, showTimes, gap = 12.dp)
                }
            }

            videoShown -> Column(Modifier.fillMaxSize()) {
                val videoHeight = min(width * 9f / 16f, MAX_VIDEO_HEIGHT)
                PlayArea(ui, Modifier.fillMaxWidth().height(videoHeight)) { Video(ui, videoHeight * 16f / 9f) }
                val roomy = height - videoHeight > 200.dp
                Details(
                    ui,
                    if (roomy) InfoSize.NORMAL else InfoSize.SMALL,
                    showTimes,
                    gap = if (roomy) 16.dp else 4.dp,
                    modifier = Modifier.weight(1f).padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 4.dp),
                )
            }

            else -> {
                val art = min(width, height)
                val tall = height > width * 1.3f
                // The indicator sits in what the details leave of the cover.
                PlayArea(ui, Modifier.fillMaxSize(), indicatorHeight = if (tall) art else art * 0.55f) {
                    Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(art).clipToBounds()) {
                        CoverImage(np.coverUrl, width, Modifier.wrapContentHeight(Alignment.Top, unbounded = true), corner = 0.dp)
                        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.55f to scrim.copy(alpha = 0f), 1f to scrim)))
                    }
                }
                Surface(
                    color = scrim.copy(alpha = 0.8f),
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    shape = CircleShape,
                    modifier = Modifier.align(Alignment.TopStart).padding(12.dp),
                ) {
                    Text(cardLabel(np), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
                }
                // Its own fade starts above the text, so that reads over any cover at any font size.
                Details(
                    ui,
                    if (tall && width >= 400.dp) InfoSize.LARGE else InfoSize.NORMAL,
                    showTimes,
                    gap = if (tall) 20.dp else 8.dp,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .heightIn(min = max(height - width * 0.92f, 0.dp))
                        .background(Brush.verticalGradient(0f to scrim.copy(alpha = 0f), 0.28f to scrim.copy(alpha = 0.78f), 0.6f to scrim.copy(alpha = 0.94f), 1f to scrim))
                        .padding(start = 16.dp, end = 16.dp, top = 52.dp, bottom = 4.dp),
                )
            }
        }
    }
}

/** What's on, and when it's expected if it's only about to start. */
@Composable
private fun cardLabel(np: NowPlaying): String {
    val expected = np.onAir?.takeIf { it.pending }?.start ?: return nowLabel(np)
    return nowLabel(np) + " · " + stringResource(R.string.player_expected_at, TimeFormat.time(expected))
}

@Composable
private fun Video(ui: PlayerUi, width: Dp) {
    VisualRadioFrame(ui.video, Modifier.width(width), surface = !ui.videoElsewhere, corner = 0.dp)
}

/**
 * The cover or the video ([content]), which plays and pauses with a tap, as on YouTube: while it
 * plays nothing covers it; a tap shows the new state in the middle, which fades out again once it
 * plays. Paused, the play sign stays, so it's clear what a tap does. Muted for the ads, it says so
 * there, or at [mutedAt] where the middle is taken.
 */
@Composable
private fun PlayArea(ui: PlayerUi, modifier: Modifier, indicatorHeight: Dp? = null, mutedAt: Alignment = Alignment.Center, content: @Composable BoxScope.() -> Unit) {
    val video = ui.video
    val status = shownPlayback(ui.state.playback, video)
    val failed = video.status == VisualRadioPlayer.Status.FAILED
    val label = stringResource(
        when {
            failed -> R.string.visual_radio_audio_only
            status == PlaybackStatus.STOPPED -> R.string.action_listen_live
            else -> R.string.action_pause
        },
    )
    Box(
        modifier
            .clickable(role = Role.Button) {
                when {
                    // No video to play: back to the cover.
                    failed -> video.stop()
                    video.on -> video.toggle()
                    else -> ui.actions.toggle()
                }
            }
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        content()
        // The video's frame says so itself while it loads or can't.
        if (!failed && video.status != VisualRadioPlayer.Status.LOADING) {
            Box(
                Modifier.align(Alignment.TopCenter).then(if (indicatorHeight != null) Modifier.height(indicatorHeight) else Modifier.fillMaxHeight()),
                contentAlignment = Alignment.Center,
            ) {
                val muted = ui.state.muted.takeIf { status == PlaybackStatus.PLAYING }
                if (muted != null) MutedSign(muted, Modifier.align(mutedAt).padding(12.dp)) else PlaybackIndicator(status)
            }
        }
    }
}

@Composable
private fun MutedSign(muted: Muted, modifier: Modifier = Modifier) {
    Surface(shape = CircleShape, color = Color.Black.copy(alpha = 0.65f), contentColor = Color.White, modifier = modifier) {
        Row(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AppIcon(R.drawable.ic_volume_off, null)
            Text(stringResource(muted.label), style = MaterialTheme.typography.titleMedium, maxLines = 1)
        }
    }
}

/** How long the pause sign shows once it plays. */
private const val INDICATOR_MS = 1_000L

@Composable
private fun PlaybackIndicator(status: PlaybackStatus) {
    val previous = remember { arrayOf(status) }
    // Not when it already played as this came on screen: nobody touched it.
    var justStarted by remember(status) { mutableStateOf(status == PlaybackStatus.PLAYING && previous[0] != PlaybackStatus.PLAYING) }
    LaunchedEffect(status) {
        previous[0] = status
        delay(INDICATOR_MS)
        justStarted = false
    }
    AnimatedVisibility(
        visible = status != PlaybackStatus.PLAYING || justStarted,
        enter = fadeIn() + scaleIn(initialScale = 0.8f),
        exit = fadeOut(),
    ) {
        Surface(shape = CircleShape, color = Color.Black.copy(alpha = 0.55f), contentColor = Color.White, modifier = Modifier.size(64.dp)) {
            Box(contentAlignment = Alignment.Center) {
                when (status) {
                    PlaybackStatus.BUFFERING -> LoadingIndicator(Modifier.size(40.dp), color = Color.White)
                    PlaybackStatus.PLAYING -> AppIcon(R.drawable.ic_pause, null, Modifier.size(32.dp))
                    PlaybackStatus.STOPPED -> AppIcon(R.drawable.ic_play, null, Modifier.size(32.dp))
                }
            }
        }
    }
}

private enum class InfoSize { SMALL, NORMAL, LARGE }

/** The song, its progress and the buttons. */
@Composable
private fun Details(ui: PlayerUi, size: InfoSize, showTimes: Boolean, gap: Dp, modifier: Modifier = Modifier) {
    val onAir = ui.state.nowPlaying.onAir
    val progress = rememberProgress(onAir, ui.now)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(gap, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
        SongInfo(ui.state.nowPlaying, ui.actions, size, Modifier.fillMaxWidth())
        if (progress != null) {
            Column(Modifier.fillMaxWidth()) {
                if (size == InfoSize.SMALL) ThinProgress(progress) else LinearWavyProgressIndicator(progress = progress, modifier = Modifier.fillMaxWidth())
                if (showTimes) {
                    Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                        Text(TimeFormat.time(onAir?.start ?: 0), style = MaterialTheme.typography.labelMedium)
                        Spacer(Modifier.weight(1f))
                        Text(TimeFormat.time(onAir?.end ?: 0), style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
        Controls(ui)
    }
}

@Composable
private fun ThinProgress(progress: () -> Float, modifier: Modifier = Modifier) {
    LinearProgressIndicator(
        progress = progress,
        strokeCap = StrokeCap.Round,
        gapSize = 0.dp,
        drawStopIndicator = {},
        modifier = modifier.fillMaxWidth().height(3.dp),
    )
}

private fun Modifier.link(onClick: (() -> Unit)?, label: String): Modifier =
    if (onClick == null) this else clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = label, role = Role.Button, onClick = onClick)

/**
 * Position, title, and artist · release year with the change since last year. Tapping the title
 * opens the song's page and tapping the artist the artist's, when we know the song (not while a
 * programme is on: then the artist line names its presenters).
 */
@Composable
private fun SongInfo(np: NowPlaying, actions: PlayerActions, size: InfoSize, modifier: Modifier = Modifier) {
    val openSong: (() -> Unit)? = np.trackId?.takeIf { np.hasSong }?.let { id -> { actions.openSong(id) } }
    val openArtist: (() -> Unit)? = np.artist?.takeIf { openSong != null }?.let { name -> { actions.openArtist(name) } }
    val row = np.row
    val type = MaterialTheme.typography
    val number: TextStyle
    val titleStyle: TextStyle
    val artistStyle: TextStyle
    when (size) {
        InfoSize.SMALL -> { number = type.headlineMedium; titleStyle = type.titleMedium; artistStyle = type.bodyMedium }
        InfoSize.NORMAL -> { number = type.displaySmall; titleStyle = type.titleLarge; artistStyle = type.bodyLarge }
        InfoSize.LARGE -> { number = type.displayMedium; titleStyle = type.headlineSmall; artistStyle = type.titleMedium }
    }
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (row != null) {
            Text(row.position.toString(), style = number.tabular(), fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.primary)
        }
        Column(Modifier.weight(1f)) {
            val title = np.title ?: stringResource(R.string.station_name)
            FitText(
                title,
                SongTitle.short(title),
                titleStyle.copy(fontWeight = FontWeight.Bold),
                Modifier.link(openSong, stringResource(R.string.action_song_details)),
            )
            val artist = listOfNotNull(np.artist, row?.releaseYear?.toString()).joinToString(" · ")
            if (artist.isNotEmpty() || row != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (artist.isNotEmpty()) {
                        Text(
                            artist,
                            style = artistStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false).link(openArtist, stringResource(R.string.action_artist_page)).marquee(),
                        )
                    }
                    if (row != null) DeltaChip(row.position, row.previousPosition, row.isReentry)
                }
            }
        }
    }
}

/** Favourite, video, lyrics and song info. Playing is up to the cover: see [PlayArea]. */
@Composable
private fun Controls(ui: PlayerUi, modifier: Modifier = Modifier) {
    val np = ui.state.nowPlaying
    val favorite = ui.state.isFavorite
    Row(modifier.widthIn(max = 400.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly) {
        IconToggleButton(checked = favorite, onCheckedChange = { ui.actions.toggleFavorite() }, enabled = np.trackId != null) {
            AppIcon(
                if (favorite) R.drawable.ic_favorite_filled else R.drawable.ic_favorite,
                stringResource(if (favorite) R.string.action_unfavorite else R.string.action_favorite),
            )
        }
        IconToggleButton(checked = ui.video.on, onCheckedChange = { switchVisualRadio(ui.video, ui.actions) }) {
            AppIcon(R.drawable.ic_live_tv, stringResource(if (ui.video.on) R.string.visual_radio_audio_only else R.string.visual_radio_watch))
        }
        // Open lyrics stay open between songs (beside the player), and can still be closed then.
        IconToggleButton(checked = ui.lyricsOpen, onCheckedChange = { ui.onLyrics() }, enabled = np.hasSong || ui.lyricsOpen) {
            AppIcon(R.drawable.ic_lyrics, stringResource(if (ui.lyricsOpen) R.string.lyrics_close else R.string.lyrics_title))
        }
        IconButton(onClick = { np.trackId?.let(ui.actions.openSong) }, enabled = np.trackId != null) {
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
    focusRequester: FocusRequester? = null,
) {
    PlayPauseButton(shownPlayback(playback, video), if (video.on) video::toggle else actions.toggle, size, modifier, focusRequester)
}

/**
 * The player in one row: what the card shrinks to while the list is scrolled, and over the
 * full-screen lyrics. Tapping it ([onClick]) goes back to the whole player.
 */
@Composable
internal fun CompactPlayer(
    ui: PlayerUi,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    /** Shows the video here, if it's on. */
    videoHere: Boolean = !ui.videoElsewhere,
) {
    val np = ui.state.nowPlaying
    val progress = rememberProgress(np.onAir, ui.now)
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(24.dp),
        color = color,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = modifier.fillMaxWidth(),
    ) {
        Box {
            Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (ui.video.status != VisualRadioPlayer.Status.OFF) {
                    VisualRadioFrame(ui.video, Modifier.width(96.dp), surface = videoHere, corner = 14.dp)
                } else {
                    CoverImage(np.coverUrl, 56.dp, corner = 14.dp)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    val position = np.position
                    val title = np.title ?: stringResource(R.string.station_name)
                    val prefix = position?.let { "$it · " }.orEmpty()
                    FitText(prefix + title, prefix + SongTitle.short(title), MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                    ui.state.muted?.let { MutedLine(it, MaterialTheme.typography.bodyMedium) } ?: Text(
                        np.artist ?: nowLabel(np),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.marquee(),
                    )
                }
                PlayButton(ui.state.playback, ui.video, ui.actions, 52)
            }
            if (progress != null) EdgeProgress(progress, Modifier.align(Alignment.BottomCenter))
        }
    }
}
