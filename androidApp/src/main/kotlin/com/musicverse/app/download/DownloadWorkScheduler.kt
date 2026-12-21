package com.musicverse.app.download

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import com.musicverse.shared.domain.download.run.DownloadQueueController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Menjaga SATU Worker unik hidup selama antrean aktif. Mendaftar ulang saat antrean aktif dan Worker lama sudah
 * selesai (menutup celah: antrean aktif lagi tepat ketika Worker sedang berakhir). Expedited supaya boleh menjadi
 * foreground dari latar belakang (Android 12+); kuota habis = berjalan biasa.
 */
class DownloadWorkScheduler(
    context: Context,
    private val controller: DownloadQueueController,
    private val scope: CoroutineScope,
) {
    private val manager = WorkManager.getInstance(context.applicationContext)

    fun start() {
        scope.launch {
            combine(
                controller.activity,
                manager.getWorkInfosForUniqueWorkFlow(WORK_NAME),
            ) { active, infos -> active && infos.all { it.state.isFinished } }
                .collect { needed -> if (needed) enqueue() }
        }
    }

    private fun enqueue() {
        val request =
            OneTimeWorkRequestBuilder<DownloadWorker>()
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .build()
        manager.enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.KEEP, request)
    }

    private companion object {
        const val WORK_NAME = "musicverse-downloads"
    }
}
