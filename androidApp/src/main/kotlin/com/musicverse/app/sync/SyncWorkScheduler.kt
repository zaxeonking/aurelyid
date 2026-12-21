package com.musicverse.app.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.musicverse.shared.sync.SyncPrefs
import java.util.concurrent.TimeUnit

/**
 * Memasang / mencabut SATU pekerjaan periodik unik. [apply] idempoten: dipanggil saat pengaturan berubah DAN setiap
 * aplikasi dimulai (memperbaiki jadwal yang hilang, mis. setelah pembaruan aplikasi atau pulihkan cadangan).
 *
 * Syarat: jaringan nirmeter (Wi-Fi) bila [SyncPrefs.wifiOnly], kalau tidak jaringan apa pun; baterai tidak lemah.
 * `UPDATE` mengganti jeda/syarat tanpa membatalkan putaran yang sedang berjalan.
 */
class SyncWorkScheduler(
    context: Context,
) {
    private val manager = WorkManager.getInstance(context.applicationContext)

    fun apply(prefs: SyncPrefs) {
        if (!prefs.periodic) {
            manager.cancelUniqueWork(WORK_NAME)
            return
        }
        val constraints =
            Constraints
                .Builder()
                .setRequiredNetworkType(if (prefs.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
                .setRequiresBatteryNotLow(true)
                .build()
        val request =
            PeriodicWorkRequestBuilder<SyncWorker>(
                prefs.intervalHours.toLong(),
                TimeUnit.HOURS,
                FLEX_MINUTES,
                TimeUnit.MINUTES,
            ).setConstraints(constraints)
                .setInitialDelay(INITIAL_DELAY_MINUTES, TimeUnit.MINUTES)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_MINUTES, TimeUnit.MINUTES)
                .build()
        manager.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    private companion object {
        const val WORK_NAME = "musicverse-account-sync"
        const val FLEX_MINUTES = 30L
        const val INITIAL_DELAY_MINUTES = 15L
        const val BACKOFF_MINUTES = 10L
    }
}
