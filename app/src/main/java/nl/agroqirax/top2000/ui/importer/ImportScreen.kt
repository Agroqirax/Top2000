package nl.agroqirax.top2000.ui.importer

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

/** Turns a playlist export or a pasted list into favourites, with a review step in between. */
@Composable
fun ImportScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val vm: ImportViewModel = viewModel { ImportViewModel(context.applicationContext as Application, context.container) }
    val state by vm.state.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.import_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { AppIcon(R.drawable.ic_back, stringResource(R.string.action_back)) }
                },
            )
        },
        // A FAB rather than a bottom bar, lifted above the floating mini player.
        floatingActionButton = {
            val n = state.toAdd.size
            if (state.step == ImportStep.REVIEW && n > 0) {
                ExtendedFloatingActionButton(
                    onClick = vm::addChosen,
                    modifier = Modifier.aboveMiniPlayer(),
                    icon = { AppIcon(R.drawable.ic_favorite_filled, null) },
                    text = { Text(pluralStringResource(R.plurals.import_add, n, n)) },
                )
            }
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
                ImportStep.REVIEW -> Review(state, vm, bottom)
                ImportStep.DONE -> Box(Modifier.fillMaxSize().padding(bottom = bottom), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        EmptyState(
                            R.drawable.ic_check,
                            pluralStringResource(R.plurals.import_done, state.added, state.added),
                            stringResource(R.string.import_done_body),
                        )
                        Button(onClick = onBack) { Text(stringResource(R.string.action_done)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Choose(state: ImportState, vm: ImportViewModel, bottom: Dp) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::loadFile) }
    var text by rememberSaveable { mutableStateOf("") }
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
                    FilledTonalButton(
                        onClick = {
                            // Many TVs have no file picker; pasting still works there.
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
                }
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.import_paste_title), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.import_paste_body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        placeholder = { Text("Queen - Bohemian Rhapsody\nEagles - Hotel California") },
                        minLines = 5,
                        modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
                    )
                    FilledTonalButton(onClick = { vm.matchPasted(text) }, enabled = text.isNotBlank()) {
                        Text(stringResource(R.string.import_paste_go))
                    }
                }
            }
        }
    }
}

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
                (0 until table.columnCount).forEach { i ->
                    DropdownMenuItem(
                        text = { Text(describe(i), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        onClick = { onSelect(i); open = false },
                    )
                }
            }
        }
    }
}

@Composable
private fun Review(state: ImportState, vm: ImportViewModel, bottom: Dp) {
    var showMissing by rememberSaveable { mutableStateOf(false) }
    val indexed = state.items.withIndex().toList()
    val list = rememberLazyListState()
    LazyColumn(state = list, contentPadding = PaddingValues(top = 8.dp, bottom = bottom + 88.dp), modifier = Modifier.fillMaxSize().dpadScroll(list)) {
        item {
            Text(
                stringResource(R.string.import_summary, state.sure.size, state.unsure.size, state.missing.size),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        val unsure = indexed.filter { it.value.quality == MatchQuality.UNSURE }
        if (unsure.isNotEmpty()) {
            item { Section(stringResource(R.string.import_section_check)) }
            itemsIndexed(unsure, key = { _, it -> "u${it.index}" }) { _, (index, item) ->
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text(songLine(item), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item.candidates.forEach { c ->
                            FilterChip(
                                selected = item.chosen == c.id,
                                onClick = { vm.choose(index, if (item.chosen == c.id) null else c.id) },
                                label = { Text("${c.title} · ${c.artist}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            )
                        }
                    }
                }
            }
        }
        val sure = indexed.filter { it.value.quality == MatchQuality.SURE }
        if (sure.isNotEmpty()) {
            item { Section(stringResource(R.string.import_section_found)) }
            itemsIndexed(sure, key = { _, it -> "s${it.index}" }) { _, (index, item) ->
                val match = item.candidates.first()
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !item.alreadyFavorite) { vm.choose(index, if (item.chosen == null) match.id else null) }
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = item.chosen != null, onCheckedChange = null, enabled = !item.alreadyFavorite)
                    Spacer(Modifier.width(12.dp))
                    CoverImage(match.coverUrl, 40.dp, song = CoverSong(match.artist, match.title))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(match.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            if (item.alreadyFavorite) stringResource(R.string.import_already_favorite, match.artist) else match.artist,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        if (state.missing.isNotEmpty()) {
            item {
                Row(
                    Modifier.fillMaxWidth().clickable { showMissing = !showMissing }.padding(end = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.weight(1f)) { Section(pluralStringResource(R.plurals.import_section_missing, state.missing.size, state.missing.size)) }
                    AppIcon(R.drawable.ic_expand_more, null)
                }
            }
            if (showMissing) {
                itemsIndexed(state.missing, key = { i, _ -> "m$i" }) { _, item ->
                    Text(
                        songLine(item),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }
}

private fun songLine(item: ReviewItem) =
    if (item.song.artist.isBlank()) item.song.title else "${item.song.artist} – ${item.song.title}"

@Composable
private fun Section(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}
