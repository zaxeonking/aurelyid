package com.musicverse.app.update

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.musicverse.shared.update.UpdateNotifyPolicy
import java.util.concurrent.TimeUnit

/**
 * Satu pekerjaan periodik unik untuk cek pembaruan di latar belakang. [apply] idempoten dan dipanggil tiap aplikasi
 * dimulai (pola sama dengan `PodcastUpdateScheduler`), jadi jadwal selamat dari pembaruan aplikasi / pulihkan cadangan.
 */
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
        // Notifikasi lama yang sudah terpasang versinya dibersihkan sekarang (tanpa menunggu jadwal berikutnya).
        UpdateNotifier(app).clearIfInstalled(ApkUpdater(app).installedVersion())
    }

    private companion object {
        const val WORK_NAME = "musicverse-update-check"
        const val BACKOFF_MINUTES = 10L
    }
}
