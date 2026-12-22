package id.my.aurely.shared.domain.download.run

import id.my.aurely.shared.domain.download.index.DownloadIndexSync
import id.my.aurely.shared.domain.download.index.ReconcileReport
import kotlin.coroutines.cancellation.CancellationException

data class DownloadLaunchReport(
    val legacyImportOk: Boolean,
    val downloadImportOk: Boolean,
    val reconcile: ReconcileReport?,
    val controllerStarted: Boolean,
)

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
