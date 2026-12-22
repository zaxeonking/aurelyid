package id.my.aurely.app.download

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import id.my.aurely.app.AurelyApp
import id.my.aurely.shared.domain.download.run.isActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

class DownloadWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    private val app get() = applicationContext as AurelyApp

    override suspend fun getForegroundInfo(): ForegroundInfo = app.downloadNotifier.foregroundInfo()

    @Suppress("SwallowedException", "TooGenericExceptionCaught")
    override suspend fun doWork(): Result {
        try {
            setForeground(getForegroundInfo())
        } catch (e: IllegalStateException) {
        } catch (e: SecurityException) {
        }
        val controller = app.downloadController
        controller.start()
        while (true) {
            controller.activity.first { !it }
            delay(TAIL_MS)
            if (!controller.state.value.isActive) return Result.success()
        }
    }

    private companion object {
        const val TAIL_MS = 500L
    }
}
