package nl.agroqirax.top2000.widget

import nl.agroqirax.top2000.ui.components.TrackRow
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import nl.agroqirax.top2000.R
import nl.agroqirax.top2000.container
import nl.agroqirax.top2000.data.prefs.AppSettings
import nl.agroqirax.top2000.ui.components.AppIcon
import nl.agroqirax.top2000.ui.search.SearchViewModel
import nl.agroqirax.top2000.ui.theme.Top2000Theme

/** Picks what a countdown widget counts down to: the next favourite or any song. */
class CountdownConfigActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val appWidgetId = intent?.extras?.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        val result = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
        setResult(RESULT_CANCELED, result)
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        val settingsFlow = container.settings.settings
        setContent {
            val settings: AppSettings? by settingsFlow.collectAsStateWithLifecycle(initialValue = null)
            settings?.let { s ->
                Top2000Theme(s) {
                    CountdownPicker(onPick = { save(appWidgetId, it, result) }, onClose = ::finish)
                }
            }
        }
    }

    private fun save(appWidgetId: Int, trackId: String?, result: Intent) {
        lifecycleScope.launch {
            val glanceId = GlanceAppWidgetManager(this@CountdownConfigActivity).getGlanceIdBy(appWidgetId)
            updateAppWidgetState(this@CountdownConfigActivity, glanceId) { prefs ->
                if (trackId == null) prefs.remove(CountdownWidget.TRACK_ID) else prefs[CountdownWidget.TRACK_ID] = trackId
            }
            CountdownWidget().update(this@CountdownConfigActivity, glanceId)
            setResult(RESULT_OK, result)
            finish()
        }
    }
}

@Composable
private fun CountdownPicker(onPick: (String?) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val vm: SearchViewModel = viewModel { SearchViewModel(context.container) }
    val state by vm.state.collectAsStateWithLifecycle()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.countdown_pick_title)) },
                navigationIcon = { IconButton(onClick = onClose) { AppIcon(R.drawable.ic_close, stringResource(R.string.action_back)) } },
            )
        },
    ) { padding ->
        LazyColumn(contentPadding = padding, modifier = Modifier.fillMaxSize()) {
            item {
                ListItem(
                    onClick = { onPick(null) },
                    supportingContent = { Text(stringResource(R.string.countdown_pick_next_body)) },
                    leadingContent = { AppIcon(R.drawable.ic_favorite_filled, null) },
                ) { Text(stringResource(R.string.countdown_pick_next)) }
            }
            item {
                OutlinedTextField(
                    value = state.query,
                    onValueChange = vm::setQuery,
                    placeholder = { Text(stringResource(R.string.search_all_hint)) },
                    leadingIcon = { AppIcon(R.drawable.ic_search, null) },
                    singleLine = true,
                    shape = MaterialTheme.shapes.extraLarge,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            items(state.results, key = { it.trackId }) { row ->
                TrackRow(row.toTimelineRow(), onClick = { onPick(row.trackId) }, onToggleFavorite = null)
            }
        }
    }
}
