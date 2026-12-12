package nl.agroqirax.top2000.ui.share

import android.content.Intent
import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import nl.agroqirax.top2000.R
import nl.agroqirax.top2000.container
import nl.agroqirax.top2000.core.links.MusicService
import nl.agroqirax.top2000.core.links.ServiceLink
import nl.agroqirax.top2000.core.links.Shared
import nl.agroqirax.top2000.core.links.SharedText
import nl.agroqirax.top2000.data.share.ShareResolver
import nl.agroqirax.top2000.data.share.ShareTarget
import nl.agroqirax.top2000.startOrSay
import nl.agroqirax.top2000.ui.components.AppIcon

sealed interface ShareState {
    data object Looking : ShareState
    data class Found(val target: ShareTarget) : ShareState
    data class Failed(val service: MusicService?) : ShareState
}

/** Looks up a song or artist shared to the app as a link or a line of text ([SharedText]). */
class ShareViewModel(private val resolver: ShareResolver, text: String, subject: String?) : ViewModel() {
    private val shared = SharedText.read(text, subject)

    /** The link to offer opening elsewhere when the app can't tell. */
    val url: String? = (shared as? Shared.Service)?.url
    private val service = (shared as? Shared.Service)?.link?.service

    /** An artist's link, as far as can be seen before looking it up: a short link may be one too. */
    val artist = (shared as? Shared.Service)?.link is ServiceLink.Artist

    private val _state = MutableStateFlow<ShareState>(ShareState.Looking)
    val state: StateFlow<ShareState> = _state

    init {
        retry()
    }

    fun retry() {
        _state.value = ShareState.Looking
        viewModelScope.launch {
            _state.value = try {
                resolver.resolve(shared)?.let(ShareState::Found) ?: ShareState.Failed(service)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Looking up $url failed", e)
                ShareState.Failed(service)
            }
        }
    }

    private companion object {
        const val TAG = "Share"
    }
}

/**
 * Shown while a shared song or artist is looked up, which can take a request to its service. Found,
 * it makes way for the song, artist or a search ([onFound]); otherwise it says why and offers the
 * link's own app.
 */
@Composable
fun ShareScreen(
    text: String,
    subject: String?,
    onFound: (ShareTarget) -> Unit,
    onImport: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val vm: ShareViewModel = viewModel { ShareViewModel(ShareResolver(context.container.db, context.container.http), text, subject) }
    val state by vm.state.collectAsStateWithLifecycle()
    val found = (state as? ShareState.Found)?.target
    LaunchedEffect(found) {
        if (found is ShareTarget.Song || found is ShareTarget.Artist || found is ShareTarget.Search) onFound(found)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.share_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { AppIcon(R.drawable.ic_back, stringResource(R.string.action_back)) }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val s = state
            val message = when {
                s is ShareState.Failed -> s.service?.let {
                    stringResource(if (vm.artist) R.string.share_failed_artist else R.string.share_failed, it.label)
                } ?: stringResource(R.string.share_unsupported)
                found is ShareTarget.NotASong -> stringResource(R.string.share_not_a_song)
                found is ShareTarget.Unknown ->
                    stringResource(if (found.artist) R.string.share_unknown_artist else R.string.share_unknown, found.service.label)
                else -> null
            }
            if (message == null) {
                LoadingIndicator()
                Text(
                    stringResource(if (vm.artist) R.string.share_looking_up_artist else R.string.share_looking_up),
                    style = MaterialTheme.typography.bodyLarge,
                )
                return@Column
            }
            Text(message, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                val service = (s as? ShareState.Failed)?.service ?: (found as? ShareTarget.NotASong)?.service
                    ?: (found as? ShareTarget.Unknown)?.service
                val url = vm.url
                if (url != null && service != null) {
                    OutlinedButton(onClick = { context.startOrSay(Intent(Intent.ACTION_VIEW, url.toUri())) }) {
                        Text(stringResource(R.string.share_open_in, service.label))
                    }
                }
                when {
                    s is ShareState.Failed && service != null ->
                        FilledTonalButton(onClick = vm::retry) { Text(stringResource(R.string.action_retry)) }
                    found is ShareTarget.NotASong ->
                        FilledTonalButton(onClick = onImport) { Text(stringResource(R.string.share_import)) }
                }
            }
        }
    }
}
