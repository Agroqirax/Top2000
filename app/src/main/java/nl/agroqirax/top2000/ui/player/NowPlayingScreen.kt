package nl.agroqirax.top2000.ui.player

import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import nl.agroqirax.top2000.ui.components.SWIPE_VELOCITY
import nl.agroqirax.top2000.ui.components.FitText
import nl.agroqirax.top2000.core.text.SongTitle
import nl.agroqirax.top2000.ui.components.marquee
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabIndicatorScope
import androidx.compose.material3.TabPosition
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.graphics.lerp
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.toSize
import androidx.compose.runtime.Stable
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.PlayerSurface
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import nl.agroqirax.top2000.ui.newyear.rememberNewYearStage
import nl.agroqirax.top2000.R
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import nl.agroqirax.top2000.data.live.NowPlaying
import nl.agroqirax.top2000.data.live.PlaybackStatus
import nl.agroqirax.top2000.data.prefs.ColorSource
import nl.agroqirax.top2000.ui.components.AppIcon
import nl.agroqirax.top2000.ui.components.CoverImage
import nl.agroqirax.top2000.ui.components.DeltaChip
import nl.agroqirax.top2000.ui.components.EmptyState
import nl.agroqirax.top2000.ui.components.pullDownToDismiss
import nl.agroqirax.top2000.ui.components.TimeFormat
import nl.agroqirax.top2000.ui.components.tabular
import nl.agroqirax.top2000.ui.list.LiveListContent
import nl.agroqirax.top2000.core.schedule.Schedule
import nl.agroqirax.top2000.ui.song.SongAbout
import nl.agroqirax.top2000.ui.theme.LocalAppSettings
import nl.agroqirax.top2000.ui.theme.Top2000Theme
import nl.agroqirax.top2000.ui.theme.rememberCoverSeed

enum class PlayerTab(@param:StringRes val label: Int) {
    LIST(R.string.player_tab_list),
    LYRICS(R.string.lyrics_title),
    ABOUT(R.string.player_tab_about),
}

/** What the player's buttons do; the same for the full-screen player and living-room mode. */
class PlayerActions(
    val toggle: () -> Unit,
    val toggleFavorite: () -> Unit,
    /** Opens a song's page (and closes the player). */
    val openSong: (String) -> Unit,
    /** Opens an artist's page (and closes the player). */
    val openArtist: (String) -> Unit,
    /** Starts the audio stream, e.g. when the visual radio stops. */
    val playAudio: () -> Unit,
)

/**
 * The full-screen player, opened from the mini player. Coloured after the cover.
 *
 * Phones: the player with a card of tabs (List, Lyrics, About) at the bottom; picking a tab
 * shrinks the player to one row and the card takes the rest. Landscape and large screens: the
 * player on the left, the card (on List to start) on the right.
 *
 * Gestures: pull the player down to close it; swipe the card up to open it and down to close it
 * again (phones); swipe sideways in the card to switch tabs.
 */
