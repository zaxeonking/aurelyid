package id.my.aurely.shared.data.storage

import id.my.aurely.shared.core.result.AppResult
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.core.result.getOrNull
import id.my.aurely.shared.data.dto.parseJsonText
import id.my.aurely.shared.data.stored.DOWNLOAD_SETTINGS_KEY
import id.my.aurely.shared.data.stored.readDownloadQueue
import id.my.aurely.shared.data.stored.readDownloadSettings
import id.my.aurely.shared.data.stored.readDownloads
import id.my.aurely.shared.domain.download.SavedDownloadQueue
import id.my.aurely.shared.domain.download.restoreDownloadQueue
import id.my.aurely.shared.domain.repository.DownloadRepository
import kotlinx.serialization.json.JsonElement

const val DOWNLOAD_IMPORT_MARKER_KEY = "mv2:downloads-import:v1"

sealed interface LegacyDownloadImport {
    data object AlreadyImported : LegacyDownloadImport

    data object NothingToImport : LegacyDownloadImport

    data class Imported(
        val downloads: Int,
        val queued: Int,
        val failed: Int,
        val settings: Boolean,
    ) : LegacyDownloadImport
}

private fun parsedOrNull(text: String?): JsonElement? = text?.let { parseJsonText(it).getOrNull() }

suspend fun importLegacyDownloadData(
    store: KeyValueStore,
    repo: DownloadRepository,
): AppResult<LegacyDownloadImport> {
    if (store.get(DOWNLOAD_IMPORT_MARKER_KEY) != null) return Outcome.Ok(LegacyDownloadImport.AlreadyImported)
    val settingsText = store.get(DOWNLOAD_SETTINGS_KEY)
    val indexText = store.get(LegacyKeys.DOWNLOADS)
    val queueText = store.get(LegacyKeys.DOWNLOAD_QUEUE)
    if (settingsText == null && indexText == null && queueText == null) {
        return Outcome.Ok(LegacyDownloadImport.NothingToImport)
    }

    var settingsWritten = false
    if (settingsText != null) {
        val written = repo.setSettings(readDownloadSettings(parsedOrNull(settingsText)))
        if (written is Outcome.Err) return written
        settingsWritten = true
    }

    var addedDownloads = 0
    if (indexText != null) {
        val items = parsedOrNull(indexText)?.let { readDownloads(it).items }.orEmpty()
        when (val written = repo.addMissingDownloads(items)) {
            is Outcome.Err -> return written
            is Outcome.Ok -> addedDownloads = written.value
        }
    }

    var queued = 0
    var failed = 0
    if (queueText != null && repo.loadQueue().isEmpty()) {
        val saved =
            parsedOrNull(queueText)?.let { readDownloadQueue(it) } ?: SavedDownloadQueue(emptyList(), emptyList())
        val restored = restoreDownloadQueue(saved, repo.downloadedKeys())
        val toSave = SavedDownloadQueue(restored.jobs.map { it.track }, restored.failed)
        val written = repo.saveQueue(toSave)
        if (written is Outcome.Err) return written
        queued = toSave.queue.size
        failed = toSave.failed.size
    }

    val marked = store.set(DOWNLOAD_IMPORT_MARKER_KEY, "1")
    if (marked is Outcome.Err) return marked
    return Outcome.Ok(LegacyDownloadImport.Imported(addedDownloads, queued, failed, settingsWritten))
}

private fun SavedDownloadQueue.isEmpty(): Boolean = queue.isEmpty() && failed.isEmpty()
