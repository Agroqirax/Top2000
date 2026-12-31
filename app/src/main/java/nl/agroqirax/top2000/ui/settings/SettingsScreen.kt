package nl.agroqirax.top2000.ui.settings

import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import nl.agroqirax.top2000.ui.components.bottomWithOverlay
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import nl.agroqirax.top2000.notify.Notifications
import nl.agroqirax.top2000.startOrSay
import android.widget.Toast
import androidx.compose.runtime.mutableIntStateOf
import android.content.pm.verify.domain.DomainVerificationManager
import android.content.pm.verify.domain.DomainVerificationUserState
import android.os.Build
import android.provider.Settings
import androidx.annotation.RequiresApi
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
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.lifecycle.compose.LifecycleResumeEffect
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
import nl.agroqirax.top2000.data.prefs.StreamQuality
import nl.agroqirax.top2000.data.prefs.VideoQuality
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
    fun setStreamQuality(value: StreamQuality) = launch { prefs.setStreamQuality(value) }
    fun setVideoQuality(value: VideoQuality) = launch { prefs.setVideoQuality(value) }
    fun setMuteAds(value: Boolean) = launch { prefs.setMuteAds(value) }
    fun setMuteNews(value: Boolean) = launch { prefs.setMuteNews(value) }
    fun setLeadMinutes(value: Int) = launch { prefs.setLeadMinutes(value) }
    fun enabledNotifications() = container.notifications.enabledChannels()
    fun canScheduleExact() = container.alarms.canScheduleExact()
    fun notifyNextNow() = launch { container.alarms.notifyNextNow() }

    /** Debug: pretend it is [target] (Amsterdam time), or back to real time when null. */
    fun timeTravel(target: LocalDateTime?) = launch {
        val offset = target?.let { it.atZone(AMSTERDAM).toEpochSecond() - System.currentTimeMillis() / 1000 } ?: 0L
        prefs.setTimeTravelOffset(offset)
    }

    val debugUnlocked = prefs.debugUnlocked
    val playerInList = prefs.playerInList

    fun setPlayerInList(value: Boolean) = launch { prefs.setPlayerInList(value) }

    fun setDebugUnlocked(value: Boolean) = launch {
        prefs.setDebugUnlocked(value)
        // Hidden options shouldn't keep changing the app.
        if (!value) {
            prefs.setTimeTravelOffset(0L)
            prefs.setPlayerInList(true)
        }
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

/** Taps on About that show the debug options. */
private const val DEBUG_TAPS = 7

@Composable
fun SettingsScreen(onBack: (() -> Unit)?, onImport: () -> Unit, onOpenDebug: () -> Unit = {}) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val vm: SettingsViewModel = viewModel { SettingsViewModel(context.container) }
    val state by vm.state.collectAsStateWithLifecycle()
    val s = state.settings
    val debugUnlocked by vm.debugUnlocked.collectAsStateWithLifecycle(false)
    val playerInList by vm.playerInList.collectAsStateWithLifecycle(true)
    var timeTravelOpen by remember { mutableStateOf(false) }
    var aboutTaps by remember { mutableIntStateOf(0) }
    var toast by remember { mutableStateOf<Toast?>(null) }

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
        val scroll = rememberScrollState()
        Column(
            Modifier
                .padding(top = padding.calculateTopPadding())
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(bottom = padding.bottomWithOverlay(16.dp)),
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
                        context.startOrSay(
                            Intent(Settings.ACTION_APP_LOCALE_SETTINGS, "package:${context.packageName}".toUri()),
                        )
                    },
                    supportingContent = { Text(stringResource(R.string.settings_language_body)) },
                    leadingContent = { AppIcon(R.drawable.ic_language, null) },
                    trailingContent = { AppIcon(R.drawable.ic_chevron_right, null) },
                ) { Text(stringResource(R.string.settings_language)) }
            }

            SectionTitle(stringResource(R.string.settings_notifications))
            NotificationSettings(s, vm)

            SectionTitle(stringResource(R.string.settings_listening))
            Choice(
                icon = R.drawable.ic_headphones,
                title = stringResource(R.string.settings_stream_quality),
                supporting = stringResource(R.string.settings_stream_body, s.streamQuality.kbps, s.streamQuality.kbps * 3600 / 8 / 1000),
                options = listOf(
                    StreamQuality.DATA_SAVER to stringResource(R.string.settings_stream_saver),
                    StreamQuality.NORMAL to stringResource(R.string.settings_stream_normal),
                    StreamQuality.HIGH to stringResource(R.string.settings_stream_high),
                ),
                selected = s.streamQuality,
                onSelect = vm::setStreamQuality,
            )
            Choice(
                icon = R.drawable.ic_live_tv,
                title = stringResource(R.string.settings_video_quality),
                supporting = stringResource(
                    when (s.videoQuality) {
                        VideoQuality.AUTO -> R.string.settings_video_auto_body
                        VideoQuality.DATA_SAVER -> R.string.settings_video_saver_body
                    },
                ),
                options = listOf(
                    VideoQuality.DATA_SAVER to stringResource(R.string.settings_stream_saver),
                    VideoQuality.AUTO to stringResource(R.string.settings_video_auto),
                ),
                selected = s.videoQuality,
                onSelect = vm::setVideoQuality,
            )
            ListItem(
                onClick = { vm.setMuteAds(!s.muteAds) },
                supportingContent = { Text(stringResource(R.string.settings_mute_ads_body)) },
                leadingContent = { AppIcon(R.drawable.ic_volume_off, null) },
                trailingContent = { Switch(checked = s.muteAds, onCheckedChange = null) },
            ) { Text(stringResource(R.string.settings_mute_ads)) }
            if (s.muteAds) {
                ListItem(
                    onClick = { vm.setMuteNews(!s.muteNews) },
                    supportingContent = { Text(stringResource(R.string.settings_mute_news_body)) },
                    leadingContent = { AppIcon(R.drawable.ic_radio, null) },
                    trailingContent = { Switch(checked = s.muteNews, onCheckedChange = null) },
                ) { Text(stringResource(R.string.settings_mute_news)) }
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
            ListItem(
                onClick = onImport,
                supportingContent = { Text(stringResource(R.string.settings_import_body)) },
                leadingContent = { AppIcon(R.drawable.ic_upload, null) },
                trailingContent = { AppIcon(R.drawable.ic_chevron_right, null) },
            ) { Text(stringResource(R.string.import_title)) }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) LinkSettings()
            if (state.editions.isNotEmpty()) {
                ListItem(
                    supportingContent = { Text("${state.editions.min()}–${state.editions.max()}") },
                    leadingContent = { AppIcon(R.drawable.ic_history, null) },
                ) { Text(pluralStringResource(R.plurals.settings_editions, state.editions.size, state.editions.size)) }
            }

            if (debugUnlocked) {
                SectionTitle(stringResource(R.string.settings_debug))
                ListItem(
                    onClick = { vm.setPlayerInList(!playerInList) },
                    supportingContent = { Text(stringResource(if (playerInList) R.string.settings_player_in_list_on else R.string.settings_player_in_list_off)) },
                    leadingContent = { AppIcon(R.drawable.ic_music_note, null) },
                    trailingContent = { Switch(checked = playerInList, onCheckedChange = null) },
                ) { Text(stringResource(R.string.settings_player_in_list)) }
                ListItem(
                    onClick = { timeTravelOpen = true },
                    supportingContent = {
                        Text(
                            if (s.timeTravelOffset == 0L) stringResource(R.string.settings_time_travel_off)
                            else stringResource(R.string.settings_time_travel_on, TimeFormat.dayTime(System.currentTimeMillis() / 1000 + s.timeTravelOffset)),
                        )
                    },
                    leadingContent = { AppIcon(R.drawable.ic_bug, null) },
                ) { Text(stringResource(R.string.settings_time_travel)) }
                ListItem(
                    onClick = onOpenDebug,
                    leadingContent = { AppIcon(R.drawable.ic_equalizer, null) },
                    trailingContent = { AppIcon(R.drawable.ic_chevron_right, null) },
                ) { Text(stringResource(R.string.settings_debug_live)) }
                ListItem(
                    onClick = vm::notifyNextNow,
                    leadingContent = { AppIcon(R.drawable.ic_notifications, null) },
                ) { Text(stringResource(R.string.settings_debug_alert)) }
                ListItem(
                    onClick = { vm.setDebugUnlocked(false) },
                    supportingContent = { Text(stringResource(R.string.settings_debug_hide_body)) },
                    leadingContent = { AppIcon(R.drawable.ic_close, null) },
                ) { Text(stringResource(R.string.settings_debug_hide)) }
                if (timeTravelOpen) {
                    TimeTravelDialog(
                        editionYear = state.editions.maxOrNull() ?: LocalDateTime.now().year,
                        offsetSeconds = s.timeTravelOffset,
                        onSet = { vm.timeTravel(it); timeTravelOpen = false },
                        onOff = { vm.timeTravel(null); timeTravelOpen = false },
                        onDismiss = { timeTravelOpen = false },
                    )
                }
            }

            SectionTitle(stringResource(R.string.settings_about))
            ListItem(
                // Like Android's developer options: tapping the version a few times shows the debug options.
                onClick = {
                    toast?.cancel()
                    if (debugUnlocked) {
                        toast = Toast.makeText(context, R.string.settings_debug_already, Toast.LENGTH_SHORT).also { it.show() }
                        return@ListItem
                    }
                    aboutTaps++
                    val left = DEBUG_TAPS - aboutTaps
                    toast = when {
                        left <= 0 -> {
                            vm.setDebugUnlocked(true)
                            Toast.makeText(context, R.string.settings_debug_shown, Toast.LENGTH_SHORT)
                        }
                        left <= 4 -> Toast.makeText(context, resources.getQuantityString(R.plurals.settings_debug_steps, left, left), Toast.LENGTH_SHORT)
                        else -> null
                    }
                    toast?.show()
                },
                supportingContent = { Text(stringResource(R.string.settings_about_body)) },
                leadingContent = { AppIcon(R.drawable.ic_info, null) },
            ) { Text(stringResource(R.string.app_name) + " " + BuildConfig.VERSION_NAME) }
        }
    }
}

