package id.my.aurely.app.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import id.my.aurely.app.AurelyApp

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
