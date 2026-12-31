package nl.agroqirax.top2000.sync

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import nl.agroqirax.top2000.container
import nl.agroqirax.top2000.data.repo.SyncOutcome
import java.util.concurrent.TimeUnit

/** Daily check for a newly published edition (and refreshes of the current one), and for voting. */
class EditionSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = applicationContext.container
        container.awaitReady()
        // Not again when the rest is tried again.
        if (runAttemptCount == 0) container.voting.daily()
        return when (container.editions.sync(force = false)) {
            is SyncOutcome.Failed -> if (runAttemptCount < 3) Result.retry() else Result.failure()
            else -> Result.success()
        }
    }

    companion object {
        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<EditionSyncWorker>(1, TimeUnit.DAYS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork("edition-sync", ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
