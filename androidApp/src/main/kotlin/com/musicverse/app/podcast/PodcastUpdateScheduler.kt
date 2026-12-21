package com.musicverse.app.podcast

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

/**
 * Satu pekerjaan periodik unik: cek episode baru tiap [INTERVAL_HOURS] jam (butuh jaringan apa pun, baterai tidak lemah).
 * [apply] idempoten dan dipanggil tiap aplikasi dimulai, jadi jadwal selamat dari pembaruan aplikasi / pulihkan cadangan.
 * Data kecil (daftar episode), jadi tidak dibatasi Wi-Fi.
 */
class PodcastUpdateScheduler(
    context: Context,
) {
    private val manager = WorkManager.getInstance(context.applicationContext)

    fun apply() {
        val constraints =
            Constraints
                .Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .setRequiresBatteryNotLow(true)
                .build()
        val request =
            PeriodicWorkRequestBuilder<PodcastUpdateWorker>(INTERVAL_HOURS, TimeUnit.HOURS, FLEX_MINUTES, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .setInitialDelay(INITIAL_DELAY_MINUTES, TimeUnit.MINUTES)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_MINUTES, TimeUnit.MINUTES)
                .build()
        manager.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    private companion object {
        const val WORK_NAME = "musicverse-podcast-update"
        const val INTERVAL_HOURS = 6L
        const val FLEX_MINUTES = 60L
        const val INITIAL_DELAY_MINUTES = 10L
        const val BACKOFF_MINUTES = 10L
    }
}
