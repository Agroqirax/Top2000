package nl.agroqirax.top2000.ui.live

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import java.util.Locale
import kotlinx.coroutines.delay
import nl.agroqirax.top2000.R
import nl.agroqirax.top2000.container
import nl.agroqirax.top2000.core.schedule.Schedule
import nl.agroqirax.top2000.data.prefs.ColorSource
import nl.agroqirax.top2000.ui.components.AppIcon
import nl.agroqirax.top2000.ui.components.TimeFormat
import nl.agroqirax.top2000.ui.components.TrackRow
import nl.agroqirax.top2000.ui.components.bottomWithOverlay
import nl.agroqirax.top2000.ui.components.dpadScroll
import nl.agroqirax.top2000.ui.newyear.rememberNewYearStage
import nl.agroqirax.top2000.ui.player.LyricsContent
import nl.agroqirax.top2000.ui.player.LyricsViewModel
import nl.agroqirax.top2000.ui.player.PlayerActions
import nl.agroqirax.top2000.ui.player.PlayerPanel
import nl.agroqirax.top2000.ui.player.PlayerState
import nl.agroqirax.top2000.ui.player.VisualRadioPlayer
import nl.agroqirax.top2000.ui.theme.LocalAppSettings
import nl.agroqirax.top2000.ui.theme.Top2000Theme
import nl.agroqirax.top2000.ui.theme.rememberCoverSeed

/** The space between the page's cards, and beside them. */
private val GAP = 16.dp

/** How much of what's below the player shows under it on a phone, so it's clear the page goes on. */
private val PEEK = 148.dp

/** The lyrics card's height while there are lyrics. */
private val LYRICS_CARD_HEIGHT = 320.dp

/**
 * The Live page: the player, with cards about the broadcast. All year round it shows what NPO
 * Radio 2 plays now, coloured after the cover.
 *
 * Phones: one scrolling page, the player filling most of the screen and the cards (lyrics, what's
 * next) below it. Landscape and large screens: the player on the left, the cards on
 * the right. In a pane beside a song it's as on a phone.
 */
@Composable
fun LiveScreen(
    player: PlayerState,
    /** The app's time (time travel included) in epoch milliseconds. */
    now: () -> Long,
    video: VisualRadioPlayer,
    /** The full-screen lyrics or living-room mode is over this page, and shows the video. */
    videoElsewhere: Boolean,
    actions: PlayerActions,
    lyrics: LyricsViewModel,
    onOpenLyrics: () -> Unit,
    onLivingRoom: () -> Unit,
    onOpenList: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val context = LocalContext.current
    val vm: LiveViewModel = viewModel { LiveViewModel(context.container) }
    val state by vm.state.collectAsStateWithLifecycle()
    val seed = rememberCoverSeed(player.nowPlaying.coverUrl)
    val newYear by rememberNewYearStage()

    Top2000Theme(LocalAppSettings.current.copy(colorSource = ColorSource.SONG), seedOverride = seed) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(stringResource(R.string.app_name), fontWeight = FontWeight.Black) },
                    actions = {
                        IconButton(onClick = onOpenSearch) { AppIcon(R.drawable.ic_search, stringResource(R.string.action_search)) }
                        IconButton(onClick = onOpenSettings) { AppIcon(R.drawable.ic_settings, stringResource(R.string.nav_settings)) }
                    },
                )
            },
        ) { padding ->
            BoxWithConstraints(Modifier.padding(top = padding.calculateTopPadding()).fillMaxSize()) {
                val bottom = padding.bottomWithOverlay(GAP)
                val sideBySide = maxWidth >= 840.dp || (maxWidth >= 600.dp && maxWidth > maxHeight)
                val list = rememberLazyListState()
                // Everything but the player: in the same list as it, or in one of its own.
                val cards: LazyListScope.() -> Unit = {
                    liveCards(state, player, lyrics, newYear != null, actions, vm, onOpenLyrics, onOpenList)
                }
                if (sideBySide) {
                    Row(Modifier.fillMaxSize().padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                        PlayerPanel(
                            player, now, video, actions, onLivingRoom,
                            Modifier.weight(0.45f).fillMaxHeight().padding(bottom = bottom),
                            videoElsewhere,
                        )
                        LazyColumn(
                            state = list,
                            contentPadding = PaddingValues(bottom = bottom),
                            verticalArrangement = Arrangement.spacedBy(GAP),
                            modifier = Modifier.weight(0.55f).fillMaxHeight().dpadScroll(list),
                            content = cards,
                        )
                    }
                } else {
                    // As tall as the cover at full width needs, but never the whole screen.
                    val playerHeight = min(maxHeight - PEEK, maxWidth + PLAYER_BESIDES_COVER).coerceAtLeast(320.dp)
                    LazyColumn(
                        state = list,
                        contentPadding = PaddingValues(start = GAP, end = GAP, bottom = bottom),
                        verticalArrangement = Arrangement.spacedBy(GAP),
                        modifier = Modifier.fillMaxSize().dpadScroll(list),
                    ) {
                        item(key = "player") {
                            PlayerPanel(
                                player, now, video, actions, onLivingRoom,
                                Modifier.fillMaxWidth().height(playerHeight).padding(horizontal = 8.dp),
                                videoElsewhere,
                            )
                        }
                        cards()
                    }
                }
            }
        }
    }
}