@Composable
fun NowPlayingScreen(
    state: PlayerState,
    /** The app's time (time travel included) in epoch milliseconds. */
    now: () -> Long,
    video: VisualRadioPlayer,
    actions: PlayerActions,
    onClose: () -> Unit,
    onLivingRoom: () -> Unit,
) {
    val np = state.nowPlaying
    val settings = LocalAppSettings.current
    val seed = rememberCoverSeed(np.coverUrl)
    Top2000Theme(settings.copy(colorSource = ColorSource.SONG), seedOverride = seed) {
        var tab by rememberSaveable { mutableStateOf<PlayerTab?>(null) }
        BackHandler(onBack = onClose)
        Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxSize().pullDownToDismiss(onClose)) {
            BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                val wide = maxWidth > maxHeight || maxWidth >= 840.dp
                Column(Modifier.fillMaxSize()) {
                    TopBar(np, video, actions, onClose, onLivingRoom)
                    if (wide) {
                        Row(Modifier.weight(1f).padding(start = 24.dp, end = 16.dp, bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                            PlayerPanel(state, now, video, actions, Modifier.weight(0.42f).fillMaxHeight())
                            TabCard(tab ?: PlayerTab.LIST, { tab = it }, {}, np, actions, Modifier.weight(0.58f).fillMaxHeight())
                        }
                    } else {
                        if (tab != null) BackHandler { tab = null }
                        PhoneTabs(tab, { tab = it }, state, now, video, actions, onClose, Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/**
 * Phones: the full player with the tab row below it, or, with a tab open, the compact player
 * over the open card. Switching animates one [progress] from 0 (closed) to 1 (open): the card
 * grows from its tab row while the full player, kept at its own size so it doesn't reflow, is
 * cut off above the card and fades out, and the compact player fades in. Dragging the card up or
 * down moves [progress] with the finger; let go, it opens or closes, whichever is nearer or it was
 * flung towards.
 */
@Composable
@OptIn(UnstableApi::class)
private fun PhoneTabs(
    tab: PlayerTab?,
    onTab: (PlayerTab?) -> Unit,
    state: PlayerState,
    now: () -> Long,
    video: VisualRadioPlayer,
    actions: PlayerActions,
    onClose: () -> Unit,
    modifier: Modifier,
) {
    val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    // 0 closed, 1 open. Read in layout and drawing only, apart from the two flags below.
    var progress by remember { mutableFloatStateOf(if (tab != null) 1f else 0f) }
    var dragging by remember { mutableStateOf(false) }
    // How fast (progress per second) the card was let go: the spring carries on from there.
    val releaseVelocity = remember { floatArrayOf(0f) }
    LaunchedEffect(tab != null, dragging) {
        if (dragging) return@LaunchedEffect
        val velocity = releaseVelocity[0].also { releaseVelocity[0] = 0f }
        // Clamped: overshooting past closed would drop the compact player for a frame or two.
        animate(progress, if (tab != null) 1f else 0f, velocity, spatial) { value, _ -> progress = value.coerceIn(0f, 1f) }
    }
    // Composed while shown, dragged or animating.
    val fullShown by remember { derivedStateOf { progress < 1f } }
    // Also as soon as a tab is opened (tapped), before [progress] moves: the card then already shows
    // the tab, and measured without the compact player it would count as the closed card's height.
    val opening by remember { derivedStateOf { progress > 0f } }
    val compactShown = tab != null || opening
    // While closing, the card keeps showing the tab it had as it shrinks; dragged open, it shows it again.
    var lastTab by remember { mutableStateOf(tab) }
    SideEffect { if (tab != null) lastTab = tab }
    val shown = tab ?: (lastTab ?: PlayerTab.LIST).takeIf { compactShown }
    // The visual radio is drawn once, over both players' (empty) video frames, and moves from one
    // frame to the other with the animation: handing the video to the other frame's own view
    // left both black for a moment.
    val frames = remember { VideoFrames() }

    val closedCardFallback = with(LocalDensity.current) { CLOSED_CARD_HEIGHT.roundToPx() }
    val compactFallback = with(LocalDensity.current) { COMPACT_PLAYER_HEIGHT.roundToPx() }
    val closedCard = remember { intArrayOf(0) }
    // How far the card's top moves from closed to open, in pixels: what a drag is measured against.
    val travel = remember { intArrayOf(1) }
    val currentTab by rememberUpdatedState(tab)
    val currentOnTab by rememberUpdatedState(onTab)
    val cardDrag = Modifier.pointerInput(Unit) {
        val fling = SWIPE_VELOCITY.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val tracker = VelocityTracker().apply { addPointerInputChange(down) }
            var over = 0f
            // Content that scrolls (the list, lyrics) takes a drag first, as the pager does sideways.
            val start = awaitVerticalTouchSlopOrCancellation(down.id) { change, overSlop ->
                // Pulled down while closed: the whole player's, which follows the finger down to close.
                if (currentTab == null && progress <= 0f && overSlop > 0f) return@awaitVerticalTouchSlopOrCancellation
                change.consume()
                over = overSlop
            } ?: return@awaitEachGesture
            dragging = true
            fun follow(dy: Float) {
                progress = (progress - dy / travel[0]).coerceIn(0f, 1f)
            }
            tracker.addPointerInputChange(start)
            follow(over)
            val ended = verticalDrag(start.id) { change ->
                tracker.addPointerInputChange(change)
                follow(change.positionChange().y)
                change.consume()
            }
            val velocity = if (ended) tracker.calculateVelocity().y else 0f
            val open = when {
                velocity < -fling -> true
                velocity > fling -> false
                else -> progress > 0.5f
            }
            releaseVelocity[0] = -velocity / travel[0]
            if (open && currentTab == null) currentOnTab(lastTab ?: PlayerTab.LIST)
            if (!open && currentTab != null) currentOnTab(null)
            dragging = false
        }
    }
    Layout(
        contents = listOf(
            {
                if (fullShown) {
                    PlayerPanel(state, now, video, actions, Modifier.padding(horizontal = 24.dp), videoSurface = false, videoAnchor = frames.full)
                }
            },
            {
                if (compactShown) {
                    CompactPlayer(state, now, video, actions, onExpand = { onTab(null) }, Modifier.padding(horizontal = 12.dp), videoSurface = false, videoAnchor = frames.compact)
                }
            },
            {
                TabCard(shown, onTab, { onTab(null) }, state.nowPlaying, actions, Modifier.padding(12.dp).then(cardDrag))
            },
            {
                if (video.status != VisualRadioPlayer.Status.OFF) {
                    video.player?.let { player ->
                        // Tapping the small video opens the player, like the rest of the compact player.
                        val tap = Modifier.clickable(
                            interactionSource = null,
                            indication = null,
                            enabled = tab != null,
                            onClick = { onTab(null) },
                        )
                        Box(
                            Modifier
                                .onSizeChanged { video.setViewport(it.width, it.height) }
                                .clip(RoundedCornerShape(24.dp))
                                .then(tap),
                        ) {
                            PlayerSurface(player, Modifier.fillMaxSize(), surfaceType = SURFACE_TYPE_TEXTURE_VIEW)
                            // The frame below has one too, but the video's view may cover it.
                            if (video.status == VisualRadioPlayer.Status.LOADING) {
                                LoadingIndicator(color = Color.White, modifier = Modifier.align(Alignment.Center))
                            }
                        }
                    }
                }
            },
        ),
        modifier = modifier.fillMaxWidth().then(frames.origin),
    ) { (fullM, compactM, cardM, videoM), constraints ->
        val w = constraints.maxWidth
        val h = constraints.maxHeight
        val p = progress.coerceIn(0f, 1f)
        val compact = compactM.firstOrNull()?.measure(Constraints(minWidth = w, maxWidth = w, maxHeight = h))
        val card = if (compact == null) {
            // At rest with the tab row only: its height is where the card closes to.
            cardM.first().measure(Constraints(minWidth = w, maxWidth = w, maxHeight = h)).also {
                closedCard[0] = it.height
                // Until the compact player was measured (dragged open for the first time): about.
                if (travel[0] <= 1) travel[0] = (h - compactFallback - it.height).coerceAtLeast(1)
            }
        } else {
            val closed = closedCard[0].takeIf { it > 0 } ?: closedCardFallback
            val open = (h - compact.height).coerceAtLeast(closed)
            travel[0] = (open - closed).coerceAtLeast(1)
            val height = closed + ((open - closed) * p).roundToInt()
            cardM.first().measure(Constraints.fixed(w, height))
        }
        val closed = closedCard[0].takeIf { it > 0 } ?: card.height
        val full = fullM.firstOrNull()?.measure(Constraints.fixed(w, (h - closed).coerceAtLeast(0)))
        val top = (h - card.height).toFloat()
        val videoRect = frames.at(full != null, compact != null, p)
        val videoPlaced = videoRect?.let { r ->
            videoM.firstOrNull()?.measure(Constraints.fixed(r.width.roundToInt().coerceAtLeast(1), r.height.roundToInt().coerceAtLeast(1)))
        }
        layout(w, h) {
            full?.placeWithLayer(0, 0) {
                alpha = 1f - (p / FADE_SPLIT).coerceIn(0f, 1f)
                clip = true
                shape = GenericShape { size, _ -> addRect(Rect(0f, 0f, size.width, top)) }
            }
            compact?.placeWithLayer(0, 0) { alpha = ((p - FADE_SPLIT) / (1f - FADE_SPLIT)).coerceIn(0f, 1f) }
            // Under the card, which grows over the big player's frame.
            if (videoRect != null) videoPlaced?.place(videoRect.left.roundToInt(), videoRect.top.roundToInt())
            card.place(0, h - card.height)
        }
    }
}

/**
 * Where the big and the compact player's video frames are, relative to [PhoneTabs]' layout
 * ([origin]), so the one video can be drawn over them, or between them while they morph.
 */
@Stable
private class VideoFrames {
    private var originInRoot by mutableStateOf(Offset.Zero)
    private var fullInRoot by mutableStateOf<Rect?>(null)
    private var compactInRoot by mutableStateOf<Rect?>(null)

    val origin = Modifier.onGloballyPositioned { originInRoot = it.positionInRoot() }
    val full = Modifier.onGloballyPositioned { fullInRoot = it.rectInRoot() }
    val compact = Modifier.onGloballyPositioned { compactInRoot = it.rectInRoot() }

    /** The video's place at [progress] (0: big player, 1: compact player), or null before either was laid out. */
    fun at(fullShown: Boolean, compactShown: Boolean, progress: Float): Rect? {
        val f = fullInRoot.takeIf { fullShown }
        val c = compactInRoot.takeIf { compactShown }
        val r = if (f != null && c != null) lerp(f, c, progress) else f ?: c
        return r?.translate(-originInRoot)
    }

    // Not boundsInRoot: that's clipped, and the big player is clipped above the card as it grows.
    private fun LayoutCoordinates.rectInRoot() = Rect(positionInRoot(), size.toSize())
}

/** Where the full player has faded out and the compact one starts to fade in. */
private const val FADE_SPLIT = 0.35f

/** The tab row (48 dp) and the card's padding: only used until the closed card was measured. */
private val CLOSED_CARD_HEIGHT = 72.dp

/** About the compact player's height: only used until it was first measured. */
private val COMPACT_PLAYER_HEIGHT = 96.dp

@Composable
private fun TopBar(np: NowPlaying, video: VisualRadioPlayer, actions: PlayerActions, onClose: () -> Unit, onLivingRoom: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onClose) { AppIcon(R.drawable.ic_expand_more, stringResource(R.string.player_close)) }
        Text(
            nowLabel(np),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        VisualRadioToggle(video, actions)
        IconButton(onClick = onLivingRoom) { AppIcon(R.drawable.ic_fullscreen, stringResource(R.string.living_room_open)) }
    }
}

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
 * Cover (or the visual radio), what's on, progress and the controls. When there's little height
 * (a phone in landscape), the square cover moves beside the song info so it stays big enough to
 * see. The visual radio is wide, so it stays on top with the info below it.
 */
@Composable
private fun PlayerPanel(
    state: PlayerState,
    now: () -> Long,
    video: VisualRadioPlayer,
    actions: PlayerActions,
    modifier: Modifier,
    videoSurface: Boolean = true,
    videoAnchor: Modifier = Modifier,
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
            val videoOn = video.status != VisualRadioPlayer.Status.OFF
            if (short && !videoOn) {
                Row(Modifier.weight(1f).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Artwork(np, video, Modifier.weight(1f).fillMaxHeight(), videoSurface, videoAnchor)
                    StackedSongInfo(np, actions, Modifier.weight(1f))
                }
            } else {
                Artwork(np, video, Modifier.weight(1f).fillMaxWidth(), videoSurface, videoAnchor)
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
            Controls(state, video, actions, if (short) 64 else 80)
        }
    }
}

/** The cover, or the visual radio while it's on, as large as fits in [modifier]. */
@Composable
private fun Artwork(np: NowPlaying, video: VisualRadioPlayer, modifier: Modifier, videoSurface: Boolean = true, videoAnchor: Modifier = Modifier) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        if (video.status != VisualRadioPlayer.Status.OFF) {
            VisualRadioFrame(video, Modifier.widthIn(max = min(maxWidth, maxHeight * 16f / 9f)).then(videoAnchor), surface = videoSurface)
        } else {
            val side = min(min(maxWidth, maxHeight), 440.dp)
            if (side >= 48.dp) CoverImage(np.coverUrl, side, corner = side / 9)
        }
    }
}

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

@Composable
private fun Controls(state: PlayerState, video: VisualRadioPlayer, actions: PlayerActions, playSize: Int) {
    val np = state.nowPlaying
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        IconToggleButton(checked = state.isFavorite, onCheckedChange = { actions.toggleFavorite() }, enabled = np.trackId != null) {
            AppIcon(
                if (state.isFavorite) R.drawable.ic_favorite_filled else R.drawable.ic_favorite,
                stringResource(if (state.isFavorite) R.string.action_unfavorite else R.string.action_favorite),
            )
        }
        PlayButton(state.playback, video, actions, playSize)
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

/** The player in one row, above an open tab on phones; tapping it brings the whole player back. */
@Composable
private fun CompactPlayer(
    state: PlayerState,
    now: () -> Long,
    video: VisualRadioPlayer,
    actions: PlayerActions,
    onExpand: () -> Unit,
    modifier: Modifier,
    videoSurface: Boolean = true,
    videoAnchor: Modifier = Modifier,
) {
    val np = state.nowPlaying
    val progress = rememberProgress(np.onAir, now)
    Surface(onClick = onExpand, shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = modifier.fillMaxWidth()) {
        Column {
            Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (video.status != VisualRadioPlayer.Status.OFF) {
                    VisualRadioFrame(video, Modifier.width(96.dp).then(videoAnchor), surface = videoSurface)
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

/**
 * The card with List, Lyrics and About. [selected] null: only the tab row (phones, before a tab
 * is picked). [onReselect]: the open tab was tapped again.
 *
 * Once a tab is open, the pager alone decides which tab shows: a tap scrolls it (a quicker tap
 * takes over from a scroll still going), a swipe drags it, and [onSelect] hears where it stops.
 * Nothing scrolls it in response to [selected]: that went round in circles with quick taps.
 */
@Composable
private fun TabCard(
    selected: PlayerTab?,
    onSelect: (PlayerTab) -> Unit,
    onReselect: () -> Unit,
    np: NowPlaying,
    actions: PlayerActions,
    modifier: Modifier,
) {
    // Only while a tab is open: opening one again starts the pager on it, without scrolling there.
    val pager = if (selected != null) rememberPagerState(selected.ordinal) { PlayerTab.entries.size } else null
    val scope = rememberCoroutineScope()
    if (pager != null) {
        val select by rememberUpdatedState(onSelect)
        val current by rememberUpdatedState(selected)
        // Where it comes to rest. A scroll cut short by the next tap may briefly count as resting
        // on the tab in between; the last tap's scroll goes on regardless and reports its tab last.
        // Not the tab it starts on: shown while the card is dragged open, that one isn't open yet.
        LaunchedEffect(pager) {
            snapshotFlow { pager.settledPage }.collect { page ->
                PlayerTab.entries[page].takeIf { it != current }?.let(select)
            }
        }
    }
    val tap = { t: PlayerTab ->
        when {
            pager == null -> onSelect(t)
            t == selected && !pager.isScrollInProgress -> onReselect()
            else -> {
                onSelect(t)
                // Not tied to [selected] (as a LaunchedEffect would be): the next tap's scroll
                // replaces this one rather than cancelling it and leaving the pager halfway.
                scope.launch { pager.animateScrollToPage(t.ordinal) }
            }
        }
    }
    Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = modifier) {
        Column {
            PrimaryTabRow(
                selectedTabIndex = selected?.ordinal ?: 0,
                containerColor = Color.Transparent,
                indicator = {
                    if (pager != null) TabRowDefaults.PrimaryIndicator(Modifier.followPager(this, pager), width = Dp.Unspecified)
                },
                divider = { if (selected != null) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant) },
                // Edge to edge: the card's rounded clip shapes the outer tabs' touch feedback.
            ) {
                val on = TabRowDefaults.primaryContentColor
                val off = MaterialTheme.colorScheme.onSurfaceVariant
                PlayerTab.entries.forEach { t ->
                    // How much this tab is the one shown (1 when it is), following the pager while
                    // it's swiped or scrolls after a tap, so the label changes with the indicator.
                    val shown = pager?.let { (1f - abs(it.currentPage + it.currentPageOffsetFraction - t.ordinal)).coerceIn(0f, 1f) } ?: 0f
                    Tab(
                        selected = t == selected,
                        onClick = { tap(t) },
                        text = {
                            // The colour set here, not through the tab: the tab would animate each
                            // change, trailing behind the finger.
                            Text(
                                stringResource(t.label),
                                color = lerp(off, on, shown),
                                fontWeight = if (shown > 0.5f) FontWeight.Bold else FontWeight.Medium,
                            )
                        },
                        unselectedContentColor = off,
                    )
                }
            }
            if (pager != null) {
                val newYear by rememberNewYearStage()
                // Swipe left for the next tab, right for the previous one; the content follows the
                // finger. Only the tab on screen (and, mid-swipe, the next one) is composed.
                HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), key = { it }) { page ->
                    Box(Modifier.fillMaxSize()) {
                        when (PlayerTab.entries[page]) {
                            // Outside the Top 2000 it's NPO Radio 2's own programme and songs.
                            PlayerTab.LIST -> if (np.phase == Schedule.Phase.LIVE) {
                                LiveListContent(np.edition?.year, actions.openSong)
                            } else {
                                RadioListContent(actions.openSong)
                            }
                            // After #1 no song is on air: that's when the New Year countdown shows there.
                            PlayerTab.LYRICS -> if (np.hasSong || newYear != null) {
                                LyricsContent(Modifier.fillMaxSize())
                            } else {
                                Empty(R.drawable.ic_music_note, R.string.lyrics_title, R.string.lyrics_none)
                            }
                            PlayerTab.ABOUT -> {
                                val trackId = np.trackId
                                if (trackId != null) SongAbout(trackId) else Empty(R.drawable.ic_info, R.string.player_tab_about, R.string.player_about_none)
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * The tab indicator following [pager] while it's dragged: it stretches towards the tab it's
 * heading for (the leading edge moves first, the trailing edge catches up) and settles under it.
 */
private fun Modifier.followPager(scope: TabIndicatorScope, pager: PagerState): Modifier = with(scope) {
    this@followPager.tabIndicatorLayout { measurable, constraints, tabs ->
    val position = (pager.currentPage + pager.currentPageOffsetFraction).coerceIn(0f, tabs.lastIndex.toFloat())
    val from = position.toInt().coerceAtMost((tabs.lastIndex - 1).coerceAtLeast(0))
    val a = tabs[from]
    val b = tabs.getOrElse(from + 1) { a }
    val p = position - from
    // Under the tab's text, as the indicator is when it rests.
    fun TabPosition.start() = left + (width - contentWidth) / 2
    fun TabPosition.end() = start() + contentWidth
    val start = lerp(a.start(), b.start(), p * p)
    val end = lerp(a.end(), b.end(), 1 - (1 - p) * (1 - p))
    val width = (end - start).roundToPx().coerceAtLeast(0)
    val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
    layout(constraints.maxWidth, maxOf(placeable.height, constraints.minHeight)) {
        placeable.place(start.roundToPx(), 0)
    }
    }
}

@Composable
private fun Empty(icon: Int, @StringRes title: Int, @StringRes body: Int) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        EmptyState(icon, stringResource(title), stringResource(body))
    }
}
