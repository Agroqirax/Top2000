package nl.agroqirax.top2000.ui.player

import androidx.compose.ui.text.TextStyle
import nl.agroqirax.top2000.ui.components.FitText
import nl.agroqirax.top2000.core.text.SongTitle
import nl.agroqirax.top2000.ui.components.marquee
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import nl.agroqirax.top2000.ui.components.HoldAt
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import nl.agroqirax.top2000.container
import nl.agroqirax.top2000.ui.components.isTv
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.delay
import nl.agroqirax.top2000.ui.newyear.rememberNewYearStage
import nl.agroqirax.top2000.R
import nl.agroqirax.top2000.data.db.TimelineRow
import nl.agroqirax.top2000.data.live.PlaybackStatus
import nl.agroqirax.top2000.data.prefs.ColorSource
import nl.agroqirax.top2000.data.prefs.ThemeMode
import nl.agroqirax.top2000.ui.components.AppIcon
import nl.agroqirax.top2000.ui.components.CoverImage
import nl.agroqirax.top2000.ui.components.CoverSong
import nl.agroqirax.top2000.ui.components.DeltaChip
import nl.agroqirax.top2000.ui.components.TimeFormat
import nl.agroqirax.top2000.ui.components.remoteFocusRing
import nl.agroqirax.top2000.ui.components.tabular
import nl.agroqirax.top2000.ui.theme.LocalAppSettings
import nl.agroqirax.top2000.ui.theme.Top2000Theme
import nl.agroqirax.top2000.ui.theme.rememberCoverSeed

/**
 * Living-room mode: the song on air big enough to read from the couch, on a tablet or a TV.
 * Always dark, coloured after the cover; keeps the screen on and hides the system bars.
 *
 * Works with a remote: the controls (on a TV also the lyrics' timing buttons) are the only things
 * that take focus, play has it to start, and the media keys play and pause. [onExit] is Back and the exit control: on a TV that goes to
 * the rest of the app.
 */
@Composable
fun LivingRoom(
    state: PlayerState,
    /** The app's time (time travel included) in epoch milliseconds. */
    now: () -> Long,
    video: VisualRadioPlayer,
    actions: PlayerActions,
    onExit: () -> Unit,
) {
    val np = state.nowPlaying
    val settings = LocalAppSettings.current
    val seed = rememberCoverSeed(np.coverUrl)
    BackHandler(onBack = onExit)
    ImmersiveAndAwake()
    val playFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { playFocus.requestFocus() } }
    var lyricsOn by rememberSaveable { mutableStateOf(true) }
    val togglePlay = { if (video.on) video.toggle() else actions.toggle() }

    // On a TV the lyrics' timing is set with buttons (elsewhere by tapping the line being sung).
    val context = LocalContext.current
    val lyrics: LyricsViewModel = viewModel { LyricsViewModel(context.container) }
    val lyricsState by lyrics.state.collectAsStateWithLifecycle()
    val canTime = isTv() && lyricsOn && lyricsState.lyrics?.synced == true && lyricsState.anchorMillis != null
    var timingOpen by rememberSaveable { mutableStateOf(false) }
    val closeTiming = {
        timingOpen = false
        runCatching { playFocus.requestFocus() }
    }
    LaunchedEffect(canTime) { if (!canTime && timingOpen) closeTiming() }
    BackHandler(enabled = timingOpen) { closeTiming() }

    Top2000Theme(settings.copy(colorSource = ColorSource.SONG, themeMode = ThemeMode.DARK), seedOverride = seed) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .fillMaxSize()
                .onPreviewKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    val playing = if (video.on) video.active else state.playback != PlaybackStatus.STOPPED
                    when (e.key) {
                        Key.MediaPlayPause -> { togglePlay(); true }
                        Key.MediaPlay -> { if (!playing) togglePlay(); true }
                        Key.MediaPause, Key.MediaStop -> { if (playing) togglePlay(); true }
                        else -> false
                    }
                },
        ) {
            BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                val portrait = maxHeight > maxWidth
                // Designed at 1280 × 720 (landscape) or 720 × 1280 (portrait), scaled to the screen.
                val scale = if (portrait) minOf(maxWidth / 720.dp, maxHeight / 1280.dp) else minOf(maxWidth / 1280.dp, maxHeight / 720.dp)
                val ui = LivingRoomUi(
                    state = state,
                    video = video,
                    actions = actions,
                    lyricsOn = lyricsOn,
                    onLyrics = { lyricsOn = !lyricsOn },
                    timing = if (canTime) {
                        LyricsTiming(timingOpen, lyricsState, lyrics, onToggle = { if (timingOpen) closeTiming() else timingOpen = true })
                    } else {
                        null
                    },
                    onExit = onExit,
                    playFocus = playFocus,
                    s = scale.coerceIn(0.5f, 1.6f),
                    now = now,
                )
                if (portrait) ui.Portrait() else ui.Landscape()
            }
        }
    }
}

