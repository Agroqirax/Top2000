package nl.agroqirax.top2000.ui.live

import nl.agroqirax.top2000.ui.components.marquee
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.draw.clip
import nl.agroqirax.top2000.ui.components.dpadScroll
import nl.agroqirax.top2000.ui.components.isTv

import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import java.util.Locale
import kotlinx.coroutines.delay
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.LaunchedEffect
import nl.agroqirax.top2000.ui.player.nowLabel
import nl.agroqirax.top2000.ui.components.bottomWithOverlay
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import nl.agroqirax.top2000.R
import nl.agroqirax.top2000.container
import nl.agroqirax.top2000.ui.player.rememberProgress
import nl.agroqirax.top2000.core.schedule.Schedule
import nl.agroqirax.top2000.data.live.NowPlaying
import nl.agroqirax.top2000.data.repo.SyncOutcome
import nl.agroqirax.top2000.ui.components.AppIcon
import nl.agroqirax.top2000.ui.components.CoverImage
import nl.agroqirax.top2000.ui.components.DeltaChip
import nl.agroqirax.top2000.ui.components.PositionNumber
import nl.agroqirax.top2000.ui.components.TimeFormat
import nl.agroqirax.top2000.ui.components.TrackRow

@Composable
fun LiveScreen(
    onOpenSong: (String) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val context = LocalContext.current
    val vm: LiveViewModel = viewModel { LiveViewModel(context.container) }
    val state by vm.state.collectAsStateWithLifecycle()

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
        val pull = rememberPullToRefreshState()
        PullToRefreshBox(
            isRefreshing = state.syncing,
            onRefresh = vm::refresh,
            modifier = Modifier.fillMaxSize(),
            state = pull,
            // A remote can't pull; and moving its focus near the top would nudge the spinner on.
            enabled = !isTv(),
            indicator = {
                // Below the top bar: the list scrolls behind it.
                PullToRefreshDefaults.LoadingIndicator(
                    state = pull,
                    isRefreshing = state.syncing,
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = padding.calculateTopPadding()),
                )
            },
        ) {
        val list = rememberLazyListState()
        LazyColumn(
            state = list,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding() + 8.dp, bottom = padding.bottomWithOverlay(16.dp)),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize().dpadScroll(list),
        ) {
            val edition = state.edition
            item {
                val np = state.nowPlaying
                when {
                    state.phase == Schedule.Phase.LIVE && np.title != null -> OnAirCard(np, onOpenSong)
                    state.phase == Schedule.Phase.BEFORE && edition?.plannedStart != null -> CountdownCard(
                        title = stringResource(R.string.live_starts_in, edition.year),
                        target = edition.plannedStart,
                        caption = stringResource(R.string.live_starts_at, TimeFormat.dayTime(edition.plannedStart)),
                    )
                    state.nextBroadcastStart != null -> CountdownCard(
                        title = stringResource(R.string.live_next_broadcast),
                        target = state.nextBroadcastStart!!,
                        caption = stringResource(R.string.live_next_broadcast_caption),
                    )
                }
            }
            if (state.phase == Schedule.Phase.LIVE && state.nowPlaying.upNext.isNotEmpty()) {
                item { SectionTitle(stringResource(R.string.live_up_next)) }
                state.nowPlaying.upNext.take(3).forEach { row ->
                    item(key = "next${row.position}") {
                        TrackRow(row, onClick = { onOpenSong(row.trackId) }, onToggleFavorite = { vm.toggleFavorite(row) })
                    }
                }
            }
            if (state.phase != Schedule.Phase.AFTER && edition != null) {
                item {
                    SectionTitle(stringResource(R.string.live_your_favorites, state.favoritesInEdition, edition.year))
                }
                if (state.favoritesUpcoming.isEmpty()) {
                    item {
                        Text(
                            stringResource(R.string.live_no_favorites),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                state.favoritesUpcoming.forEach { row ->
                    item(key = "fav${row.position}") {
                        TrackRow(row, onClick = { onOpenSong(row.trackId) }, onToggleFavorite = { vm.toggleFavorite(row) })
                    }
                }
            }
            if (state.phase == Schedule.Phase.AFTER || state.phase == Schedule.Phase.UNSCHEDULED) {
                state.numberOne?.let { one ->
                    item { SectionTitle(stringResource(R.string.live_number_one, one.year)) }
                    item(key = "one") { TrackRow(one, onClick = { onOpenSong(one.trackId) }, onToggleFavorite = { vm.toggleFavorite(one) }, showTime = false) }
                }
            }
            item { EditionStatusCard(state, vm::checkNow) }
        }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
}

/** The Top 2000 song on air, or between songs the programme (or a song NPO doesn't place in the list). */
@Composable
private fun OnAirCard(np: NowPlaying, onOpenSong: (String) -> Unit) {
    val row = np.row
    val onAir = np.onAir
    val clock = LocalContext.current.applicationContext.container.clock
    val progress = rememberProgress(onAir, clock::nowMillis)
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        shape = MaterialTheme.shapes.extraLarge,
        // Clipped, so a press or the remote's focus shows in the card's own shape.
        modifier = Modifier.fillMaxWidth().then(
            if (row != null) Modifier.clip(MaterialTheme.shapes.extraLarge).clickable { onOpenSong(row.trackId) } else Modifier,
        ),
    ) {
        Column(Modifier.padding(20.dp)) {
            Text(nowLabel(np), style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                CoverImage(np.coverUrl, 112.dp, corner = 28.dp)
                Spacer(Modifier.size(16.dp))
                Column(Modifier.weight(1f)) {
                    if (row != null) PositionNumber(row.position, large = true)
                    Text(np.title.orEmpty(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        np.artist?.let { Text(it, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false).marquee()) }
                        if (row != null) DeltaChip(row.position, row.previousPosition, row.isReentry)
                    }
                }
            }
            if (progress != null) {
                Spacer(Modifier.height(16.dp))
                LinearWavyProgressIndicator(progress = progress, modifier = Modifier.fillMaxWidth())
            }
        }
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

@Composable
private fun EditionStatusCard(state: LiveState, onCheck: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(16.dp).fillMaxWidth()) {
            val awaiting = state.awaitingYear
            Text(
                if (awaiting != null) stringResource(R.string.status_awaiting, awaiting)
                else stringResource(R.string.status_latest, state.edition?.year ?: 0),
                style = MaterialTheme.typography.titleSmall,
            )
            if (awaiting != null) {
                Text(stringResource(R.string.status_awaiting_body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val result = state.syncResult
            val message = when {
                state.syncing -> stringResource(R.string.status_checking)
                result is SyncOutcome.NewEdition -> stringResource(R.string.status_new_edition, result.year)
                result is SyncOutcome.Failed -> stringResource(R.string.status_failed)
                state.lastSync > 0 -> stringResource(R.string.status_last_checked, TimeFormat.dayTime(state.lastSync))
                else -> null
            }
            if (message != null) {
                Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
            }
            FilledTonalButton(onClick = onCheck, enabled = !state.syncing, modifier = Modifier.padding(top = 8.dp).widthIn(min = 120.dp)) {
                AppIcon(R.drawable.ic_refresh, null, Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text(stringResource(R.string.action_check_now))
            }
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
