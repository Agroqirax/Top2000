package nl.agroqirax.top2000.ui.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import nl.agroqirax.top2000.R
import nl.agroqirax.top2000.data.prefs.ColorSource
import nl.agroqirax.top2000.ui.components.AppIcon
import nl.agroqirax.top2000.ui.components.pullDownToDismiss
import nl.agroqirax.top2000.ui.theme.LocalAppSettings
import nl.agroqirax.top2000.ui.theme.Top2000Theme
import nl.agroqirax.top2000.ui.theme.rememberCoverSeed

/**
 * The lyrics of the song on air. Over the whole app, with the player in one row above them, or
 * [besidePlayer]: over what's next to the player, which stays in view. Closed with Back;
 * over the whole app also by pulling it down or tapping its handle or the player, and beside the
 * player with its close button or the player's lyrics button.
 *
 * The screen stays on: the lyrics are read along with, hardly touched.
 */
@Composable
internal fun LyricsScreen(ui: PlayerUi, lyrics: LyricsViewModel, besidePlayer: Boolean, onClose: () -> Unit) {
    val seed = rememberCoverSeed(ui.state.nowPlaying.coverUrl)
    BackHandler(onBack = onClose)
    Top2000Theme(LocalAppSettings.current.copy(colorSource = ColorSource.SONG), seedOverride = seed) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxSize().keepScreenOn().then(if (besidePlayer) Modifier else Modifier.pullDownToDismiss(onClose)),
        ) {
            Column(
                Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (besidePlayer) {
                    Row(
                        Modifier.widthIn(max = 840.dp).fillMaxWidth().padding(start = 4.dp, end = 12.dp, top = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = onClose) { AppIcon(R.drawable.ic_close, stringResource(R.string.lyrics_close)) }
                        Text(stringResource(R.string.lyrics_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp))
                    }
                } else {
                    // Shows that this can be pulled down; for those who can't, a tap closes it too.
                    Box(Modifier.clip(CircleShape).clickable(onClickLabel = stringResource(R.string.lyrics_close), role = Role.Button, onClick = onClose)) {
                        BottomSheetDefaults.DragHandle()
                    }
                    CompactPlayer(ui, onClick = onClose, modifier = Modifier.widthIn(max = 840.dp).padding(horizontal = 12.dp), videoHere = true)
                }
                LyricsContent(lyrics, Modifier.weight(1f).widthIn(max = 840.dp).fillMaxWidth())
            }
        }
    }
}
