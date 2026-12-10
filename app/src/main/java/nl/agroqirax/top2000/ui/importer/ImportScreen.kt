package nl.agroqirax.top2000.ui.importer

import android.content.Intent
import androidx.core.net.toUri
import nl.agroqirax.top2000.startOrSay
import androidx.compose.ui.focus.focusRequester
import nl.agroqirax.top2000.ui.components.rememberSelectedFocus
import nl.agroqirax.top2000.ui.components.ListedSongs
import android.content.ActivityNotFoundException
import android.widget.Toast
import androidx.compose.foundation.lazy.rememberLazyListState
import nl.agroqirax.top2000.ui.components.dpadScroll
import nl.agroqirax.top2000.ui.components.aboveMiniPlayer
import nl.agroqirax.top2000.ui.components.bottomWithOverlay
import android.app.Application
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.unit.Dp
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import nl.agroqirax.top2000.R
import nl.agroqirax.top2000.container
import nl.agroqirax.top2000.core.importer.MatchQuality
import nl.agroqirax.top2000.core.importer.PlaylistTable
import nl.agroqirax.top2000.ui.components.AppIcon
import nl.agroqirax.top2000.ui.components.CoverImage
import nl.agroqirax.top2000.ui.components.CoverSong
import nl.agroqirax.top2000.ui.components.EmptyState

/**
 * Turns a playlist export into favourites: the songs in it, each with a heart, as a vote list.
 * [sharedUri]: a file shared to the app, read right away.
 */
@Composable
fun ImportScreen(sharedUri: String?, onOpenSong: (String) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val vm: ImportViewModel = viewModel { ImportViewModel(context.applicationContext as Application, context.container, sharedUri?.toUri()) }
    val state by vm.state.collectAsStateWithLifecycle()
    val review by vm.review.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.import_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { AppIcon(R.drawable.ic_back, stringResource(R.string.action_back)) }
                },
            )
        },
) { padding ->
        val bottom = padding.bottomWithOverlay()
        Box(Modifier.padding(top = padding.calculateTopPadding()).fillMaxSize()) {
            when (state.step) {
                ImportStep.CHOOSE -> Choose(state, vm, bottom)
                ImportStep.COLUMNS -> ColumnPicker(state, vm, bottom)
                ImportStep.MATCHING -> Box(Modifier.fillMaxSize().padding(bottom = bottom), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        LoadingIndicator()
                        Text(stringResource(R.string.import_matching))
                    }
                }
                // A playlist is mostly songs that were never in the Top 2000: those stay folded away.
                ImportStep.REVIEW -> ListedSongs(
                    review.songs,
                    review.year,
                    listOut = review.year != null,
                    onOpenSong = onOpenSong,
                    onToggleFavorite = vm::toggleFavorite,
                    onLikeAll = { vm.likeAll() },
                    contentPadding = PaddingValues(bottom = bottom + 16.dp),
                    unknownOpen = false,
                )
            }
        }
    }
}

@Composable
private fun Choose(state: ImportState, vm: ImportViewModel, bottom: Dp) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::loadFile) }
    val context = LocalContext.current
    val list = rememberLazyListState()
    LazyColumn(
        state = list,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = bottom + 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize().dpadScroll(list),
    ) {
        state.error?.let { error ->
            item { Text(stringResource(error), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyLarge) }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.import_file_title), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.import_file_body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(stringResource(R.string.import_from_service), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                        FilledTonalButton(
                            onClick = {
                                // Many TVs have no file picker.
                                try {
                                    picker.launch(arrayOf("text/*", "application/csv", "application/vnd.ms-excel", "application/octet-stream"))
                                } catch (_: ActivityNotFoundException) {
                                    Toast.makeText(context, R.string.no_app_to_open, Toast.LENGTH_SHORT).show()
                                }
                            },
                        ) {
                            AppIcon(R.drawable.ic_upload, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.import_file_pick))
                        }
                        // TuneMyMusic exports from all the big services, also Apple Music and YouTube
                        // Music, which have no export of their own with the titles in it.
                        OutlinedButton(onClick = { context.startOrSay(Intent(Intent.ACTION_VIEW, TUNEMYMUSIC_URL.toUri())) }) {
                            Text("TuneMyMusic")
                            Spacer(Modifier.width(6.dp))
                            AppIcon(R.drawable.ic_open_in_new, null, Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
    }
}

private const val TUNEMYMUSIC_URL = "https://www.tunemymusic.com/transfer"

/** The file has no recognisable header: let the user say which column is which. */
@Composable
private fun ColumnPicker(state: ImportState, vm: ImportViewModel, bottom: Dp) {
    val table = state.table ?: return
    val columns = state.columns ?: return
    val scroll = rememberScrollState()
    Column(
        Modifier.fillMaxSize().dpadScroll(scroll).verticalScroll(scroll).padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = bottom + 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(stringResource(R.string.import_columns_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.import_columns_body, state.source ?: ""), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        ColumnDropdown(stringResource(R.string.import_column_title), table, columns.title, columns.hasHeader) { vm.setColumns(columns.copy(title = it)) }
        ColumnDropdown(stringResource(R.string.import_column_artist), table, columns.artist, columns.hasHeader) { vm.setColumns(columns.copy(artist = it)) }
        Row(
            Modifier.clickable { vm.setColumns(columns.copy(hasHeader = !columns.hasHeader)) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = columns.hasHeader, onCheckedChange = null)
            Spacer(Modifier.width(12.dp))
            Text(stringResource(R.string.import_first_row_header))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = vm::restart) { Text(stringResource(R.string.action_back)) }
            Button(onClick = vm::confirmColumns, enabled = columns.title != columns.artist || table.columnCount == 1) {
                Text(stringResource(R.string.import_continue))
            }
        }
    }
}

@Composable
private fun ColumnDropdown(label: String, table: PlaylistTable, selected: Int, hasHeader: Boolean, onSelect: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    fun describe(i: Int) = "${i + 1}: " + table.sample(i, hasHeader).joinToString(", ")
    Column {
        Text(label, style = MaterialTheme.typography.labelLarge)
        Box {
            OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
                Text(describe(selected), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                AppIcon(R.drawable.ic_expand_more, null)
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                val focus = rememberSelectedFocus()
                (0 until table.columnCount).forEach { i ->
                    DropdownMenuItem(
                        text = { Text(describe(i), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        onClick = { onSelect(i); open = false },
                        modifier = if (i == selected) Modifier.focusRequester(focus) else Modifier,
                    )
                }
            }
        }
    }
}
