package com.musicverse.shared.domain.download.index

import com.musicverse.shared.domain.download.AUDIO_FILE_EXTENSIONS
import com.musicverse.shared.domain.download.Download
import com.musicverse.shared.domain.download.MIN_VALID_DOWNLOAD_BYTES
import com.musicverse.shared.domain.download.audioFileBaseName
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId

/** Judul sementara untuk berkas yang ada di folder tetapi tak ada di indeks dan tak punya salinan metadata. */
const val RECOVERED_DOWNLOAD_TITLE: String = "Downloaded song"

/** Hasil [reconcileDownloadIndex]: indeks baru, jumlah berkas yang dipulihkan, dan apakah perlu ditulis. */
data class ReconcileResult(
    val items: List<Download>,
    val recovered: Int,
    val changed: Boolean,
)

/**
 * Padanan `initOffline` (`native/offline.ts`): mencocokkan indeks [loaded] dengan isi folder unduhan. [files] = nama
 * berkas -> ukuran (null = ukuran tak diketahui); `null` seluruhnya = folder tak terbaca, semua entri dipertahankan
 * (unduhan tidak boleh hilang karena gangguan sesaat).
 *
 * Aturan (dari legacy):
 * - Entri dibuang hanya bila berkasnya memang tidak ada (nama sama, atau nama lain dengan kunci yang sama dan
 *   ekstensi dikenali; urutan [AUDIO_FILE_EXTENSIONS], yang pertama menang) atau ukurannya di bawah
 *   [MIN_VALID_DOWNLOAD_BYTES]. Ukuran dan nama yang ditemukan menggantikan yang tersimpan. Kunci entri yang dibuang
 *   tetap dianggap "dikenal" (tidak dipulihkan lagi dalam putaran yang sama).
 * - Berkas audio yang tidak ada di indeks dan >= [MIN_VALID_DOWNLOAD_BYTES] dipulihkan dari salinan metadata
 *   ([readMeta]); tanpa metadata, dimunculkan sebagai [RECOVERED_DOWNLOAD_TITLE] agar tetap bisa diputar dan
 *   dihapus. Dipulihkan ditambah di BELAKANG entri yang masih hidup.
 *
 * Beda disengaja (D16-11, menunggu pemilik): (1) berkas dengan kunci sama (mis. `K.mp3` dan `K.m4a`) hanya dipulihkan
 * SATU kali, yang namanya paling awal menurut urutan abjad (legacy: dua entri berkunci ganda, urutan = urutan
 * folder yang tak terjamin); (2) `fileName` hasil pemulihan dari metadata = nama berkas yang benar-benar ditemukan
 * (legacy memakai nama di metadata, yang bisa menunjuk ekstensi lain dan baru dibetulkan pada peluncuran berikutnya);
 * (3) [ReconcileResult.changed] memakai kesamaan nilai (legacy menulis ulang tiap kali ukuran diketahui).
 */
suspend fun reconcileDownloadIndex(
    loaded: List<Download>,
    files: Map<String, Long?>?,
    readMeta: suspend (key: String) -> Download?,
    nowMs: Long,
): ReconcileResult {
    if (files == null) return ReconcileResult(loaded, 0, false)

    val known = HashSet<String>()
    val alive = ArrayList<Download>(loaded.size)
    for (item in loaded) {
        known.add(item.key)
        var fileName = item.fileName
        if (!files.containsKey(fileName)) {
            fileName =
                AUDIO_FILE_EXTENSIONS.map { "${item.key}.$it" }.firstOrNull { files.containsKey(it) }
                    ?: continue
        }
        val size = files[fileName]
        if (size != null && size < MIN_VALID_DOWNLOAD_BYTES) continue
        val sameFile = size == null && fileName == item.fileName
        alive.add(if (sameFile) item else item.copy(fileName = fileName, bytes = size ?: item.bytes))
    }

    var recovered = 0
    for (name in files.keys.sorted()) {
        val key = audioFileBaseName(name) ?: continue
        if (key in known) continue
        val size = files[name]
        if (size != null && size < MIN_VALID_DOWNLOAD_BYTES) continue
        known.add(key)
        val meta = readMeta(key)
        alive.add(
            if (meta != null) {
                meta.copy(fileName = name, bytes = size ?: meta.bytes)
            } else {
                val spotifyId = if (key.startsWith("sp-")) key.substring(3) else ""
                val spotifyUrl = if (spotifyId.isNotEmpty()) "https://open.spotify.com/track/$spotifyId" else null
                Download(
                    key = key,
                    track =
                        Track(
                            id = TrackId(key),
                            title = RECOVERED_DOWNLOAD_TITLE,
                            artistText = "",
                            album = "",
                            durationSeconds = null,
                            coverUrl = null,
                            externalUrl = spotifyUrl,
                            isrc = null,
                        ),
                    fileName = name,
                    coverFileName = null,
                    bytes = size ?: 0L,
                    savedAt = nowMs,
                    tagged = false,
                )
            },
        )
        recovered++
    }
    return ReconcileResult(alive, recovered, changed = recovered > 0 || alive != loaded)
}
