package nl.agroqirax.top2000.ui.debug

import androidx.compose.foundation.lazy.rememberLazyListState
import nl.agroqirax.top2000.ui.components.dpadScroll
import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import nl.agroqirax.top2000.R
import nl.agroqirax.top2000.container
import nl.agroqirax.top2000.ui.components.AppIcon
import nl.agroqirax.top2000.ui.components.bottomWithOverlay

/** Debug builds only: live diagnostics for the broadcast week, copyable as text. */
@Composable
fun DebugScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val vm: DebugViewModel = viewModel { DebugViewModel(context.container) }
    val sections by vm.sections.collectAsStateWithLifecycle()
    val newYearTest by vm.newYearTest.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_debug_live)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { AppIcon(R.drawable.ic_back, stringResource(R.string.action_back)) }
                },
                actions = {
                    TextButton(
                        onClick = {
                            val clipboard = context.getSystemService(ClipboardManager::class.java)
                            clipboard.setPrimaryClip(ClipData.newPlainText("Top 2000 diagnostics", vm.asText()))
                            Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
                        },
                    ) { Text("Copy") }
                },
            )
        },
    ) { padding ->
        val list = rememberLazyListState()
        LazyColumn(
            state = list,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = padding.bottomWithOverlay(16.dp)),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(top = padding.calculateTopPadding()).fillMaxSize().dpadScroll(list),
        ) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = vm::checkNow) { Text("Ask NPO now") }
                    OutlinedButton(onClick = { vm.postNextAlert() }) { Text("Post alert") }
                    OutlinedButton(onClick = { vm.updateWidgets() }) { Text("Widgets") }
                }
            }
            item {
                // Shows on the Live page's lyrics card, in the full-screen lyrics and living-room mode; the fireworks over any screen.
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (newYearTest == null) {
                        OutlinedButton(onClick = vm::testNewYear) { Text("New Year in 70 s") }
                    } else {
                        FilledTonalButton(onClick = vm::stopNewYearTest) { Text("Stop New Year test") }
                    }
                }
            }
            items(sections, key = { it.title }) { section ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                ) {
                    SelectionContainer {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(section.title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                            section.rows.forEach { (label, value) ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text(
                                        label,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(0.38f),
                                    )
                                    Text(
                                        value,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontFamily = FontFamily.Monospace,
                                        modifier = Modifier.weight(0.62f),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
