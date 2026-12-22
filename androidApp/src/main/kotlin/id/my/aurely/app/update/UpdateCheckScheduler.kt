package id.my.aurely.app.update

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import id.my.aurely.shared.update.UpdateNotifyPolicy
import java.util.concurrent.TimeUnit

class UpdateCheckScheduler(
    context: Context,
) {
    private val app = context.applicationContext
    private val manager = WorkManager.getInstance(app)

    fun apply() {
        val constraints =
            Constraints
                .Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .setRequiresBatteryNotLow(true)
                .build()
        val request =
            PeriodicWorkRequestBuilder<UpdateCheckWorker>(
                UpdateNotifyPolicy.INTERVAL_HOURS,
                TimeUnit.HOURS,
                UpdateNotifyPolicy.FLEX_MINUTES,
                TimeUnit.MINUTES,
            ).setConstraints(constraints)
                .setInitialDelay(UpdateNotifyPolicy.INITIAL_DELAY_MINUTES, TimeUnit.MINUTES)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_MINUTES, TimeUnit.MINUTES)
                .build()
        manager.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
        UpdateNotifier(app).clearIfInstalled(ApkUpdater(app).installedVersion())
    }

    private companion object {
        const val WORK_NAME = "aurely-update-check"
        const val BACKOFF_MINUTES = 10L
    }
}
