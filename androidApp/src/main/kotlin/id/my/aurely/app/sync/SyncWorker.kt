package id.my.aurely.app.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import id.my.aurely.app.AurelyApp

/**
 * Sinkron playlist periodik ke akun Spotify / YouTube Music. Hanya pembungkus tipis: seluruh keputusan ada di
 * [id.my.aurely.shared.sync.SyncCoordinator] (bisa diuji tanpa Android).
 *
 * - Pengaturan dibaca ulang di sini; bila pengguna sudah mematikannya, Worker selesai tanpa menyentuh jaringan
 *   (antisipasi Worker yang sudah antre saat pengaturan diubah).
 * - Hanya gangguan jaringan sementara yang diulang ([Result.retry], dengan backoff dari penjadwal, maksimal
 *   [MAX_ATTEMPTS] kali per putaran). Sesi ditolak TIDAK diulang: percuma sampai pengguna masuk lagi; ditandai di
 *   [id.my.aurely.shared.sync.SyncStatusStore] supaya layar menampilkan "Masuk lagi".
 * - Tidak foreground/notifikasi: kerjanya pendek dan hanya jaringan.
 */
class SyncWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    private val app get() = applicationContext as AurelyApp

    override suspend fun doWork(): Result {
        if (!app.syncPrefsStore.read().periodic) return Result.success()
        val summary = app.syncCoordinator.syncAll()
        app.syncStatusStore.record(summary)
        return if (summary.shouldRetry && runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.success()
    }

    private companion object {
        const val MAX_ATTEMPTS = 3
    }
}
