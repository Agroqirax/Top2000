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

data class AppSettings(
    val colorSource: ColorSource,
    val themeMode: ThemeMode,
    val pureBlack: Boolean,
    /** Debug only: seconds added to the real clock to replay a past broadcast. */
    val timeTravelOffset: Long,
)

private val Context.dataStore by preferencesDataStore(name = "settings")

class SettingsRepository(private val context: Context) {
    private object Keys {
        val colorSource = stringPreferencesKey("color_source")
        val themeMode = stringPreferencesKey("theme_mode")
        val pureBlack = booleanPreferencesKey("pure_black")
        val timeTravelOffset = longPreferencesKey("time_travel_offset")
        val seedVersion = intPreferencesKey("seed_version")
        val lastSync = longPreferencesKey("last_sync")
        val lastScrape = longPreferencesKey("last_scrape")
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
            timeTravelOffset = p[Keys.timeTravelOffset] ?: 0L,
        )
    }

    suspend fun setColorSource(value: ColorSource) = edit { it[Keys.colorSource] = value.name }
    suspend fun setThemeMode(value: ThemeMode) = edit { it[Keys.themeMode] = value.name }
    suspend fun setPureBlack(value: Boolean) = edit { it[Keys.pureBlack] = value }
    suspend fun setTimeTravelOffset(value: Long) = edit { it[Keys.timeTravelOffset] = value }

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
