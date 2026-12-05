package nl.agroqirax.top2000.ui.favorites

import nl.agroqirax.top2000.ui.components.aboveMiniPlayer
import nl.agroqirax.top2000.ui.components.bottomWithOverlay
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.FilledTonalButton
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import nl.agroqirax.top2000.AppContainer
import nl.agroqirax.top2000.R
import nl.agroqirax.top2000.container
import nl.agroqirax.top2000.data.db.TimelineRow
import nl.agroqirax.top2000.data.repo.FavoritesRepository
import nl.agroqirax.top2000.ui.components.AppIcon
import nl.agroqirax.top2000.ui.components.EmptyState
import nl.agroqirax.top2000.ui.components.TrackRow

data class FavoritesState(
    val year: Int? = null,
    val inList: List<TimelineRow> = emptyList(),
    val notInList: List<TimelineRow> = emptyList(),
    val loading: Boolean = true,
)

@OptIn(ExperimentalCoroutinesApi::class)
class FavoritesViewModel(container: AppContainer) : ViewModel() {
    private val favorites = FavoritesRepository(container.db, container.clock)

    val state: StateFlow<FavoritesState> = container.db.editions().observeLatest().flatMapLatest { edition ->
        if (edition == null) {
            flowOf(FavoritesState(loading = false))
        } else {
            favorites.favoritesIn(edition.year).map { rows ->
                val (inList, notInList) = rows.partition { it.position > 0 }
                FavoritesState(edition.year, inList, notInList, loading = false)
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FavoritesState())

    fun toggleFavorite(row: TimelineRow) {
        viewModelScope.launch { favorites.toggle(row.trackId, row.isFavorite) }
    }
}

@Composable
fun FavoritesScreen(onOpenSong: (String) -> Unit, onOpenSearch: () -> Unit, onImport: () -> Unit) {
    val context = LocalContext.current
    val vm: FavoritesViewModel = viewModel { FavoritesViewModel(context.container) }
    val state by vm.state.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.nav_favorites)) },
                actions = {
                    IconButton(onClick = onImport) { AppIcon(R.drawable.ic_upload, stringResource(R.string.action_import)) }
                    IconButton(onClick = onOpenSearch) { AppIcon(R.drawable.ic_search, stringResource(R.string.action_search)) }
                },
            )
        },
    ) { padding ->
        if (!state.loading && state.inList.isEmpty() && state.notInList.isEmpty()) {
            Box(Modifier.padding(padding).aboveMiniPlayer().fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    EmptyState(R.drawable.ic_favorite, stringResource(R.string.favorites_empty_title), stringResource(R.string.favorites_empty_body))
                    FilledTonalButton(onClick = onImport) {
                        AppIcon(R.drawable.ic_upload, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.favorites_import))
                    }
                }
            }
            return@Scaffold
        }
        LazyColumn(contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = padding.bottomWithOverlay(16.dp)), modifier = Modifier.fillMaxSize()) {
            val year = state.year
            if (state.inList.isNotEmpty() && year != null) {
                stickyHeader(key = "in") { Header(stringResource(R.string.favorites_in_list, state.inList.size, year)) }
                items(state.inList, key = { it.trackId }) { row ->
                    TrackRow(row, onClick = { onOpenSong(row.trackId) }, onToggleFavorite = { vm.toggleFavorite(row) }, modifier = Modifier.animateItem())
                }
            }
            if (state.notInList.isNotEmpty() && year != null) {
                stickyHeader(key = "out") { Header(stringResource(R.string.favorites_not_in_list, state.notInList.size, year)) }
                items(state.notInList, key = { it.trackId }) { row ->
                    TrackRow(row, onClick = { onOpenSong(row.trackId) }, onToggleFavorite = { vm.toggleFavorite(row) }, showTime = false, modifier = Modifier.animateItem())
                }
            }
        }
    }
}

@Composable
private fun Header(title: String) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Text(
            title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
        )
    }
}
