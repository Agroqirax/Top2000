package nl.agroqirax.top2000.widget

import kotlinx.coroutines.flow.MutableStateFlow
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.appwidget.updateAll
import androidx.glance.state.PreferencesGlanceStateDefinition
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import nl.agroqirax.top2000.core.live.LiveDelay
import nl.agroqirax.top2000.core.schedule.Schedule
import nl.agroqirax.top2000.data.AppClock
import nl.agroqirax.top2000.data.db.AppDatabase
import nl.agroqirax.top2000.data.live.NowPlayingRepository
import nl.agroqirax.top2000.data.live.PlaybackStatus
import nl.agroqirax.top2000.data.prefs.SettingsRepository
import nl.agroqirax.top2000.notify.AlarmReceiver
import nl.agroqirax.top2000.notify.mayBeExact

/**
 * Keeps widgets current without network traffic: on every planned song change and every minute during
 * the broadcast, when a countdown runs out, and hourly otherwise (with alarms that don't wake a sleeping phone),
 * and immediately when the app learns something new while it's open.
 */
class WidgetUpdater(
    private val context: Context,
    private val db: AppDatabase,
    private val settings: SettingsRepository,
    private val nowPlaying: NowPlayingRepository,
    private val clock: AppClock,
) {
    private val alarmManager = context.getSystemService(AlarmManager::class.java)

    /**
     * Bumped on every update request. Glance keeps a widget's session alive for a while (45 s, and
     * longer with every update) and an update then only recomposes it, so widgets reload their
     * data whenever this changes instead of showing what they loaded when the session started.
     */
    val revisions = MutableStateFlow(0L)

    suspend fun hasWidgets(): Boolean {
        val manager = GlanceAppWidgetManager(context)
        return manager.getGlanceIds(NowPlayingWidget::class.java).isNotEmpty() ||
            manager.getGlanceIds(CountdownWidget::class.java).isNotEmpty()
    }

    suspend fun updateAll() {
        if (!hasWidgets()) {
            alarmManager.cancel(tickIntent())
            return
        }
        revisions.value++
        NowPlayingWidget().updateAll(context)
        CountdownWidget().updateAll(context)
        // Running sessions don't call provideGlance again, so keep the refresh chain going here.
        scheduleNext()
    }

    /**
     * Gives the widget picker real pictures of the widgets (Android 15 and up; older versions show
     * the drawable from the widget's info). The system keeps them and only takes a few an hour, so
     * they're made again only when they'd look different: a new version, list, language or colours.
     */
    suspend fun publishPreviews() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return
        val song = previewSong(context) ?: return
        val installed = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
        val made = listOf(installed, song.year, context.resources.configuration.locales.toLanguageTags(), settings.settings.first().colorSource).joinToString("|")
        // Without its cover it isn't much of a preview: try again at the next start.
        if (settings.widgetPreviews() == made || widgetCover(context, song.coverUrl) == null) return
        val manager = GlanceAppWidgetManager(context)
        val results = listOf(manager.setWidgetPreviews(NowPlayingWidgetReceiver::class), manager.setWidgetPreviews(CountdownWidgetReceiver::class))
        if (results.all { it == GlanceAppWidgetManager.SET_WIDGET_PREVIEWS_RESULT_SUCCESS }) settings.setWidgetPreviews(made)
    }

    /**
     * Arms the next refresh; widgets call this whenever they render. Exact when allowed: Android
     * makes any other alarm up to [INEXACT_SECONDS] late. Never one that wakes the phone: with the
     * screen off it waits until it's on again.
     */
    suspend fun scheduleNext() {
        val now = clock.now()
        val exact = alarmManager.mayBeExact()
        val next = listOfNotNull(now + HOUR, nextOnAir(now, exact), nextCountdown(now, exact)).min().coerceAtLeast(now + 1)
        val millis = (next - clock.offsetSeconds) * 1000
        if (exact) {
            alarmManager.setExact(AlarmManager.RTC, millis, tickIntent())
        } else {
            alarmManager.setWindow(AlarmManager.RTC, millis, INEXACT_SECONDS * 1000, tickIntent())
        }
    }

    /**
     * When the now-playing widgets need a refresh: as the listener hears the next song start, which
     * is [LiveDelay.LISTENER_MS] after its planned time. During the broadcast also every minute, for
     * the progress bar (and for songs that start off plan), if alarms can be that precise.
     */
    private suspend fun nextOnAir(now: Long, exact: Boolean): Long? {
        if (GlanceAppWidgetManager(context).getGlanceIds(NowPlayingWidget::class.java).isEmpty()) return null
        val schedule = nowPlaying.edition()?.schedule ?: return null
        val heard = clock.heard()
        val change = when (schedule.phaseAt(heard)) {
            Schedule.Phase.LIVE -> schedule.order.asSequence().mapNotNull(schedule::planned).firstOrNull { it > heard } ?: schedule.end
            Schedule.Phase.BEFORE -> schedule.start
            else -> null
        } ?: return null
        val at = change + LiveDelay.LISTENER_MS / 1000 + SETTLE_SECONDS
        return if (exact && schedule.phaseAt(heard) == Schedule.Phase.LIVE) minOf(at, now + PROGRESS_SECONDS) else at
    }

    /** When the first of the countdown widgets reaches its song's start, or the end of it. */
    private suspend fun nextCountdown(now: Long, exact: Boolean): Long? =
        GlanceAppWidgetManager(context).getGlanceIds(CountdownWidget::class.java).mapNotNull { id ->
            val trackId = getAppWidgetState(context, PreferencesGlanceStateDefinition, id)[CountdownWidget.TRACK_ID]
            CountdownWidget.nextChange(CountdownWidget.resolve(context, trackId, now), now, exact)
        }.minOrNull()

    @OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
    fun start(scope: CoroutineScope) {
        // While the app is open or the stream plays, push what's on air straight to the widgets.
        scope.launch {
            combine(nowPlaying.foreground, nowPlaying.playback) { fg, pb -> fg || pb != PlaybackStatus.STOPPED }
                .distinctUntilChanged()
                .flatMapLatest { active ->
                    if (!active) emptyFlow() else nowPlaying.state.map { np ->
                        listOf(np.position, np.title, np.onAir?.pending, np.onAir?.start)
                    }
                }
                .distinctUntilChanged()
                .debounce(1_000)
                .collect { safely { updateAll() } }
        }
        // Play/pause right away, and also when it stops: the flow above goes quiet at that moment.
        scope.launch {
            nowPlaying.playback
                .map { it == PlaybackStatus.STOPPED }
                .distinctUntilChanged()
                .drop(1)
                .collect { safely { updateAll() } }
        }
        // Favourites and colours change what the widgets show.
        scope.launch {
            combine(db.favorites().observeIds(), settings.settings.map { listOf(it.colorSource, it.timeTravelOffset) }) { _, s -> s }
                .drop(1)
                .debounce(1_000)
                .collect { safely { updateAll() } }
        }
    }

    private suspend fun safely(block: suspend () -> Unit) {
        try {
            block()
        } catch (e: Exception) {
            Log.w(TAG, "Widget update failed", e)
        }
    }

    private fun tickIntent(): PendingIntent = PendingIntent.getBroadcast(
        context,
        1,
        Intent(context, AlarmReceiver::class.java).setAction(AlarmReceiver.ACTION_WIDGET_TICK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    companion object {
        /** The least room Android 12+ gives itself for alarms that aren't exact. */
        const val INEXACT_SECONDS = 10 * 60L

        private const val TAG = "WidgetUpdater"
        private const val HOUR = 3_600L
        private const val PROGRESS_SECONDS = 60L
        private const val SETTLE_SECONDS = 1L
    }
}
