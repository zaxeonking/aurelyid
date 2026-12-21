package com.musicverse.shared.domain.download.run

import com.musicverse.shared.domain.download.index.DownloadIndexSync
import com.musicverse.shared.domain.download.index.ReconcileReport
import kotlin.coroutines.cancellation.CancellationException

/** Ringkasan [DownloadLaunch.run]: langkah yang gagal tercatat, yang lain tetap jalan. */
data class DownloadLaunchReport(
    val legacyImportOk: Boolean,
    val downloadImportOk: Boolean,
    /** null = rekonsiliasi gagal/dilewati. */
    val reconcile: ReconcileReport?,
    val controllerStarted: Boolean,
)

/**
 * Urutan peluncuran unduhan (D16-13): impor data legacy -> impor unduhan legacy -> [DownloadIndexSync.reconcile] ->
 * [DownloadQueueController.start]. Urutannya penting: antrean dipulihkan memakai kunci unduhan selesai, jadi indeks
 * harus sudah benar (impor + cocok dengan isi folder) sebelum pemulihan. Satu langkah gagal TIDAK menghentikan yang
 * lain (impor ulang aman, rekonsiliasi bisa diulang): pengguna tetap mendapat antrean dan unduhan yang ada.
 * [DownloadIndexSync.backfillMeta] sengaja TERPISAH ([backfillInBackground]): legacy menjalankannya di latar belakang
 * dan tidak ada yang menunggunya.
 */
class DownloadLaunch(
    private val legacyImport: suspend () -> Boolean,
    private val downloadImport: suspend () -> Boolean,
    private val sync: DownloadIndexSync,
    private val controller: DownloadQueueController,
) {
    suspend fun run(): DownloadLaunchReport {
        val legacyOk = attempt { legacyImport() } == true
        val downloadsOk = attempt { downloadImport() } == true
        val report = attempt { sync.reconcile() }
        val started = attempt { controller.start().let { true } } == true
        return DownloadLaunchReport(legacyOk, downloadsOk, report, started)
    }

    /** Mengisi jurnal metadata yang belum ada; jumlah yang ditulis, 0 bila gagal. */
    suspend fun backfillInBackground(): Int = attempt { sync.backfillMeta() } ?: 0

    private suspend fun <T> attempt(block: suspend () -> T): T? =
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
}
