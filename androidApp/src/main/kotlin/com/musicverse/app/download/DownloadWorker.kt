package com.musicverse.app.download

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.musicverse.app.MusicVerseApp
import com.musicverse.shared.domain.download.run.isActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/**
 * Penjaga proses unduhan (D16-1 a): foreground tipe `dataSync` + wake lock WorkManager selama antrean punya kerja.
 * Kerja unduhan sendiri dijalankan [com.musicverse.shared.domain.download.run.DownloadQueueController] di proses
 * aplikasi; Worker hanya hidup selama antrean aktif (berjalan atau menunggu syarat) dan selesai saat habis/dijeda.
 * Syarat Wi-Fi/cas TIDAK dipasang sebagai `Constraints` (D16-14): mesin yang memutuskan agar "unduh sekarang" dan
 * "selesaikan lagu berjalan" tetap sama dengan legacy.
 */
class DownloadWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    private val app get() = applicationContext as MusicVerseApp

    override suspend fun getForegroundInfo(): ForegroundInfo = app.downloadNotifier.foregroundInfo()

    @Suppress("SwallowedException", "TooGenericExceptionCaught")
    override suspend fun doWork(): Result {
        try {
            setForeground(getForegroundInfo())
        } catch (e: IllegalStateException) {
            // Android 12+ menolak foreground dari latar belakang: lanjut tanpa perlindungan (hanya wake lock Worker).
        } catch (e: SecurityException) {
            // Izin foreground dataSync tak diberikan: sama.
        }
        val controller = app.downloadController
        controller.start()
        while (true) {
            controller.activity.first { !it }
            // Ekor pendek: antrean sering berhenti sesaat di antara dua lagu/aksi.
            delay(TAIL_MS)
            if (!controller.state.value.isActive) return Result.success()
        }
    }

    private companion object {
        const val TAIL_MS = 500L
    }
}
