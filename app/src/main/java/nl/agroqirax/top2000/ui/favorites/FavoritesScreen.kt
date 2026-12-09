package nl.agroqirax.top2000.ui.favorites

import androidx.compose.foundation.lazy.rememberLazyListState
import nl.agroqirax.top2000.ui.components.dpadScroll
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
import androidx.compose.foundation.background
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarDuration
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.SwipeToDismissBoxDefaults
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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

    fun setFavorite(row: TimelineRow, favorite: Boolean) {
        viewModelScope.launch { favorites.setFavorite(row.trackId, favorite) }
    }
}

@Composable
fun FavoritesScreen(onOpenSong: (String) -> Unit, onOpenSearch: () -> Unit, onImport: () -> Unit) {
    val context = LocalContext.current
    val vm: FavoritesViewModel = viewModel { FavoritesViewModel(context.container) }
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val removedText = stringResource(R.string.favorites_removed)
    val undoText = stringResource(R.string.action_undo)
    // Removing (swipe or heart) can be undone for a moment.
    val remove: (TimelineRow) -> Unit = { row ->
        vm.setFavorite(row, false)
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val result = snackbar.showSnackbar(removedText.format(row.title), undoText, withDismissAction = false, duration = SnackbarDuration.Short)
            if (result == SnackbarResult.ActionPerformed) vm.setFavorite(row, true)
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar, Modifier.aboveMiniPlayer()) },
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
        val list = rememberLazyListState()
        LazyColumn(
            state = list,
            contentPadding = PaddingValues(bottom = padding.bottomWithOverlay(16.dp)),
            modifier = Modifier.padding(top = padding.calculateTopPadding()).fillMaxSize().dpadScroll(list),
        ) {
            val year = state.year
            if (state.inList.isNotEmpty() && year != null) {
                stickyHeader(key = "in") { Header(stringResource(R.string.favorites_in_list, state.inList.size, year)) }
                items(state.inList, key = { it.trackId }) { row ->
                    SwipeToRemove(row, remove, Modifier.animateItem()) {
                        TrackRow(row, onClick = { onOpenSong(row.trackId) }, onToggleFavorite = { remove(row) })
                    }
                }
            }
            if (state.notInList.isNotEmpty() && year != null) {
                stickyHeader(key = "out") { Header(stringResource(R.string.favorites_not_in_list, state.notInList.size, year)) }
                items(state.notInList, key = { it.trackId }) { row ->
                    SwipeToRemove(row, remove, Modifier.animateItem()) {
                        TrackRow(row, onClick = { onOpenSong(row.trackId) }, onToggleFavorite = { remove(row) }, showTime = false)
                    }
                }
            }
        }
    }
}

/** A favourite that can be swiped away either way to remove it. */
@Composable
private fun SwipeToRemove(row: TimelineRow, onRemove: (TimelineRow) -> Unit, modifier: Modifier, content: @Composable () -> Unit) {
    // Not rememberSwipeToDismissBoxState: that one is saved, and the list restores it when the
    // same song comes back (Undo), already dismissed, which removed it again straight away.
    val threshold = SwipeToDismissBoxDefaults.positionalThreshold
    val state = remember(row.trackId) { SwipeToDismissBoxState(SwipeToDismissBoxValue.Settled, threshold) }
    SwipeToDismissBox(
        state = state,
        modifier = modifier,
        onDismiss = { onRemove(row) },
        backgroundContent = {
            val start = state.dismissDirection == SwipeToDismissBoxValue.StartToEnd
            Box(
                Modifier.fillMaxSize().background(MaterialTheme.colorScheme.errorContainer).padding(horizontal = 24.dp),
                contentAlignment = if (start) Alignment.CenterStart else Alignment.CenterEnd,
            ) {
                Icon(painterResource(R.drawable.ic_favorite), stringResource(R.string.action_unfavorite), tint = MaterialTheme.colorScheme.onErrorContainer)
            }
        },
    ) {
        // Opaque, so the background only shows where the row has moved away.
        Surface(color = MaterialTheme.colorScheme.surface) { content() }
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
