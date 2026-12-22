package id.my.aurely.shared.domain.download.index

import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.core.time.Clock
import id.my.aurely.shared.data.stored.buildDownloadMetaJson
import id.my.aurely.shared.data.stored.parseDownloadMeta
import id.my.aurely.shared.domain.download.Download
import id.my.aurely.shared.domain.repository.DownloadRepository
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

interface DownloadFilesPort {
    suspend fun listAudioFiles(): Map<String, Long?>?

    suspend fun readMeta(key: String): String?

    suspend fun writeMeta(
        key: String,
        json: String,
    ): Boolean
}

data class ReconcileReport(
    val folderRead: Boolean,
    val kept: Int,
    val dropped: Int,
    val recovered: Int,
    val written: Boolean,
)

class DownloadIndexSync(
    private val repository: DownloadRepository,
    private val files: DownloadFilesPort,
    private val clock: Clock,
) {
    suspend fun reconcile(): ReconcileReport {
        val loaded = repository.downloads().first()
        val listing = files.listAudioFiles() ?: return ReconcileReport(false, loaded.size, 0, 0, written = false)
        val result = reconcileDownloadIndex(loaded, listing, ::readMetaOf, clock.nowMs())
        val survivors = result.items.size - result.recovered
        val dropped = loaded.size - survivors
        if (!result.changed) return ReconcileReport(true, survivors, dropped, 0, written = false)
        val written = repository.replaceDownloads(result.items) is Outcome.Ok
        return ReconcileReport(true, survivors, dropped, result.recovered, written)
    }

    suspend fun backfillMeta(): Int {
        var written = 0
        for (item in repository.downloads().first()) {
            if (readMetaOf(item.key) != null) continue
            if (files.writeMeta(item.key, buildDownloadMetaJson(item))) written++
        }
        return written
    }

    private suspend fun readMetaOf(key: String): Download? {
        val text = files.readMeta(key) ?: return null
        return try {
            parseDownloadMeta(Json.parseToJsonElement(text), key)
        } catch (e: CancellationException) {
            throw e
        } catch (e: SerializationException) {
            null
        } catch (e: IllegalArgumentException) {
            null
        }
    }
}
