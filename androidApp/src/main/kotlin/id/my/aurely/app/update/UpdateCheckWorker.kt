package id.my.aurely.app.update

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import id.my.aurely.shared.update.UPDATE_REPO
import id.my.aurely.shared.update.UpdateNotifyPolicy
import id.my.aurely.shared.update.canInstallOver
import id.my.aurely.shared.update.parseLatestRelease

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
