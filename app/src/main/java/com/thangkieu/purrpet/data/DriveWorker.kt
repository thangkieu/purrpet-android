package com.thangkieu.purrpet.data

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * Drive while the app is closed, since you look after your pets on the widget: a sync soon after a change, and about
 * every half hour a sync for the other phones' changes and the weekly backup if it's due.
 */
class DriveWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val problem = Backups.sync(applicationContext)
        if (SOON !in tags) Backups.engine(applicationContext).weeklyIfDue()
        return if (problem != null && SOON in tags && runAttemptCount < 4) Result.retry() else Result.success()
    }

    companion object {
        private const val SOON = "drive-soon"
        private const val REGULAR = "drive-regular"
        private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        /** A few seconds after the last tap, so several go up at once. */
        fun soon(context: Context) {
            val work = OneTimeWorkRequestBuilder<DriveWorker>().addTag(SOON).setConstraints(online).setInitialDelay(5, TimeUnit.SECONDS).build()
            WorkManager.getInstance(context).enqueueUniqueWork(SOON, ExistingWorkPolicy.REPLACE, work)
        }

        fun keepGoing(context: Context) {
            val work = PeriodicWorkRequestBuilder<DriveWorker>(30, TimeUnit.MINUTES).setConstraints(online).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(REGULAR, ExistingPeriodicWorkPolicy.KEEP, work)
        }

        fun stop(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(SOON)
            WorkManager.getInstance(context).cancelUniqueWork(REGULAR)
        }
    }
}
