package nl.agroqirax.top2000.notify

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import nl.agroqirax.top2000.data.AppClock
import nl.agroqirax.top2000.data.db.AppDatabase
import nl.agroqirax.top2000.data.prefs.SettingsRepository

/** Exact alarms need the "Alarms & reminders" permission on Android 12+. */
fun AlarmManager.mayBeExact(): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || canScheduleExactAlarms()

/** After its planned start a song counts as on air for this long. */
const val ON_AIR_SECONDS = 5 * 60L

/** Countdowns end this much before the planned start: redrawing takes a moment, and they'd run below zero. */
const val COUNTDOWN_EARLY_SECONDS = 5L

/**
 * "Your favourite is up in 10 minutes" alerts, from the local plan only (no network): the plan is
 * accurate to a minute or two. One alarm at a time: when it fires, every alert that is due is
 * posted and the next alarm is set. A second alarm, at each favourite's start, turns the countdown
 * in its notification into "on air now": Android's countdowns go on below zero by themselves.
 * Also with these notifications turned off, as that's up to Android and can change at any time: then
 * nothing is posted.
 */
class FavoriteAlarms(
    private val context: Context,
    private val db: AppDatabase,
    private val settings: SettingsRepository,
    private val clock: AppClock,
    private val notifications: Notifications,
) {
    private val alarmManager = context.getSystemService(AlarmManager::class.java)
    private val mutex = Mutex()

    fun canScheduleExact(): Boolean = alarmManager.mayBeExact()

    suspend fun reschedule() = mutex.withLock {
        scheduleNext()
        scheduleStart()
    }

    suspend fun onAlarm() = mutex.withLock {
        val s = settings.settings.first()
        val edition = db.editions().latest()
        if (edition != null) {
            val now = clock.now()
            val lead = s.leadMinutes * 60L
            var until = validNotifiedUntil(now, lead)
            val due = db.favorites().upcomingAlerts(edition.year, until).takeWhile { it.plannedTime - lead <= now + EARLY_SECONDS }
            for (alert in due) {
                if (alert.plannedTime >= now - STALE_SECONDS) notifications.favoriteSoon(alert, youtubeId(alert.trackId))
                until = maxOf(until, alert.plannedTime)
            }
            settings.setNotifiedUntil(until)
            Log.i(TAG, "Alarm: posted ${due.size} alert(s)")
        }
        scheduleNext()
        scheduleStart()
    }

    /** A favourite starts: its notification, if it's still there, stops counting down. */
    suspend fun onStart() = mutex.withLock {
        val edition = db.editions().latest()
        if (edition != null) {
            val now = clock.now()
            db.favorites().upcomingAlerts(edition.year, now - ON_AIR_SECONDS)
                .takeWhile { it.plannedTime <= now + COUNTDOWN_EARLY_SECONDS }
                .filter { notifications.isShowing(it) }
                .forEach { notifications.favoriteSoon(it, youtubeId(it.trackId)) }
        }
        scheduleStart()
    }

    /** Debug: post the next alert right away. */
    suspend fun notifyNextNow(): Boolean {
        val edition = db.editions().latest() ?: return false
        val next = db.favorites().upcomingAlerts(edition.year, clock.now()).firstOrNull() ?: return false
        notifications.favoriteSoon(next, youtubeId(next.trackId))
        return true
    }

    private suspend fun youtubeId(trackId: String): String? = db.tracks().details(trackId)?.youtubeId

    private suspend fun scheduleNext() {
        val s = settings.settings.first()
        val edition = db.editions().latest()
        if (edition == null) return cancel()
        val now = clock.now()
        val lead = s.leadMinutes * 60L
        val after = maxOf(validNotifiedUntil(now, lead), now - STALE_SECONDS)
        val next = db.favorites().upcomingAlerts(edition.year, after).firstOrNull() ?: return cancel()
        val alertAt = maxOf(next.plannedTime - lead, now)
        // The alarm runs on real time; the app clock may be time-travelling (debug).
        val triggerMillis = (alertAt - clock.offsetSeconds) * 1000
        val pending = alarmIntent()
        if (canScheduleExact()) {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, pending)
        } else {
            alarmManager.setWindow(AlarmManager.RTC_WAKEUP, triggerMillis - WINDOW_MILLIS / 2, WINDOW_MILLIS, pending)
        }
        Log.i(TAG, "Next alert for #${next.position} at clock ${alertAt} (in ${alertAt - now} s, exact=${canScheduleExact()})")
    }

    /**
     * The alarm for the next favourite's start. It doesn't wake a sleeping phone (nobody sees the
     * countdown then) but fires once it wakes. Without exact alarms it could come minutes late, so
     * then there's none, and no countdown to stop either (see [Notifications.favoriteSoon]).
     */
    private suspend fun scheduleStart() {
        val pending = alarmIntent(AlarmReceiver.ACTION_FAVORITE_START, START_REQUEST)
        val now = clock.now()
        val next = db.editions().latest()?.takeIf { canScheduleExact() }
            ?.let { db.favorites().upcomingAlerts(it.year, now + COUNTDOWN_EARLY_SECONDS).firstOrNull() }
            ?: return alarmManager.cancel(pending)
        alarmManager.setExact(AlarmManager.RTC, (next.plannedTime - COUNTDOWN_EARLY_SECONDS - clock.offsetSeconds) * 1000, pending)
    }

    /** After time-travelling backwards the stored mark lies in the "future": start over from now. */
    private suspend fun validNotifiedUntil(now: Long, lead: Long): Long {
        val stored = settings.notifiedUntil()
        if (stored <= now + lead + EARLY_SECONDS) return stored
        settings.setNotifiedUntil(now)
        return now
    }

    private fun cancel() = alarmManager.cancel(alarmIntent())

    private fun alarmIntent(action: String = AlarmReceiver.ACTION_FAVORITE_ALARM, request: Int = 0): PendingIntent = PendingIntent.getBroadcast(
        context,
        request,
        Intent(context, AlarmReceiver::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private companion object {
        const val TAG = "FavoriteAlarms"

        /** 1 is the widgets' (see WidgetUpdater). */
        const val START_REQUEST = 2
        /** Inexact alarms may fire a little early; post what's due within this margin. */
        const val EARLY_SECONDS = 90L
        /** Don't announce songs that started more than this long ago (phone was off, etc.). */
        const val STALE_SECONDS = 120L
        const val WINDOW_MILLIS = 2 * 60_000L
    }
}
