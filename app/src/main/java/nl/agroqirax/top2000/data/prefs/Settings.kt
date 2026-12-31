package nl.agroqirax.top2000.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import nl.agroqirax.top2000.BuildConfig
import nl.agroqirax.top2000.core.npo.VotingWindow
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

/** The bitrates of NPO's live audio (AAC over HLS, the same as NPO's own player). */
enum class StreamQuality(val kbps: Int) {
    NORMAL(128),
    HIGH(256),
    DATA_SAVER(64),
}

/** How much of NPO's visual radio stream (480p to 1080p) to allow. */
enum class VideoQuality(val maxHeight: Int) {
    /** Whatever fits the video's size on screen, as the connection allows. */
    AUTO(Int.MAX_VALUE),

    /** At most 480p, whatever the screen. */
    DATA_SAVER(480),
}

/**
 * How lists of an edition's songs are put in order, the same in all of them (the List page, the
 * search): [descending] from 2000 to 1 (as broadcast), and a header per 100 or per broadcast hour.
 */
data class ListSort(val descending: Boolean = false, val byTime: Boolean = false)

data class AppSettings(
    val colorSource: ColorSource,
    val themeMode: ThemeMode,
    val pureBlack: Boolean,
    val streamQuality: StreamQuality = StreamQuality.NORMAL,
    val videoQuality: VideoQuality = VideoQuality.AUTO,
    /** Be silent during the ads around the hour. */
    val muteAds: Boolean = false,
    /** And during the news between them; only with [muteAds]. */
    val muteNews: Boolean = false,
    /** Notify of favourites this many minutes before the planned start. */
    val leadMinutes: Int = 10,
    /** Debug option: seconds added to the real clock to replay a past broadcast. */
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
        val muteAds = booleanPreferencesKey("mute_ads")
        val muteNews = booleanPreferencesKey("mute_news")
        /** Until 0.3.2 the app had its own switch for these, besides the notification channel's. */
        val notifyFavorites = booleanPreferencesKey("notify_favorites")
        val votingOpens = longPreferencesKey("voting_opens")
        val votingCloses = longPreferencesKey("voting_closes")
        val votingNotified = stringPreferencesKey("voting_notified")
        val leadMinutes = intPreferencesKey("lead_minutes")
        val notifiedUntil = longPreferencesKey("notified_until")
        val askedNotificationPermission = booleanPreferencesKey("asked_notification_permission")
        val timeTravelOffset = longPreferencesKey("time_travel_offset")
        val seedVersion = intPreferencesKey("seed_version")
        val lastSync = longPreferencesKey("last_sync")
        val widgetPreviews = stringPreferencesKey("widget_previews")
        val lastScrape = longPreferencesKey("last_scrape")
        // Learned against NPO's start times; the older keys (lyrics_offset_ms, against the
        // Icecast titles, and lyrics_video_offset_ms) measured something else.
        val lyricsOffset = longPreferencesKey("lyrics_npo_offset_ms")
        val lyricsOffsetElsewhere = longPreferencesKey("lyrics_elsewhere_offset_ms")
        val debugUnlocked = booleanPreferencesKey("debug_unlocked")
        val listDescending = booleanPreferencesKey("list_descending")
        val listByTime = booleanPreferencesKey("list_by_time")
        val playerInList = booleanPreferencesKey("player_in_list")
    }

    /** The cover on air (NPO red until there is one). */
    private val defaultColorSource = ColorSource.SONG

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
            muteAds = p[Keys.muteAds] ?: false,
            muteNews = p[Keys.muteNews] ?: false,
            leadMinutes = p[Keys.leadMinutes] ?: 10,
            timeTravelOffset = p[Keys.timeTravelOffset] ?: 0L,
        )
    }

    suspend fun setColorSource(value: ColorSource) = edit { it[Keys.colorSource] = value.name }
    suspend fun setThemeMode(value: ThemeMode) = edit { it[Keys.themeMode] = value.name }
    suspend fun setPureBlack(value: Boolean) = edit { it[Keys.pureBlack] = value }
    suspend fun setStreamQuality(value: StreamQuality) = edit { it[Keys.streamQuality] = value.name }
    suspend fun setVideoQuality(value: VideoQuality) = edit { it[Keys.videoQuality] = value.name }
    suspend fun setMuteAds(value: Boolean) = edit { it[Keys.muteAds] = value }
    suspend fun setMuteNews(value: Boolean) = edit { it[Keys.muteNews] = value }
    suspend fun setLeadMinutes(value: Int) = edit { it[Keys.leadMinutes] = value }

    /** True once, when favourites' notifications were turned off with the app's old switch. */
    suspend fun takeFavoritesTurnedOff(): Boolean {
        val off = context.dataStore.data.first()[Keys.notifyFavorites] == false
        if (off) edit { it.remove(Keys.notifyFavorites) }
        return off
    }

    /** The last voting times NPO announced. */
    suspend fun votingWindow(): VotingWindow? = context.dataStore.data.first().let { p ->
        VotingWindow(p[Keys.votingOpens] ?: return null, p[Keys.votingCloses] ?: return null)
    }
    suspend fun setVotingWindow(value: VotingWindow) = edit {
        it[Keys.votingOpens] = value.opens
        it[Keys.votingCloses] = value.closes
    }

    /** Which voting notification came last (see VotingReminders). */
    suspend fun votingNotified(): String? = context.dataStore.data.first()[Keys.votingNotified]
    suspend fun setVotingNotified(value: String) = edit { it[Keys.votingNotified] = value }

    /** Planned time (clock seconds) up to which favourite alerts have been posted. */
    suspend fun notifiedUntil(): Long = context.dataStore.data.first()[Keys.notifiedUntil] ?: 0L
    suspend fun setNotifiedUntil(value: Long) = edit { it[Keys.notifiedUntil] = value }
    suspend fun askedNotificationPermission(): Boolean = context.dataStore.data.first()[Keys.askedNotificationPermission] ?: false
    suspend fun setAskedNotificationPermission() = edit { it[Keys.askedNotificationPermission] = true }
    suspend fun setTimeTravelOffset(value: Long) = edit { it[Keys.timeTravelOffset] = value }

    /** Whether the debug options show in Settings: from the start in debug builds, otherwise by tapping About a few times. */
    val debugUnlocked: Flow<Boolean> = context.dataStore.data.map { it[Keys.debugUnlocked] ?: BuildConfig.DEBUG }.distinctUntilChanged()
    suspend fun setDebugUnlocked(value: Boolean) = edit { it[Keys.debugUnlocked] = value }

    /**
     * Milliseconds between a song's start as NPO lists it and its lyrics' time 0, as learned from
     * tap-to-sync. Kept out of [settings] so adjusting it doesn't redraw the whole theme.
     */
    val lyricsOffset: Flow<Long> = context.dataStore.data.map { it[Keys.lyricsOffset] ?: 0L }.distinctUntilChanged()
    suspend fun setLyricsOffset(value: Long) = edit { it[Keys.lyricsOffset] = value }

    /**
     * The same for a listener who hears the broadcast elsewhere (a TV, a radio), which runs more or
     * less behind than the app's own streams. Null until it's set.
     */
    val lyricsOffsetElsewhere: Flow<Long?> = context.dataStore.data.map { it[Keys.lyricsOffsetElsewhere] }.distinctUntilChanged()
    suspend fun setLyricsOffsetElsewhere(value: Long) = edit { it[Keys.lyricsOffsetElsewhere] = value }

    /** The lists' order and groups, as last set. Kept out of [settings], like [lyricsOffset]. */
    val listSort: Flow<ListSort> = context.dataStore.data
        .map { ListSort(it[Keys.listDescending] ?: false, it[Keys.listByTime] ?: false) }
        .distinctUntilChanged()
    suspend fun setListSort(value: ListSort) = edit {
        it[Keys.listDescending] = value.descending
        it[Keys.listByTime] = value.byTime
    }

    /** Debug: the player is an item of the list, at the song on air; otherwise it's pinned above the list. */
    val playerInList: Flow<Boolean> = context.dataStore.data.map { it[Keys.playerInList] ?: true }.distinctUntilChanged()
    suspend fun setPlayerInList(value: Boolean) = edit { it[Keys.playerInList] = value }

    suspend fun seedVersion(): Int = context.dataStore.data.first()[Keys.seedVersion] ?: 0
    suspend fun setSeedVersion(value: Int) = edit { it[Keys.seedVersion] = value }
    /** What the widget picker's previews were last made for (see WidgetUpdater.publishPreviews). */
    suspend fun widgetPreviews(): String? = context.dataStore.data.first()[Keys.widgetPreviews]
    suspend fun setWidgetPreviews(value: String) = edit { it[Keys.widgetPreviews] = value }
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
