package nl.agroqirax.top2000.data.prefs

import android.content.Context
import android.os.Build
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** Where the Material colour scheme comes from. */
enum class ColorSource {
    /** Wallpaper-based dynamic colour (Android 12+). */
    DEVICE,

    /** Static NPO Radio 2 red. */
    NPO,

    /** The cover of the song currently playing (song pages use their own cover). */
    SONG,
}

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** NPO's Icecast streams for Radio 2. */
enum class StreamQuality(val url: String, val kbps: Int) {
    NORMAL("https://icecast.omroep.nl/radio2-bb-aac", 64),
    HIGH("https://icecast.omroep.nl/radio2-bb-mp3", 192),
    DATA_SAVER("https://icecast.omroep.nl/radio2-sb-aac", 32),
}

/** How much of NPO's visual radio stream (480p to 1080p) to allow. */
enum class VideoQuality(val maxHeight: Int) {
    /** Whatever fits the video's size on screen, as the connection allows. */
    AUTO(Int.MAX_VALUE),

    /** At most 480p, whatever the screen. */
    DATA_SAVER(480),
}

data class AppSettings(
    val colorSource: ColorSource,
    val themeMode: ThemeMode,
    val pureBlack: Boolean,
    val streamQuality: StreamQuality = StreamQuality.NORMAL,
    val videoQuality: VideoQuality = VideoQuality.AUTO,
    /** Notify before favourites are broadcast. */
    val notifyFavorites: Boolean = true,
    /** Minutes before the planned start. */
    val leadMinutes: Int = 10,
    /** Debug only: seconds added to the real clock to replay a past broadcast. */
    val timeTravelOffset: Long,
)

private val Context.dataStore by preferencesDataStore(name = "settings")

class SettingsRepository(private val context: Context) {
    private object Keys {
        val colorSource = stringPreferencesKey("color_source")
        val themeMode = stringPreferencesKey("theme_mode")
        val pureBlack = booleanPreferencesKey("pure_black")
        val streamQuality = stringPreferencesKey("stream_quality")
        val videoQuality = stringPreferencesKey("video_quality")
        val notifyFavorites = booleanPreferencesKey("notify_favorites")
        val leadMinutes = intPreferencesKey("lead_minutes")
        val notifiedUntil = longPreferencesKey("notified_until")
        val askedNotificationPermission = booleanPreferencesKey("asked_notification_permission")
        val timeTravelOffset = longPreferencesKey("time_travel_offset")
        val seedVersion = intPreferencesKey("seed_version")
        val lastSync = longPreferencesKey("last_sync")
        val lastScrape = longPreferencesKey("last_scrape")
        val lyricsOffset = longPreferencesKey("lyrics_offset_ms")
        val lyricsVideoOffset = longPreferencesKey("lyrics_video_offset_ms")
        val debugUnlocked = booleanPreferencesKey("debug_unlocked")
    }

    private val defaultColorSource =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) ColorSource.DEVICE else ColorSource.NPO

    val settings: Flow<AppSettings> = context.dataStore.data.map { p ->
        AppSettings(
            colorSource = p[Keys.colorSource]?.let { runCatching { ColorSource.valueOf(it) }.getOrNull() }
                ?: defaultColorSource,
            themeMode = p[Keys.themeMode]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                ?: ThemeMode.SYSTEM,
            pureBlack = p[Keys.pureBlack] ?: false,
            streamQuality = p[Keys.streamQuality]?.let { runCatching { StreamQuality.valueOf(it) }.getOrNull() }
                ?: StreamQuality.NORMAL,
            videoQuality = p[Keys.videoQuality]?.let { runCatching { VideoQuality.valueOf(it) }.getOrNull() }
                ?: VideoQuality.AUTO,
            notifyFavorites = p[Keys.notifyFavorites] ?: true,
            leadMinutes = p[Keys.leadMinutes] ?: 10,
            timeTravelOffset = p[Keys.timeTravelOffset] ?: 0L,
        )
    }

    suspend fun setColorSource(value: ColorSource) = edit { it[Keys.colorSource] = value.name }
    suspend fun setThemeMode(value: ThemeMode) = edit { it[Keys.themeMode] = value.name }
    suspend fun setPureBlack(value: Boolean) = edit { it[Keys.pureBlack] = value }
    suspend fun setStreamQuality(value: StreamQuality) = edit { it[Keys.streamQuality] = value.name }
    suspend fun setVideoQuality(value: VideoQuality) = edit { it[Keys.videoQuality] = value.name }
    suspend fun setNotifyFavorites(value: Boolean) = edit { it[Keys.notifyFavorites] = value }
    suspend fun setLeadMinutes(value: Int) = edit { it[Keys.leadMinutes] = value }

    /** Planned time (clock seconds) up to which favourite alerts have been posted. */
    suspend fun notifiedUntil(): Long = context.dataStore.data.first()[Keys.notifiedUntil] ?: 0L
    suspend fun setNotifiedUntil(value: Long) = edit { it[Keys.notifiedUntil] = value }
    suspend fun askedNotificationPermission(): Boolean = context.dataStore.data.first()[Keys.askedNotificationPermission] ?: false
    suspend fun setAskedNotificationPermission() = edit { it[Keys.askedNotificationPermission] = true }
    suspend fun setTimeTravelOffset(value: Long) = edit { it[Keys.timeTravelOffset] = value }

    /** Whether the debug options show in Settings (revealed by tapping About a few times). */
    val debugUnlocked: Flow<Boolean> = context.dataStore.data.map { it[Keys.debugUnlocked] ?: false }.distinctUntilChanged()
    suspend fun setDebugUnlocked(value: Boolean) = edit { it[Keys.debugUnlocked] = value }

    /**
     * Milliseconds between NPO's ICY title change and the song really starting, as learned from
     * tap-to-sync. Kept out of [settings] so adjusting it doesn't redraw the whole theme.
     */
    val lyricsOffset: Flow<Long> = context.dataStore.data.map { it[Keys.lyricsOffset] ?: 0L }.distinctUntilChanged()
    suspend fun setLyricsOffset(value: Long) = edit { it[Keys.lyricsOffset] = value }

    /** The same for the visual radio: between the song's start as NPO lists it and the song really starting. */
    val lyricsVideoOffset: Flow<Long> = context.dataStore.data.map { it[Keys.lyricsVideoOffset] ?: 0L }.distinctUntilChanged()
    suspend fun setLyricsVideoOffset(value: Long) = edit { it[Keys.lyricsVideoOffset] = value }

    suspend fun seedVersion(): Int = context.dataStore.data.first()[Keys.seedVersion] ?: 0
    suspend fun setSeedVersion(value: Int) = edit { it[Keys.seedVersion] = value }
    suspend fun lastSync(): Long = context.dataStore.data.first()[Keys.lastSync] ?: 0L
    suspend fun setLastSync(value: Long) = edit { it[Keys.lastSync] = value }
    suspend fun lastScrape(): Long = context.dataStore.data.first()[Keys.lastScrape] ?: 0L
    suspend fun setLastScrape(value: Long) = edit { it[Keys.lastScrape] = value }
    val lastSyncFlow: Flow<Long> = context.dataStore.data.map { it[Keys.lastSync] ?: 0L }

    private suspend fun edit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        context.dataStore.edit(block)
    }
}

@Suppress("unused")
private fun Preferences.debugString() = asMap().entries.joinToString()
