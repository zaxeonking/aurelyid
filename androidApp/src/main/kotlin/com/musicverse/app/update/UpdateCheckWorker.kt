package com.musicverse.app.update

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.musicverse.shared.update.UPDATE_REPO
import com.musicverse.shared.update.UpdateNotifyPolicy
import com.musicverse.shared.update.canInstallOver
import com.musicverse.shared.update.parseLatestRelease

/**
 * Cek rilis terbaru di GitHub Releases dari latar belakang, lalu kirim notifikasi bila ada versi lebih baru yang belum
 * pernah diberitahukan ([UpdateNotifyPolicy]). Pembungkus tipis; tidak mengunduh atau memasang apa pun.
 * Gagal jaringan = coba lagi (maks. [MAX_ATTEMPTS]), lalu menunggu jadwal berikutnya.
 */
class UpdateCheckWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (UPDATE_REPO.isBlank()) return Result.success()
        val updater = ApkUpdater(applicationContext)
        val installed = updater.installedVersion() ?: return Result.success()
        val notifier = UpdateNotifier(applicationContext)
        notifier.clearIfInstalled(installed)
        val json =
            updater.fetchLatestReleaseJson(UPDATE_REPO)
                ?: return if (runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.success()
        val latest = parseLatestRelease(json, UPDATE_REPO) ?: return Result.success()
        // Setelah rollback, rilis bernama lebih baru bisa berkode lebih rendah: tidak bisa dipasang, jangan diberitahukan.
        if (canInstallOver(updater.installedVersionCode(), latest.version) &&
            UpdateNotifyPolicy.shouldNotify(installed, latest.version, notifier.lastNotified())
        ) {
            notifier.post(installed, latest)
        }
        return Result.success()
    }

    private companion object {
        const val MAX_ATTEMPTS = 3
    }
}