@Composable
private fun NotificationSettings(s: AppSettings, vm: SettingsViewModel) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    // These can change in system settings while we're away: re-check on every resume.
    var enabled by remember { mutableStateOf<List<String>?>(null) }
    var exact by remember { mutableStateOf(true) }
    LifecycleResumeEffect(Unit) {
        enabled = vm.enabledNotifications()
        exact = vm.canScheduleExact()
        onPauseOrDispose {}
    }
    fun openSettings() = context.startOrSay(
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
    )
    fun mayExplain() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && activity != null &&
        ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.POST_NOTIFICATIONS)
    var couldExplain by remember { mutableStateOf(false) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        enabled = vm.enabledNotifications()
        // Refused without a change in this: Android no longer asks, after being refused twice.
        if (!granted && !couldExplain && !mayExplain()) openSettings()
    }
    // Which kinds there are, and turning them on or off, is left to Android: one place for it.
    ListItem(
        onClick = {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                couldExplain = mayExplain()
                request.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                openSettings()
            }
        },
        supportingContent = {
            val names = enabled.orEmpty().mapNotNull {
                when (it) {
                    Notifications.CHANNEL_COMING_UP -> stringResource(R.string.settings_notify_favorites)
                    Notifications.CHANNEL_NEW_LIST -> stringResource(R.string.settings_notify_list)
                    Notifications.CHANNEL_VOTING -> stringResource(R.string.settings_notify_voting)
                    else -> null
                }
            }
            Text(
                if (enabled?.isEmpty() == true) stringResource(R.string.settings_notify_off)
                else names.joinToString(", ").replaceFirstChar { it.uppercase() },
            )
        },
        leadingContent = { AppIcon(R.drawable.ic_notifications, null) },
        trailingContent = { AppIcon(R.drawable.ic_chevron_right, null) },
    ) { Text(stringResource(R.string.settings_notify)) }
    if (Notifications.CHANNEL_COMING_UP in enabled.orEmpty()) {
        Choice(
            icon = R.drawable.ic_timer,
            title = stringResource(R.string.settings_lead_time),
            // Plain numbers: five "N min" buttons don't fit next to each other on a phone.
            options = listOf(0, 5, 10, 15, 30).map { it to it.toString() },
            selected = s.leadMinutes,
            onSelect = vm::setLeadMinutes,
            supporting = stringResource(R.string.settings_lead_time_minutes),
        )
    }
    // Also without the alerts: the widgets keep time with the same alarms.
    if (!exact && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        ListItem(
            onClick = {
                context.startOrSay(
                    Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, "package:${context.packageName}".toUri()),
                )
            },
            supportingContent = { Text(stringResource(R.string.settings_exact_body)) },
            leadingContent = { AppIcon(R.drawable.ic_schedule, null) },
            trailingContent = { AppIcon(R.drawable.ic_chevron_right, null) },
        ) { Text(stringResource(R.string.settings_exact)) }
    }
}

