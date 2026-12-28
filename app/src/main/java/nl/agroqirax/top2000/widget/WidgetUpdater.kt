package nl.agroqirax.top2000.widget

import kotlinx.coroutines.flow.MutableStateFlow
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.updateAll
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
import nl.agroqirax.top2000.core.schedule.Schedule
import nl.agroqirax.top2000.data.AppClock
import nl.agroqirax.top2000.data.db.AppDatabase
import nl.agroqirax.top2000.data.live.NowPlayingRepository
import nl.agroqirax.top2000.data.live.PlaybackStatus
import nl.agroqirax.top2000.data.prefs.SettingsRepository
import nl.agroqirax.top2000.notify.AlarmReceiver

/**
 * Keeps widgets current without network traffic: on every planned song change during the
 * broadcast (a non-waking alarm, so a sleeping phone isn't woken for it), hourly for countdowns,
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

    /** Arms the next refresh; widgets call this whenever they render. */
    suspend fun scheduleNext() {
        val now = clock.now()
        val schedule = nowPlaying.edition()?.schedule
        val next = when (schedule?.phaseAt(now)) {
            Schedule.Phase.LIVE -> schedule.order.asSequence().mapNotNull(schedule::planned).firstOrNull { it > now }?.plus(SETTLE_SECONDS)
            Schedule.Phase.BEFORE -> schedule.start
            else -> null
        }
        val at = minOf(next ?: Long.MAX_VALUE, now + HOUR)
        alarmManager.setWindow(AlarmManager.RTC, (at - clock.offsetSeconds) * 1000, WINDOW_MILLIS, tickIntent())
    }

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

    private companion object {
        const val TAG = "WidgetUpdater"
        const val HOUR = 3_600L
        const val SETTLE_SECONDS = 5L
        const val WINDOW_MILLIS = 60_000L
    }
}
