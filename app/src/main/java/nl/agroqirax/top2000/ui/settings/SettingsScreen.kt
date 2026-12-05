package nl.agroqirax.top2000.ui.settings

import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import nl.agroqirax.top2000.AppContainer
import nl.agroqirax.top2000.BuildConfig
import nl.agroqirax.top2000.R
import nl.agroqirax.top2000.container
import nl.agroqirax.top2000.core.npo.AMSTERDAM
import nl.agroqirax.top2000.data.prefs.AppSettings
import nl.agroqirax.top2000.data.prefs.ColorSource
import nl.agroqirax.top2000.data.prefs.ThemeMode
import nl.agroqirax.top2000.data.repo.SyncOutcome
import nl.agroqirax.top2000.ui.components.AppIcon
import nl.agroqirax.top2000.ui.components.TimeFormat
import nl.agroqirax.top2000.ui.theme.DefaultSettings
import java.time.LocalDateTime

data class SettingsState(
    val settings: AppSettings = DefaultSettings,
    val editions: List<Int> = emptyList(),
    val lastSync: Long = 0L,
    val syncing: Boolean = false,
    val syncResult: SyncOutcome? = null,
)

class SettingsViewModel(private val container: AppContainer) : ViewModel() {
    private val prefs = container.settings
    private val syncing = MutableStateFlow(false)
    private val syncResult = MutableStateFlow<SyncOutcome?>(null)

    val state: StateFlow<SettingsState> = combine(
        prefs.settings,
        container.db.editions().observeAll(),
        prefs.lastSyncFlow,
        syncing,
        syncResult,
    ) { s, eds, last, busy, result ->
        SettingsState(s, eds.map { it.year }, last, busy, result)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsState())

    fun setThemeMode(value: ThemeMode) = launch { prefs.setThemeMode(value) }
    fun setColorSource(value: ColorSource) = launch { prefs.setColorSource(value) }
    fun setPureBlack(value: Boolean) = launch { prefs.setPureBlack(value) }

    /** Debug: pretend it is [target] (Amsterdam time), or back to real time when null. */
    fun timeTravel(target: LocalDateTime?) = launch {
        val offset = target?.let { it.atZone(AMSTERDAM).toEpochSecond() - System.currentTimeMillis() / 1000 } ?: 0L
        prefs.setTimeTravelOffset(offset)
    }

    fun checkNow() {
        if (syncing.value) return
        launch {
            syncing.value = true
            syncResult.value = container.editions.sync(force = true)
            syncing.value = false
        }
    }

    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }
}

