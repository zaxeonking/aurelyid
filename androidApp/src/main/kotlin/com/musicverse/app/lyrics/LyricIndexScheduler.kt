package com.musicverse.app.lyrics

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

/**
 * Memasang SATU pekerjaan periodik unik untuk [LyricIndexWorker]. [apply] idempoten dan dipanggil tiap aplikasi
 * dimulai (memperbaiki jadwal yang hilang setelah pembaruan). Syarat: HP mengisi daya, baterai tidak lemah, ada jaringan.
 */
class LyricIndexScheduler(
    context: Context,
) {
    private val manager = WorkManager.getInstance(context.applicationContext)

    fun apply() {
        val constraints =
            Constraints
                .Builder()
                .setRequiresCharging(true)
                .setRequiresBatteryNotLow(true)
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
        val request =
            PeriodicWorkRequestBuilder<LyricIndexWorker>(INTERVAL_HOURS, TimeUnit.HOURS, FLEX_MINUTES, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .setInitialDelay(INITIAL_DELAY_MINUTES, TimeUnit.MINUTES)
                .build()
        manager.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    private companion object {
        const val WORK_NAME = "musicverse-lyric-index"
        const val INTERVAL_HOURS = 6L
        const val FLEX_MINUTES = 90L
        const val INITIAL_DELAY_MINUTES = 20L
    }
}
