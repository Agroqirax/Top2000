package nl.agroqirax.top2000.notify

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import nl.agroqirax.top2000.container
import nl.agroqirax.top2000.core.npo.AMSTERDAM
import nl.agroqirax.top2000.core.npo.VotingWindow
import nl.agroqirax.top2000.data.AppClock
import nl.agroqirax.top2000.data.net.NpoClient
import nl.agroqirax.top2000.data.prefs.SettingsRepository
import java.time.Instant
import java.util.concurrent.TimeUnit

/**
 * Tells when voting for the Top 2000 opens, and when it ends soon.
 *
 * NPO's voting page says when, once it's there. It's only asked for around the end of November
 * ([VotingWindow.mayBeAnnounced]), once a day, until it has this year's times: from then on this
 * goes by those. On real time: in time travel there's nothing to vote for.
 */
class VotingReminders(
    private val context: Context,
    private val npo: NpoClient,
    private val settings: SettingsRepository,
    private val clock: AppClock,
    private val notifications: Notifications,
) {
    private val mutex = Mutex()

    /** Once a day: looks for the voting times if they may be out, and tells what there is to tell. */
    suspend fun daily() {
        val date = Instant.ofEpochSecond(clock.realNow()).atZone(AMSTERDAM).toLocalDate()
        val known = settings.votingWindow()?.let { Instant.ofEpochSecond(it.closes).atZone(AMSTERDAM).year == date.year } == true
        if (!known && VotingWindow.mayBeAnnounced(date)) {
            try {
                VotingWindow.parse(npo.get(VotingWindow.url(date.year)), date.year)?.let { settings.setVotingWindow(it) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Not there yet (a 404), or offline: again tomorrow.
                Log.i(TAG, "No voting times yet: ${e.message}")
            }
        }
        remind()
    }

    /** Tells what there is to tell now, once, and plans the next time. */
    suspend fun remind(): Unit = mutex.withLock {
        val window = settings.votingWindow() ?: return
        val now = clock.realNow()
        val notice = window.noticeAt(now)
        // The window in it: next year's are new ones.
        val key = "${window.closes} $notice"
        if (notice != null && settings.votingNotified() != key && notifications.voting(notice, window)) {
            settings.setVotingNotified(key)
        }
        val next = window.nextAfter(now) ?: return
        // Named after the time: planned once, however often this runs.
        val request = OneTimeWorkRequestBuilder<VotingReminderWorker>().setInitialDelay(next - now, TimeUnit.SECONDS).build()
        WorkManager.getInstance(context).enqueueUniqueWork("voting-$next", ExistingWorkPolicy.KEEP, request)
    }

    private companion object {
        const val TAG = "VotingReminders"
    }
}

class VotingReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        applicationContext.container.voting.remind()
        return Result.success()
    }
}
