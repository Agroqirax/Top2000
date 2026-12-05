package nl.agroqirax.top2000

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import nl.agroqirax.top2000.core.links.DeepLinks
import nl.agroqirax.top2000.data.prefs.AppSettings
import nl.agroqirax.top2000.data.prefs.ColorSource
import nl.agroqirax.top2000.ui.nav.AppNav
import nl.agroqirax.top2000.ui.nav.LaunchRequest
import nl.agroqirax.top2000.ui.theme.LocalSongSeed
import nl.agroqirax.top2000.ui.theme.Top2000Theme
import nl.agroqirax.top2000.ui.theme.rememberCoverSeed

class MainActivity : ComponentActivity() {
    private val launchRequest = MutableStateFlow<LaunchRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handle(intent)
        val settingsFlow = container.settings.settings
        val coverFlow = container.nowPlaying.state.map { it.coverUrl }.distinctUntilChanged()
        setContent {
            // DataStore answers within milliseconds; wait for it so the colours don't flash.
            val settings: AppSettings? by settingsFlow.collectAsStateWithLifecycle(initialValue = null)
            val cover by coverFlow.collectAsStateWithLifecycle(initialValue = null)
            val request by launchRequest.collectAsStateWithLifecycle()
            settings?.let { s ->
                // "Song" colours follow the cover of whatever is on air.
                val seed = if (s.colorSource == ColorSource.SONG) rememberCoverSeed(cover) else null
                CompositionLocalProvider(LocalSongSeed provides seed) {
                    Top2000Theme(s) { AppNav(request, onLaunchHandled = { launchRequest.value = null }) }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    override fun onStart() {
        super.onStart()
        container.player.connect()
    }

    override fun onStop() {
        container.player.disconnect()
        super.onStop()
    }

    private fun handle(intent: Intent?) {
        when (intent?.action) {
            ACTION_SONG -> intent.getStringExtra(EXTRA_TRACK_ID)?.let { launchRequest.value = LaunchRequest.Song(it) }
            ACTION_LIST -> launchRequest.value = LaunchRequest.List
            ACTION_LISTEN -> container.player.play()
            Intent.ACTION_VIEW -> intent.data?.let { uri ->
                DeepLinks.parse(uri.host, uri.path)?.let { launchRequest.value = LaunchRequest.Link(it) }
            }
        }
    }

    companion object {
        private const val ACTION_SONG = "nl.agroqirax.top2000.action.SONG"
        private const val ACTION_LIST = "nl.agroqirax.top2000.action.LIST"
        private const val ACTION_LISTEN = "nl.agroqirax.top2000.action.LISTEN"
        private const val EXTRA_TRACK_ID = "track_id"

        fun songIntent(context: Context, trackId: String): Intent =
            Intent(context, MainActivity::class.java).setAction(ACTION_SONG).putExtra(EXTRA_TRACK_ID, trackId)

        fun listIntent(context: Context): Intent = Intent(context, MainActivity::class.java).setAction(ACTION_LIST)

        fun listenIntent(context: Context): Intent = Intent(context, MainActivity::class.java).setAction(ACTION_LISTEN)
    }
}