/**
 * Android 12+ opens unverified web links in the browser until the user adds them under "Open by
 * default". Show whether they did, and take them there.
 */
@RequiresApi(Build.VERSION_CODES.S)
@Composable
private fun LinkSettings() {
    val context = LocalContext.current
    // Each site (nporadio2.nl, npo.nl, with and without www) is allowed separately.
    var allowed by remember { mutableStateOf(0 to 0) }
    LifecycleResumeEffect(Unit) {
        val hosts = context.getSystemService(DomainVerificationManager::class.java)
            ?.getDomainVerificationUserState(context.packageName)?.hostToStateMap?.values.orEmpty()
        allowed = hosts.count { it != DomainVerificationUserState.DOMAIN_STATE_NONE } to hosts.size
        onPauseOrDispose {}
    }
    val (on, total) = allowed
    val enabled = total > 0 && on == total
    ListItem(
        onClick = {
            context.startOrSay(Intent(Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS, "package:${context.packageName}".toUri()))
        },
        supportingContent = {
            Text(
                stringResource(
                    when {
                        enabled -> R.string.settings_links_on
                        on > 0 -> R.string.settings_links_partly
                        else -> R.string.settings_links_off
                    },
                ),
            )
        },
        leadingContent = { AppIcon(R.drawable.ic_open_in_new, null) },
        trailingContent = { AppIcon(R.drawable.ic_chevron_right, null) },
    ) { Text(stringResource(R.string.settings_links)) }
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
