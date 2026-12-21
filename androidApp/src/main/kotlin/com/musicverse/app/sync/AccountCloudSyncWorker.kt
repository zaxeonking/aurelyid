package com.musicverse.app.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.musicverse.app.MusicVerseApp
import com.musicverse.shared.core.result.Outcome

class AccountCloudSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    private val app get() = applicationContext as MusicVerseApp

    override suspend fun doWork(): Result {
        if (!app.isFirebaseSignedIn()) {
            app.accountCloudSyncScheduler.stop()
            return Result.success()
        }
        return when (val r = app.accountCloudSync.syncOnce()) {
            is Outcome.Ok -> Result.success()
            is Outcome.Err -> {
                // Dulu galat dibuang tanpa jejak, jadi sync yang macet tidak pernah ketahuan sebabnya.
                app.logger.warn("Account sync attempt failed")
                if (runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.failure()
            }
        }
    }

    private companion object { const val MAX_ATTEMPTS = 3 }
}
