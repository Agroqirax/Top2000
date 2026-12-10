package nl.agroqirax.top2000

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.core.content.IntentCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import nl.agroqirax.top2000.core.links.Shared
import nl.agroqirax.top2000.core.links.SharedText
import java.io.File
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import nl.agroqirax.top2000.ui.newyear.NewYearFireworks
import nl.agroqirax.top2000.ui.components.RemoteFocusTheme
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
        if (savedInstanceState == null) handle(intent, startedApp = true)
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
                    Top2000Theme(s) {
                        RemoteFocusTheme {
                            Box(Modifier.fillMaxSize()) {
                                AppNav(
                                    request,
                                    onLaunchHandled = { launchRequest.value = null },
                                    onLinkNotInApp = {
                                        // Shared from the browser: sending it back there would go in circles.
                                        if (it.shared) notInApp(R.string.share_not_top2000, it.startedApp)
                                        else handBack(it.url, it.startedApp)
                                    },
                                )
                                NewYearFireworks()
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent, startedApp = false)
    }

    override fun onStart() {
        super.onStart()
        container.player.connect()
    }

    override fun onStop() {
        container.player.disconnect()
        super.onStop()
    }

    private fun handle(intent: Intent?, startedApp: Boolean) {
        when (intent?.action) {
            ACTION_SONG -> intent.getStringExtra(EXTRA_TRACK_ID)?.let { launchRequest.value = LaunchRequest.Song(it) }
            ACTION_LIST -> launchRequest.value = LaunchRequest.List
            ACTION_PLAYER -> launchRequest.value = LaunchRequest.Player
            ACTION_LISTEN -> container.player.play()
            Intent.ACTION_SEND -> share(intent, startedApp)
            Intent.ACTION_VIEW -> intent.data?.let { uri ->
                // A playlist file opened with the app.
                if (uri.scheme == ContentResolver.SCHEME_CONTENT) {
                    launchRequest.value = LaunchRequest.Import(uri.toString())
                    return
                }
                val link = DeepLinks.parse(uri.host, uri.path)
                if (link != null) launchRequest.value = LaunchRequest.Link(link, uri.toString(), startedApp)
                else handBack(uri.toString(), startedApp)
            }
        }
    }

    /**
     * Something shared to the app: a playlist file, a link to an NPO page (for those who haven't let
     * the app open those links), a song's link in a music app, a song's name or a list of songs.
     */
    private fun share(intent: Intent, startedApp: Boolean) {
        IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.let {
            launchRequest.value = LaunchRequest.Import(it.toString())
            return
        }
        val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString().orEmpty()
        val subject = intent.getCharSequenceExtra(Intent.EXTRA_SUBJECT)?.toString()?.take(MAX_SUBJECT)
        when (val shared = SharedText.read(text, subject)) {
            is Shared.Npo -> launchRequest.value = LaunchRequest.Link(shared.link, shared.url, startedApp, shared = true)
            is Shared.Service, is Shared.Song -> {
                // It goes into the saved back stack, which has little room; the link must stay in.
                val kept = text.take(MAX_SHARED_TEXT)
                val url = (shared as? Shared.Service)?.url
                launchRequest.value = LaunchRequest.Share(if (url != null && url !in kept) "$url\n$kept" else kept, subject)
            }
            // Read like a file: the import reads files, and a file outlives the process.
            is Shared.Playlist -> lifecycleScope.launch {
                val file = withContext(Dispatchers.IO) {
                    val dir = File(cacheDir, SHARED_DIR).apply { mkdirs() }
                    dir.listFiles()?.forEach { it.delete() }
                    File(dir, "shared-${System.currentTimeMillis()}.txt").apply { writeText(shared.text) }
                }
                launchRequest.value = LaunchRequest.Import(Uri.fromFile(file).toString())
            }
            is Shared.Unsupported -> notInApp(R.string.share_unsupported, startedApp)
        }
    }

    /** Says the app can't show what it was given; if it was opened just for that, it closes again. */
    private fun notInApp(message: Int, startedApp: Boolean) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        if (startedApp) finish()
    }

    /** A link the app claims but can't show goes to the browser; if it opened the app, the app closes again. */
    private fun handBack(url: String, startedApp: Boolean) {
        openInBrowser(url)
        if (startedApp) finish()
    }

    companion object {
        private const val ACTION_SONG = "nl.agroqirax.top2000.action.SONG"
        private const val ACTION_LIST = "nl.agroqirax.top2000.action.LIST"
        private const val ACTION_LISTEN = "nl.agroqirax.top2000.action.LISTEN"
        private const val ACTION_PLAYER = "nl.agroqirax.top2000.action.PLAYER"
        private const val EXTRA_TRACK_ID = "track_id"
        private const val SHARED_DIR = "shared"
        private const val MAX_SHARED_TEXT = 4_000
        private const val MAX_SUBJECT = 1_000

        fun songIntent(context: Context, trackId: String): Intent =
            Intent(context, MainActivity::class.java).setAction(ACTION_SONG).putExtra(EXTRA_TRACK_ID, trackId)

        fun listIntent(context: Context): Intent = Intent(context, MainActivity::class.java).setAction(ACTION_LIST)

        fun listenIntent(context: Context): Intent = Intent(context, MainActivity::class.java).setAction(ACTION_LISTEN)

        /** Opens the full-screen player (from the media notification and the now-playing widget). */
        fun playerIntent(context: Context): Intent = Intent(context, MainActivity::class.java).setAction(ACTION_PLAYER)
    }
}
