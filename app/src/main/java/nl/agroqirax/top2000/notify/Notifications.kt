package nl.agroqirax.top2000.notify

import android.app.AlarmManager
import android.app.Notification
import androidx.core.net.toUri
import android.net.Uri
import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import android.text.format.DateUtils
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.withTimeoutOrNull
import nl.agroqirax.top2000.MainActivity
import nl.agroqirax.top2000.R
import nl.agroqirax.top2000.browserIntent
import nl.agroqirax.top2000.core.npo.AMSTERDAM
import nl.agroqirax.top2000.core.npo.VotingWindow
import nl.agroqirax.top2000.core.npo.CoverUrls
import nl.agroqirax.top2000.data.covers.CoverRepository
import nl.agroqirax.top2000.data.AppClock
import nl.agroqirax.top2000.data.db.AlertRow
import java.text.DateFormat
import java.time.Instant
import java.util.Date

/** Notification channels and the notifications the app posts. */
class Notifications(private val context: Context, private val clock: AppClock, private val covers: CoverRepository) {
    private val manager = NotificationManagerCompat.from(context)

    fun createChannels() {
        val system = context.getSystemService(NotificationManager::class.java)
        system.createNotificationChannels(
            listOf(
                NotificationChannel(CHANNEL_COMING_UP, context.getString(R.string.channel_coming_up), NotificationManager.IMPORTANCE_HIGH)
                    .apply { description = context.getString(R.string.channel_coming_up_body) },
                NotificationChannel(CHANNEL_NEW_LIST, context.getString(R.string.channel_new_list), NotificationManager.IMPORTANCE_DEFAULT)
                    .apply { description = context.getString(R.string.channel_new_list_body) },
                NotificationChannel(CHANNEL_VOTING_OPEN, context.getString(R.string.channel_voting_open), NotificationManager.IMPORTANCE_DEFAULT)
                    .apply { description = context.getString(R.string.channel_voting_open_body) },
                NotificationChannel(CHANNEL_VOTING_ENDS, context.getString(R.string.channel_voting_ends), NotificationManager.IMPORTANCE_DEFAULT)
                    .apply { description = context.getString(R.string.channel_voting_ends_body) },
            ),
        )
    }