/** Keeps the screen on and the system bars hidden (a swipe shows them for a moment). */
@Composable
private fun ImmersiveAndAwake() {
    val view = LocalView.current
    val window = LocalActivity.current?.window
    DisposableEffect(view, window) {
        view.keepScreenOn = true
        val bars = window?.let { WindowCompat.getInsetsController(it, view) }
        bars?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            view.keepScreenOn = false
            bars?.show(WindowInsetsCompat.Type.systemBars())
        }
    }
}

/** Line height as a multiple of the font size, for living-room text (see LivingRoomUi.lineHeight). */
private const val LINE_HEIGHT = 1.3f

private enum class PlaylistRowKind { PLAYED, ON_AIR, NEXT }

/** Setting the lyrics' timing with the remote: [open] shows the buttons under the lyrics. */
private class LyricsTiming(val open: Boolean, val state: LyricsUiState, val vm: LyricsViewModel, val onToggle: () -> Unit)

/** How far one press of Earlier or Later moves the lyrics. */
private const val TIMING_STEP_MS = 250L

private class LivingRoomUi(
    val state: PlayerState,
    val video: VisualRadioPlayer,
    val actions: PlayerActions,
    val lyricsOn: Boolean,
    val onLyrics: () -> Unit,
    /** Null when the lyrics' timing can't be set here (see [LyricsTiming]). */
    val timing: LyricsTiming?,
    val onExit: (() -> Unit)?,
    val playFocus: FocusRequester,
    /** Scale from the design size. */
    val s: Float,
    val now: () -> Long,
) {
    val np get() = state.nowPlaying

    private fun d(v: Int): Dp = (v * s).dp

    /**
     * Line height for text of design size [size] sp. The theme's line heights are fixed, so a
     * scaled-down font (a phone in landscape: about 0.57) would sit in lines far too tall for it.
     */
    private fun lineHeight(size: Int): TextUnit = (size * LINE_HEIGHT * s).sp

    @Composable
    fun Landscape() {
        Box(Modifier.fillMaxSize().padding(horizontal = d(64), vertical = d(36))) {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(d(22))) {
                Row(Modifier.weight(1f).fillMaxWidth().padding(end = d(96)), horizontalArrangement = Arrangement.spacedBy(d(48)), verticalAlignment = Alignment.CenterVertically) {
                    BoxWithConstraints(Modifier.fillMaxHeight().weight(1f, fill = false), contentAlignment = Alignment.Center) {
                        Artwork(maxWidth, maxHeight)
                    }
                    Side(Modifier.weight(1f).fillMaxHeight())
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(d(26))) {
                    Position()
                    Info(Modifier.weight(1f))
                    Controls()
                }
                Progress()
                if (lyricsOn) NextStrip()
            }
            Clock(Modifier.align(Alignment.TopEnd))
        }
    }

    @Composable
    fun Portrait() {
        Column(Modifier.fillMaxSize().padding(horizontal = d(40), vertical = d(40)), verticalArrangement = Arrangement.spacedBy(d(24))) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.weight(1f))
                Clock()
            }
            BoxWithConstraints(Modifier.fillMaxWidth().height(d(520)), contentAlignment = Alignment.Center) {
                Artwork(maxWidth, maxHeight)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(d(20))) {
                Position()
                Info(Modifier.weight(1f))
            }
            Progress()
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) { Controls() }
            Side(Modifier.weight(1f).fillMaxWidth())
        }
    }

    /** The cover, or the visual radio while it's on, as large as fits. */
    @Composable
    private fun Artwork(maxWidth: Dp, maxHeight: Dp) {
        if (video.status != VisualRadioPlayer.Status.OFF) {
            VisualRadioFrame(video, Modifier.width(min(maxWidth, maxHeight * 16f / 9f)))
        } else {
            val side = min(maxWidth, maxHeight)
            CoverImage(np.coverUrl, side, corner = side / 9)
        }
    }

    /** Lyrics, or what's coming up; the New Year countdown either way (nothing's coming up after #1). */
    @Composable
    private fun Side(modifier: Modifier) {
        val newYear by rememberNewYearStage()
        if (lyricsOn || newYear != null) {
            Column(modifier) {
                LyricsContent(Modifier.weight(1f).fillMaxWidth(), livingRoom = true)
                if (timing?.open == true && newYear == null) TimingBar(timing)
            }
        } else {
            Playlist(modifier)
        }
    }

    /**
     * The broadcast around now, filling the height: the last songs played (dimmed), the song on
     * air (highlighted) and as many coming up as fit. Touch can scroll it to see more either way,
     * and it comes back by itself.
     */
    @Composable
    private fun Playlist(modifier: Modifier) {
        BoxWithConstraints(modifier, contentAlignment = Alignment.CenterStart) {
            val rowHeight = d(58)
            val gap = d(4)
            val fits = (maxHeight / (rowHeight + gap)).toInt().coerceAtLeast(1)
            val played = np.justPlayed
            // At rest up to two played songs show, once there's room for a few coming up as well.
            val anchor = played.size - ((fits - 4) / 2).coerceIn(0, 2).coerceAtMost(played.size)
            val rows = buildList {
                played.forEach { add(it to PlaylistRowKind.PLAYED) }
                np.row?.let { add(it to PlaylistRowKind.ON_AIR) }
                np.upNext.forEach { add(it to PlaylistRowKind.NEXT) }
            }
            // Its kind too: about to start, the song on air can also be the first coming up.
            fun key(item: Pair<TimelineRow, PlaylistRowKind>) = "${item.second}${item.first.position}"
            val list = rememberLazyListState(initialFirstVisibleItemIndex = anchor)
            HoldAt(list, anchor, rows.map(::key))
            // Exactly the rows that fit, so none is cut off at rest; centred when there are fewer.
            LazyColumn(
                state = list,
                userScrollEnabled = !isTv(),
                verticalArrangement = Arrangement.spacedBy(gap, Alignment.CenterVertically),
                modifier = Modifier.fillMaxWidth().height(rowHeight * fits + gap * (fits - 1)),
            ) {
                items(rows, key = ::key) { (row, kind) -> PlaylistRow(row, rowHeight, kind) }
            }
        }
    }

    @Composable
    private fun PlaylistRow(row: TimelineRow, height: Dp, kind: PlaylistRowKind) {
        val colors = MaterialTheme.colorScheme
        val content = when (kind) {
            PlaylistRowKind.PLAYED -> colors.onSurfaceVariant.copy(alpha = 0.55f)
            PlaylistRowKind.ON_AIR -> colors.onPrimaryContainer
            PlaylistRowKind.NEXT -> colors.onSurface
        }
        Surface(
            color = if (kind == PlaylistRowKind.ON_AIR) colors.primaryContainer else Color.Transparent,
            contentColor = content,
            shape = RoundedCornerShape(d(16)),
        ) {
            Row(
                Modifier.height(height).padding(horizontal = d(12)),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(d(16)),
            ) {
                Text(row.position.toString(), fontSize = (24 * s).sp, lineHeight = lineHeight(24), fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.bodyLarge.tabular(), modifier = Modifier.width(d(64)))
                CoverImage(row.coverUrl, d(44), corner = d(10), modifier = Modifier.alpha(if (kind == PlaylistRowKind.PLAYED) 0.5f else 1f), song = CoverSong(row.artist, row.title))
                Text(
                    "${row.title} · ${row.artist}",
                    fontSize = (22 * s).sp,
                    lineHeight = lineHeight(22),
                    fontWeight = if (kind == PlaylistRowKind.ON_AIR) FontWeight.ExtraBold else FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                row.plannedTime?.let {
                    Text(
                        TimeFormat.time(it),
                        fontSize = (18 * s).sp,
                        lineHeight = lineHeight(18),
                        style = MaterialTheme.typography.bodyLarge.tabular(),
                        color = if (kind == PlaylistRowKind.NEXT) colors.onSurfaceVariant else content,
                    )
                }
            }
        }
    }

    @Composable
    private fun Position() {
        val position = np.position ?: return
        Text(
            position.toString(),
            fontSize = (100 * s).sp,
            lineHeight = (96 * s).sp,
            fontWeight = FontWeight.Black,
            style = MaterialTheme.typography.displayLarge.tabular(),
            color = MaterialTheme.colorScheme.primary,
        )
    }

    @Composable
    private fun Info(modifier: Modifier) {
        Column(modifier) {
            Text(
                np.title ?: stringResource(R.string.station_name),
                fontSize = (40 * s).sp,
                lineHeight = (46 * s).sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(d(12))) {
                val row = np.row
                val line = listOfNotNull(np.artist ?: nowLabel(np), row?.releaseYear?.toString()).joinToString(" · ")
                Text(line, fontSize = (22 * s).sp, lineHeight = lineHeight(22), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false).marquee())
                // Sized to go with the line it ends.
                if (row != null) DeltaChip(row.position, row.previousPosition, row.isReentry, scale = 1.4f * s)
            }
        }
    }

    @Composable
    private fun Controls() {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(d(26))) {
            Toggle(R.drawable.ic_live_tv, stringResource(if (video.on) R.string.visual_radio_audio_only else R.string.visual_radio_watch), video.on) {
                switchVisualRadio(video, actions)
            }
            PlayButton(state.playback, video, actions, (80 * s).toInt().coerceAtLeast(56), remote = true, focusRequester = playFocus)
            Toggle(R.drawable.ic_music_note, stringResource(R.string.lyrics_title), lyricsOn, onLyrics)
            timing?.let { Toggle(R.drawable.ic_timer, stringResource(R.string.lyrics_timing), it.open, it.onToggle) }
            onExit?.let { exit -> Toggle(R.drawable.ic_fullscreen_exit, stringResource(R.string.living_room_exit), false, exit) }
        }
    }

    @Composable
    private fun Toggle(@DrawableRes icon: Int, label: String, on: Boolean, onClick: () -> Unit) {
        val size = d(64).coerceAtLeast(48.dp)
        FilledTonalIconToggleButton(
            checked = on,
            onCheckedChange = { onClick() },
            modifier = Modifier.remoteFocusRing(CircleShape).size(size),
        ) {
            AppIcon(icon, label, Modifier.size(size * 0.45f))
        }
    }

    /** Earlier and Later move the lyrics a quarter second; the offset learned so far and its reset. */
    @Composable
    private fun TimingBar(timing: LyricsTiming) {
        val first = remember { FocusRequester() }
        val later = remember { FocusRequester() }
        LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
        val offset = timing.state.offsetMs.takeIf { timing.state.sync == LyricsSync.NPO }
        Row(Modifier.padding(top = d(12)), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(d(16))) {
            TimingButton(stringResource(R.string.lyrics_earlier), Modifier.focusRequester(first)) { timing.vm.nudge(TIMING_STEP_MS) }
            TimingButton(stringResource(R.string.lyrics_later), Modifier.focusRequester(later)) { timing.vm.nudge(-TIMING_STEP_MS) }
            if (offset != null) {
                Text(
                    String.format(LocalLocale.current.platformLocale, "%+.2f s", offset / 1000.0),
                    fontSize = (20 * s).sp,
                    lineHeight = lineHeight(20),
                    style = MaterialTheme.typography.bodyLarge.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                // Reset takes itself away: focus goes to its neighbour Later first, or the remote is left with
                // nothing focused and can't move until Back.
                if (offset != 0L) {
                    TimingButton(stringResource(R.string.lyrics_reset_offset)) {
                        runCatching { later.requestFocus() }
                        timing.vm.resetOffset()
                    }
                }
            }
        }
    }

    @Composable
    private fun TimingButton(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
        FilledTonalButton(onClick, modifier.remoteFocusRing(CircleShape)) {
            Text(label, fontSize = (18 * s).sp, lineHeight = lineHeight(18), fontWeight = FontWeight.Bold)
        }
    }

    @Composable
    private fun Progress() {
        val progress = rememberProgress(np.onAir, now) ?: return
        LinearWavyProgressIndicator(progress = progress, modifier = Modifier.fillMaxWidth().height(d(16).coerceAtLeast(10.dp)))
    }

    /** The next three songs, under the lyrics; touch can scroll on to later ones (it comes back by itself). */
    @Composable
    private fun NextStrip() {
        val next = np.upNext
        if (next.isEmpty()) return
        val gap = d(16)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(gap)) {
            Text(stringResource(R.string.living_room_next).uppercase(), fontSize = (16 * s).sp, lineHeight = lineHeight(16), fontWeight = FontWeight.ExtraBold, letterSpacing = (1 * s).sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            BoxWithConstraints(Modifier.weight(1f)) {
                val shown = next.size.coerceAtMost(3)
                val width = (maxWidth - gap * (shown - 1)) / shown
                val list = rememberLazyListState()
                HoldAt(list, 0, next.map { it.position })
                LazyRow(state = list, userScrollEnabled = !isTv(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    items(next, key = { it.position }) { row -> NextCard(row, Modifier.width(width)) }
                }
            }
        }
    }

    @Composable
    private fun NextCard(row: TimelineRow, modifier: Modifier) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(d(20)), modifier = modifier) {
            Row(Modifier.padding(horizontal = d(16), vertical = d(12)), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(d(14))) {
                CoverImage(row.coverUrl, d(44), corner = d(12), song = CoverSong(row.artist, row.title))
                Column(Modifier.weight(1f)) {
                    val prefix = "${row.position} · "
                    FitText(prefix + row.title, prefix + SongTitle.short(row.title), TextStyle(fontSize = (18 * s).sp, lineHeight = lineHeight(18), fontWeight = FontWeight.Bold))
                    val time = row.plannedTime?.let { " · " + TimeFormat.time(it) }.orEmpty()
                    Text(row.artist + time, fontSize = (15 * s).sp, lineHeight = lineHeight(15), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.marquee())
                }
            }
        }
    }

    @Composable
    private fun Clock(modifier: Modifier = Modifier) {
        var t by remember { mutableLongStateOf(now()) }
        LaunchedEffect(Unit) {
            while (true) {
                t = now()
                delay(5_000)
            }
        }
        Text(TimeFormat.time(t / 1000), fontSize = (26 * s).sp, lineHeight = lineHeight(26), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge.tabular(), modifier = modifier)
    }
}
