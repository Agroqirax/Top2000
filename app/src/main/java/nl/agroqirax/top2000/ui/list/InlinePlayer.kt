package nl.agroqirax.top2000.ui.list

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import nl.agroqirax.top2000.ui.player.PlayerCard
import nl.agroqirax.top2000.ui.player.PlayerTheme
import nl.agroqirax.top2000.ui.player.PlayerUi
import nl.agroqirax.top2000.ui.player.playerCardHeight

/*
 * The player as one of the list's items, at the song on air. A debug option pins it above the list
 * instead: see CollapsingPlayer.
 */

/** The key of the player's item in the list. */
internal const val PLAYER_KEY = "player"

/** The whole player as an item of the list, [width] wide. */
@Composable
internal fun InlinePlayer(ui: PlayerUi, width: Dp, modifier: Modifier = Modifier) {
    PlayerTheme(ui.state.nowPlaying.coverUrl) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface,
            shape = RoundedCornerShape(28.dp),
            modifier = modifier.fillMaxWidth().height(playerCardHeight(width)),
        ) { PlayerCard(ui, Modifier.fillMaxWidth()) }
    }
}

/** Whether the player's item is out of view, or not in the list at all. */
@Composable
internal fun rememberPlayerAway(listState: LazyListState): State<Boolean> {
    val away = remember(listState) { mutableStateOf(false) }
    LaunchedEffect(listState) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.none { it.key == PLAYER_KEY } }.collectLatest { gone ->
            // Not for the moment it takes the list to fill, or to jump to the song on air.
            if (gone) delay(AWAY_AFTER_MS)
            away.value = gone
        }
    }
    return away
}

private const val AWAY_AFTER_MS = 200L
