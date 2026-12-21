package com.musicverse.shared.domain.download.index

import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.data.stored.buildDownloadMetaJson
import com.musicverse.shared.data.stored.parseDownloadMeta
import com.musicverse.shared.domain.download.Download
import com.musicverse.shared.domain.repository.DownloadRepository
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** Akses ke folder unduhan untuk rekonsiliasi. Semua jalur relatif ke folder data app; boleh memblokir. */
interface DownloadFilesPort {
    /**
     * Berkas audio di `download/` (nama -> ukuran, null = tak diketahui). `null` = folder tak ada atau tak terbaca
     * (padanan `readdir` yang melempar): pemanggil mempertahankan semua entri.
     */
    suspend fun listAudioFiles(): Map<String, Long?>?

    /** Isi `download/meta/<kunci>.json`, atau null bila tak ada/tak terbaca/kunci tak sah. */
    suspend fun readMeta(key: String): String?

    /** Menulis jurnal (usaha terbaik, atomik). false bila gagal. */
    suspend fun writeMeta(
        key: String,
        json: String,
    ): Boolean
}

/** Ringkasan satu putaran [DownloadIndexSync.reconcile]. */
data class ReconcileReport(
    /** Folder terbaca. false = indeks tak disentuh. */
    val folderRead: Boolean,
    val kept: Int,
    val dropped: Int,
    val recovered: Int,
    /** false bila indeks sudah cocok atau penulisan ke repositori gagal. */
    val written: Boolean,
)

/**
 * `initOffline`: memuat indeks dari repositori, mencocokkannya dengan isi folder ([reconcileDownloadIndex]), menulis
 * hasilnya bila berubah, dan mengisi jurnal metadata yang belum ada ([backfillMeta], terpisah supaya pemanggil bisa
 * menjalankannya di latar belakang seperti legacy).
 */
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

    /**
     * Menulis jurnal untuk unduhan yang belum punya jurnal SAH (`initOffline` bagian akhir; jurnal rusak atau berkunci
     * lain ikut ditulis ulang, seperti `readMeta` legacy). Nilai = jumlah yang ditulis.
     */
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
