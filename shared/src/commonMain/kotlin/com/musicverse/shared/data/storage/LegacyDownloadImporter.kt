package com.musicverse.shared.data.storage

import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.result.getOrNull
import com.musicverse.shared.data.dto.parseJsonText
import com.musicverse.shared.data.stored.DOWNLOAD_SETTINGS_KEY
import com.musicverse.shared.data.stored.readDownloadQueue
import com.musicverse.shared.data.stored.readDownloadSettings
import com.musicverse.shared.data.stored.readDownloads
import com.musicverse.shared.domain.download.SavedDownloadQueue
import com.musicverse.shared.domain.download.restoreDownloadQueue
import com.musicverse.shared.domain.repository.DownloadRepository
import kotlinx.serialization.json.JsonElement

/** Penanda bahwa data unduhan legacy sudah dipindah dari teks mentah di `kv` ke tabel (D16-9). */
const val DOWNLOAD_IMPORT_MARKER_KEY = "mv2:downloads-import:v1"

/** Hasil [importLegacyDownloadData]. */
sealed interface LegacyDownloadImport {
    /** Penanda sudah ada: tidak membaca, tidak menulis. */
    data object AlreadyImported : LegacyDownloadImport

    /** Tiga kunci legacy tidak ada di `kv` (pengguna baru, atau impor legacy belum jalan): tanpa penanda. */
    data object NothingToImport : LegacyDownloadImport

    /**
     * Selesai. [downloads] = unduhan yang ditambah ke indeks; [queued]/[failed] = lagu antrean/gagal yang disimpan
     * (0 bila antrean tersimpan sudah ada isinya, jadi data lama tidak menimpa yang lebih baru); [settings] = setelan
     * legacy ditulis.
     */
    data class Imported(
        val downloads: Int,
        val queued: Int,
        val failed: Int,
        val settings: Boolean,
    ) : LegacyDownloadImport
}

private fun parsedOrNull(text: String?): JsonElement? = text?.let { parseJsonText(it).getOrNull() }

/**
 * Memindahkan data unduhan legacy yang dibawa MENTAH oleh impor Fase 10 (`LegacyKeyClass.Derived`/`Setting`:
 * `musicverse:downloads:v1`, `musicverse:download-queue:v1`, `musicverse:download-settings:v1`) ke tabel
 * [DownloadRepository], sekali saja (penanda [DOWNLOAD_IMPORT_MARKER_KEY]).
 *
 * - Indeks: ditambahkan hanya yang belum ada ([DownloadRepository.addMissingDownloads]). Rekonsiliasi dengan isi folder
 *   `files/download/` (berkas hilang/ekstensi berubah) = 16.4, bukan di sini.
 * - Antrean: dipulihkan lewat [restoreDownloadQueue] (lagu yang sudah diunduh/duplikat dibuang) dan hanya ditulis bila
 *   antrean tersimpan masih kosong.
 * - Setelan: ditulis bila kuncinya ada. Teks yang tidak bisa diparse dibaca sebagai kosong (= bawaan, sama dengan
 *   legacy), bukan galat.
 * Kunci mentah TIDAK dihapus. Tulis gagal = `Err` TANPA penanda; ulang aman (indeks idempoten, antrean hanya bila
 * kosong, setelan sama).
 */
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
