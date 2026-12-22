package id.my.aurely.app.podcast

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import id.my.aurely.app.AurelyApp

class PodcastUpdateWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    private val app get() = applicationContext as AurelyApp

    override suspend fun doWork(): Result {
        val summary = app.podcastAutoUpdater.updateAll()
        return if (summary.failed > 0 && summary.added == 0 && runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.success()
    }

    private companion object {
        const val MAX_ATTEMPTS = 3
    }
}