    /**
     * For who turned them off with the app's old switch. An app may turn a channel down (not up),
     * as long as the user hasn't changed it in Android's settings.
     */
    fun turnOffFavorites() {
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_COMING_UP, context.getString(R.string.channel_coming_up), NotificationManager.IMPORTANCE_NONE)
                .apply { description = context.getString(R.string.channel_coming_up_body) },
        )
    }

    /** The kinds of notifications that are turned on in Android's settings. */
    fun enabledChannels(): List<String> =
        if (!canPost()) emptyList()
        else CHANNELS.filter { manager.getNotificationChannel(it)?.importance != NotificationManager.IMPORTANCE_NONE }

    fun canPost(): Boolean =
        manager.areNotificationsEnabled() && (
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            )

    /**
     * "#57 Hotel California · Eagles at 14:35" with a live countdown, plus Listen live and
     * YouTube Music actions. From its start on it says the song is on air: FavoriteAlarms posts it
     * again then, silently, and it goes away by itself [ON_AIR_SECONDS] later. [youtubeId] is only what's cached: an alarm doesn't wait for the network.
     */
    suspend fun favoriteSoon(alert: AlertRow, youtubeId: String? = null) {
        if (CHANNEL_COMING_UP !in enabledChannels()) return
        val now = clock.now()
        val minutes = ((alert.plannedTime - now + 30) / 60).coerceAtLeast(0)
        // Notification times are real time; the clock may be time-travelling in debug builds.
        val startMillis = (alert.plannedTime - clock.offsetSeconds) * 1000
        val time = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(alert.plannedTime * 1000))
        // No "in N min" here: that text would go stale while the chronometer in the header keeps
        // counting down. A clock time stays true without updating the notification.
        val text = when {
            alert.plannedTime <= now + COUNTDOWN_EARLY_SECONDS -> context.getString(R.string.notify_on_air_body, alert.artist)
            minutes > 0 -> context.getString(R.string.notify_soon_body, alert.artist, time)
            else -> context.getString(R.string.notify_now_body, alert.artist)
        }
        // Only with an exact alarm to stop it at the start: the countdown itself goes on below zero.
        val countDown = minutes > 0 && context.getSystemService(AlarmManager::class.java).mayBeExact()
        val notification = NotificationCompat.Builder(context, CHANNEL_COMING_UP)
            .setSmallIcon(R.drawable.ic_music_note)
            .setContentTitle("#${alert.position} ${alert.title}")
            .setContentText(text)
            .setLargeIcon((alert.coverUrl ?: withTimeoutOrNull(COVER_TIMEOUT_MS) { covers.cover(alert.artist, alert.title) })?.let { cover(it) })
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setWhen(startMillis)
            .setUsesChronometer(countDown)
            .setChronometerCountDown(countDown)
            .setOnlyAlertOnce(true)
            .setShowWhen(true)
            .setTimeoutAfter(startMillis - System.currentTimeMillis() + ON_AIR_SECONDS * 1000)
            .setAutoCancel(true)
            .setGroup(GROUP_COMING_UP)
            .setContentIntent(activityIntent(alert.position, MainActivity.songIntent(context, alert.trackId)))
            .addAction(
                R.drawable.ic_play,
                context.getString(R.string.action_listen_live),
                activityIntent(alert.position + LISTEN_OFFSET, MainActivity.listenIntent(context)),
            )
            .addAction(
                R.drawable.ic_open_in_new,
                context.getString(R.string.listen_ytm),
                activityIntent(alert.position + OPEN_OFFSET, Intent(Intent.ACTION_VIEW, youTubeMusicUri(alert, youtubeId))),
            )
            .build()
        post(TAG_COMING_UP, alert.position, notification)
    }

    /** Whether [alert]'s notification is still there: not swiped away, or never posted. */
    fun isShowing(alert: AlertRow): Boolean =
        manager.activeNotifications.any { it.tag == TAG_COMING_UP && it.id == alert.position }

    fun newList(year: Int, favorites: Int) {
        if (!canPost()) return
        val notification = NotificationCompat.Builder(context, CHANNEL_NEW_LIST)
            .setSmallIcon(R.drawable.ic_list)
            .setContentTitle(context.getString(R.string.notify_new_list_title, year))
            .setContentText(
                if (favorites > 0) context.resources.getQuantityString(R.plurals.notify_new_list_favorites, favorites, favorites)
                else context.getString(R.string.notify_new_list_body),
            )
            .setAutoCancel(true)
            .setContentIntent(activityIntent(NEW_LIST_ID, MainActivity.listIntent(context)))
            .build()
        post(TAG_NEW_LIST, year, notification)
    }

    /** Voting is open, or ends soon; tapping it opens NPO's voting page. False when it can't be shown. */
    fun voting(notice: VotingWindow.Notice, window: VotingWindow): Boolean {
        val open = notice == VotingWindow.Notice.OPEN
        val channel = if (open) CHANNEL_VOTING_OPEN else CHANNEL_VOTING_ENDS
        if (channel !in enabledChannels()) return false
        val closes = Instant.ofEpochSecond(window.closes)
        val until = DateUtils.formatDateTime(
            context, closes.toEpochMilli(),
            DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_NO_YEAR or DateUtils.FORMAT_SHOW_TIME,
        )
        val year = closes.atZone(AMSTERDAM).year
        val notification = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_vote)
            .setContentTitle(context.getString(if (open) R.string.notify_voting_open else R.string.notify_voting_ends, year))
            .setContentText(context.getString(R.string.notify_voting_until, until))
            .setTimeoutAfter(closes.toEpochMilli() - System.currentTimeMillis())
            .setAutoCancel(true)
            .setContentIntent(activityIntent(VOTING_ID, browserIntent(VotingWindow.url(year))))
            .build()
        // The same one for both: that it ends soon replaces that it's open.
        post(TAG_VOTING, year, notification)
        return true
    }

    /**
     * Callers check [canPost] first; the permission can still be revoked in between, and then
     * the notification is dropped.
     */
    private fun post(tag: String, id: Int, notification: Notification) {
        try {
            manager.notify(tag, id, notification)
        } catch (_: SecurityException) {
        }
    }

    private fun youTubeMusicUri(alert: AlertRow, youtubeId: String?): Uri =
        if (youtubeId != null) {
            "https://music.youtube.com/watch?v=$youtubeId".toUri()
        } else {
            "https://music.youtube.com/search?q=${Uri.encode("${alert.artist} ${alert.title}")}".toUri()
        }

    private fun activityIntent(requestCode: Int, intent: Intent): PendingIntent =
        PendingIntent.getActivity(context, requestCode, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private suspend fun cover(url: String): Bitmap? = withTimeoutOrNull(COVER_TIMEOUT_MS) {
        val request = ImageRequest.Builder(context)
            .data(CoverUrls.forSize(url, CoverUrls.SMALL_PX))
            .size(CoverUrls.SMALL_PX)
            .allowHardware(false)
            .build()
        (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap()
    }

    companion object {
        const val CHANNEL_COMING_UP = "coming_up"
        const val CHANNEL_NEW_LIST = "new_list"
        const val CHANNEL_VOTING_OPEN = "voting_open"
        const val CHANNEL_VOTING_ENDS = "voting_ends"
        private val CHANNELS = listOf(CHANNEL_COMING_UP, CHANNEL_NEW_LIST, CHANNEL_VOTING_OPEN, CHANNEL_VOTING_ENDS)
        private const val GROUP_COMING_UP = "coming_up"
        private const val TAG_COMING_UP = "coming_up"
        private const val TAG_NEW_LIST = "new_list"
        private const val TAG_VOTING = "voting"
        private const val NEW_LIST_ID = 1_000_000
        private const val VOTING_ID = 1_000_001
        private const val LISTEN_OFFSET = 10_000
        private const val OPEN_OFFSET = 20_000
        private const val COVER_TIMEOUT_MS = 5_000L
    }
}