@Composable
fun SettingsScreen(onBack: (() -> Unit)?) {
    val context = LocalContext.current
    val vm: SettingsViewModel = viewModel { SettingsViewModel(context.container) }
    val state by vm.state.collectAsStateWithLifecycle()
    val s = state.settings

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.nav_settings)) },
                navigationIcon = {
                    if (onBack != null) IconButton(onClick = onBack) { AppIcon(R.drawable.ic_back, stringResource(R.string.action_back)) }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp),
        ) {
            SectionTitle(stringResource(R.string.settings_appearance))
            Choice(
                icon = R.drawable.ic_dark_mode,
                title = stringResource(R.string.settings_theme),
                options = listOf(
                    ThemeMode.SYSTEM to stringResource(R.string.settings_theme_system),
                    ThemeMode.LIGHT to stringResource(R.string.settings_theme_light),
                    ThemeMode.DARK to stringResource(R.string.settings_theme_dark),
                ),
                selected = s.themeMode,
                onSelect = vm::setThemeMode,
            )
            val dynamicAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
            Choice(
                icon = R.drawable.ic_palette,
                title = stringResource(R.string.settings_color_source),
                supporting = stringResource(
                    when (s.colorSource) {
                        ColorSource.DEVICE -> R.string.settings_color_device_body
                        ColorSource.NPO -> R.string.settings_color_npo_body
                        ColorSource.SONG -> R.string.settings_color_song_body
                    },
                ),
                options = listOfNotNull(
                    (ColorSource.DEVICE to stringResource(R.string.settings_color_device)).takeIf { dynamicAvailable },
                    ColorSource.NPO to stringResource(R.string.settings_color_npo),
                    ColorSource.SONG to stringResource(R.string.settings_color_song),
                ),
                selected = s.colorSource,
                onSelect = vm::setColorSource,
            )
            ListItem(
                onClick = { vm.setPureBlack(!s.pureBlack) },
                supportingContent = { Text(stringResource(R.string.settings_pure_black_body)) },
                leadingContent = { AppIcon(R.drawable.ic_dark_mode, null) },
                trailingContent = { Switch(checked = s.pureBlack, onCheckedChange = null) },
            ) { Text(stringResource(R.string.settings_pure_black)) }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ListItem(
                    onClick = {
                        context.startActivity(
                            Intent(Settings.ACTION_APP_LOCALE_SETTINGS, "package:${context.packageName}".toUri()),
                        )
                    },
                    supportingContent = { Text(stringResource(R.string.settings_language_body)) },
                    leadingContent = { AppIcon(R.drawable.ic_language, null) },
                ) { Text(stringResource(R.string.settings_language)) }
            }

            SectionTitle(stringResource(R.string.settings_data))
            val result = state.syncResult
            ListItem(
                onClick = vm::checkNow,
                enabled = !state.syncing,
                supportingContent = {
                    Text(
                        when {
                            state.syncing -> stringResource(R.string.status_checking)
                            result is SyncOutcome.NewEdition -> stringResource(R.string.status_new_edition, result.year)
                            result is SyncOutcome.Failed -> stringResource(R.string.status_failed)
                            state.lastSync > 0 -> stringResource(R.string.status_last_checked, TimeFormat.dayTime(state.lastSync))
                            else -> stringResource(R.string.settings_check_body)
                        },
                    )
                },
                leadingContent = { AppIcon(R.drawable.ic_refresh, null) },
            ) { Text(stringResource(R.string.action_check_now)) }
            if (state.editions.isNotEmpty()) {
                ListItem(
                    supportingContent = { Text("${state.editions.min()}–${state.editions.max()}") },
                    leadingContent = { AppIcon(R.drawable.ic_history, null) },
                ) { Text(stringResource(R.string.settings_editions, state.editions.size)) }
            }

            if (BuildConfig.DEBUG) {
                SectionTitle(stringResource(R.string.settings_debug))
                ListItem(
                    supportingContent = {
                        Text(
                            if (s.timeTravelOffset == 0L) stringResource(R.string.settings_time_travel_off)
                            else stringResource(R.string.settings_time_travel_on, TimeFormat.dayTime(System.currentTimeMillis() / 1000 + s.timeTravelOffset)),
                        )
                    },
                    leadingContent = { AppIcon(R.drawable.ic_bug, null) },
                ) { Text(stringResource(R.string.settings_time_travel)) }
                Row(
                    Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(onClick = { vm.timeTravel(LocalDateTime.of(2025, 12, 24, 20, 0)) }) { Text("24-12-2025") }
                    OutlinedButton(onClick = { vm.timeTravel(LocalDateTime.of(2025, 12, 27, 13, 55)) }) { Text("27-12-2025") }
                    TextButton(onClick = { vm.timeTravel(null) }) { Text(stringResource(R.string.settings_time_travel_reset)) }
                }
            }

            SectionTitle(stringResource(R.string.settings_about))
            ListItem(
                supportingContent = { Text(stringResource(R.string.settings_about_body)) },
                leadingContent = { AppIcon(R.drawable.ic_info, null) },
            ) { Text(stringResource(R.string.app_name) + " " + BuildConfig.VERSION_NAME) }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 4.dp),
    )
}

/** A setting with a connected button group (M3 Expressive) to pick one option. */
@Composable
private fun <T> Choice(
    icon: Int,
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    supporting: String? = null,
) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            AppIcon(icon, null)
            Column {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                if (supporting != null) {
                    Text(supporting, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Row(
            Modifier.padding(start = 40.dp, top = 8.dp).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
        ) {
            options.forEachIndexed { index, (value, label) ->
                ToggleButton(
                    checked = value == selected,
                    onCheckedChange = { onSelect(value) },
                    shapes = when (index) {
                        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                        options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                    },
                    modifier = Modifier.weight(1f).widthIn(min = 0.dp).semantics { role = Role.RadioButton },
                ) {
                    Text(label, maxLines = 1)
                }
            }
        }
    }
}
