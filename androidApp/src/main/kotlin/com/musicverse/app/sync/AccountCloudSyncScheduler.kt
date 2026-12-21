package com.musicverse.app.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

/** Schedules an immediate additive account merge and a low-frequency background refresh. */
class AccountCloudSyncScheduler(context: Context) {
    private val work = WorkManager.getInstance(context.applicationContext)
    private val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    fun start() {
        requestImmediate()
        startPeriodic()
    }

    /** Hanya jadwal berkala (alur login punya sync sendiri dengan progres, jadi tidak perlu sync segera dari worker). */
    fun startPeriodic() {
        val periodic = PeriodicWorkRequestBuilder<AccountCloudSyncWorker>(12, TimeUnit.HOURS)
            .setConstraints(constraints)
            .setInitialDelay(15, TimeUnit.MINUTES)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.MINUTES)
            .build()
        work.enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.UPDATE, periodic)
    }

    fun requestImmediate() {
        val once = OneTimeWorkRequestBuilder<AccountCloudSyncWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.MINUTES)
            .build()
        work.enqueueUniqueWork(ONE_TIME, ExistingWorkPolicy.APPEND_OR_REPLACE, once)
    }

    fun stop() {
        work.cancelUniqueWork(ONE_TIME)
        work.cancelUniqueWork(PERIODIC)
    }

    private companion object { const val ONE_TIME = "mv-account-cloud-sync-now"; const val PERIODIC = "mv-account-cloud-sync-periodic" }
}
