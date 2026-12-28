package nl.agroqirax.top2000.ui.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import nl.agroqirax.top2000.R
import nl.agroqirax.top2000.data.prefs.ColorSource
import nl.agroqirax.top2000.ui.components.AppIcon
import nl.agroqirax.top2000.ui.components.pullDownToDismiss
import nl.agroqirax.top2000.ui.theme.LocalAppSettings
import nl.agroqirax.top2000.ui.theme.Top2000Theme
import nl.agroqirax.top2000.ui.theme.rememberCoverSeed

/**
 * The lyrics over the whole app, opened from the Live page's card, with the player in one row
 * above them. Closed with Back, the arrow, a tap on the player or by pulling it down.
 */
@Composable
fun LyricsScreen(
    state: PlayerState,
    /** The app's time (time travel included) in epoch milliseconds. */
    now: () -> Long,
    video: VisualRadioPlayer,
    actions: PlayerActions,
    lyrics: LyricsViewModel,
    onClose: () -> Unit,
) {
    val seed = rememberCoverSeed(state.nowPlaying.coverUrl)
    BackHandler(onBack = onClose)
    Top2000Theme(LocalAppSettings.current.copy(colorSource = ColorSource.SONG), seedOverride = seed) {
        Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxSize().pullDownToDismiss(onClose)) {
            Column(
                Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    Modifier.widthIn(max = 840.dp).fillMaxWidth().padding(start = 4.dp, end = 12.dp, top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onClose) { AppIcon(R.drawable.ic_expand_more, stringResource(R.string.lyrics_close)) }
                    CompactPlayer(state, now, video, actions, onClick = onClose, modifier = Modifier.weight(1f))
                }
                LyricsContent(lyrics, Modifier.weight(1f).widthIn(max = 840.dp).fillMaxWidth())
            }
        }
    }
}