/** About how tall the player is without its cover: the label, song, progress and controls. */
private val PLAYER_BESIDES_COVER = 230.dp

/** The cards below (or beside) the player; which ones depends on where in the season it is. */
private fun LazyListScope.liveCards(
    state: LiveState,
    player: PlayerState,
    lyrics: LyricsViewModel,
    newYear: Boolean,
    actions: PlayerActions,
    vm: LiveViewModel,
    onOpenLyrics: () -> Unit,
    onOpenList: () -> Unit,
) {
    val np = player.nowPlaying
    val edition = state.edition
    // Days before it starts, the countdown is the news; the rest of the year it can wait.
    val start = edition?.plannedStart
    if (state.phase == Schedule.Phase.BEFORE && edition != null && start != null) {
        item(key = "countdown") {
            CountdownCard(
                title = stringResource(R.string.live_starts_in, edition.year),
                target = start,
                caption = stringResource(R.string.live_starts_at, TimeFormat.dayTime(start)),
            )
        }
    }
    // After #1 no song is on air: that's when the New Year countdown shows there.
    if (np.hasSong || newYear) {
        item(key = "lyrics") { LyricsCard(lyrics, newYear, onOpenLyrics) }
    }
    if (state.phase == Schedule.Phase.LIVE && np.upNext.isNotEmpty()) {
        item(key = "next") {
            SectionCard(stringResource(R.string.live_up_next), action = stringResource(R.string.live_open_list), onAction = onOpenList) {
                np.upNext.take(3).forEach { row ->
                    TrackRow(row, onClick = { actions.openSong(row.trackId) }, onToggleFavorite = { vm.toggleFavorite(row) })
                }
            }
        }
    }
    state.nextBroadcastStart?.let { target ->
        item(key = "nextBroadcast") {
            CountdownCard(
                title = stringResource(R.string.live_next_broadcast),
                target = target,
                caption = stringResource(R.string.live_next_broadcast_caption),
            )
        }
    }
    if (state.phase == Schedule.Phase.AFTER || state.phase == Schedule.Phase.UNSCHEDULED) {
        state.numberOne?.let { one ->
            item(key = "one") {
                SectionCard(stringResource(R.string.live_number_one, one.year)) {
                    TrackRow(one, onClick = { actions.openSong(one.trackId) }, onToggleFavorite = { vm.toggleFavorite(one) }, showTime = false)
                }
            }
        }
    }
}

/**
 * The lyrics of the song on air, following along; tapping it opens them full screen. Without
 * lyrics it's only as tall as saying so takes. [newYear]: the countdown to midnight has their place.
 */
@Composable
private fun LyricsCard(vm: LyricsViewModel, newYear: Boolean, onOpen: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val missing = !newYear && !state.loading && state.lyrics == null
    Card(
        onClick = onOpen,
        enabled = !missing,
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
            disabledContentColor = MaterialTheme.colorScheme.onSurface,
        ),
        // Changes height when the next song has no lyrics: smoothly, as the cards below move along.
        modifier = Modifier.fillMaxWidth().animateContentSize(),
    ) {
        Row(Modifier.padding(start = 24.dp, end = 20.dp, top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                // The countdown has its own title.
                if (newYear) "" else stringResource(R.string.lyrics_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            if (!missing) AppIcon(R.drawable.ic_fullscreen, stringResource(R.string.lyrics_fullscreen))
        }
        if (missing) {
            Text(
                stringResource(if (state.failed) R.string.lyrics_failed else R.string.lyrics_none),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 16.dp),
            )
        } else {
            LyricsContent(vm, Modifier.fillMaxWidth().height(LYRICS_CARD_HEIGHT), preview = true)
        }
    }
}

/** A titled card of songs, with an optional button beside the title. */
@Composable
private fun SectionCard(title: String, action: String? = null, onAction: () -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = MaterialTheme.shapes.extraLarge,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 16.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            if (action != null) TextButton(onClick = onAction) { Text(action) }
        }
        content()
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun CountdownCard(title: String, target: Long, caption: String) {
    // Ticks every second on its own, on the second, so the rest of the screen needn't.
    val clock = LocalContext.current.container.clock
    var seconds by remember(target) { mutableLongStateOf(target - clock.now()) }
    LaunchedEffect(target) {
        while (true) {
            seconds = target - clock.now()
            delay(1_000 - System.currentTimeMillis() % 1_000)
        }
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        shape = MaterialTheme.shapes.extraLarge,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(24.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                countdownText(seconds),
                // Tabular digits: the text doesn't jitter as the seconds change.
                style = MaterialTheme.typography.displaySmall.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Black,
                maxLines = 1,
            )
            Text(caption, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** "19 d 23:12:05", or "23:12:05" on the last day. */
@Composable
private fun countdownText(seconds: Long): String {
    val s = seconds.coerceAtLeast(0)
    val clock = String.format(Locale.ROOT, "%02d:%02d:%02d", s % 86_400 / 3_600, s % 3_600 / 60, s % 60)
    val days = s / 86_400
    return if (days > 0) stringResource(R.string.countdown_days, days, clock) else clock
}
