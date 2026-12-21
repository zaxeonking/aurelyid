package com.musicverse.shared.domain.download.finish

import com.musicverse.shared.domain.download.DownloadProblem
import com.musicverse.shared.domain.download.checkDownloadedFile
import com.musicverse.shared.domain.download.exportDisplayName
import com.musicverse.shared.domain.download.transfer.DownloadLayout
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.isSafeHttpUrl

/**
 * Masukan tahap akhir satu lagu. [expectedSeconds]/[remoteSeconds] = durasi yang diharapkan dan durasi menurut sumber;
 * [declaredBytes] = ukuran dari server (<= 0 tak diketahui); [free] = pilihan manual (hanya integritas). [coverUrl] =
 * `track.coverUrl` atau sampul dari sumber. [buildMetaJson] membentuk jurnal metadata setelah nama dan ukuran akhir
 * diketahui (null = tanpa jurnal; format tulis `DownloadedTrack` menunggu M2).
 */
class FinishRequest(
    val track: Track,
    val key: String,
    val expectedSeconds: Int?,
    val remoteSeconds: Double?,
    val declaredBytes: Long,
    val free: Boolean = false,
    val coverUrl: String?,
    val exportMusic: Boolean,
    val buildMetaJson: ((fileName: String, coverFileName: String?, bytes: Long) -> String)? = null,
)

sealed interface FinishOutcome {
    data class Done(
        val fileName: String,
        val coverFileName: String?,
        val bytes: Long,
        val container: AudioContainer,
        val tagged: Boolean,
        val exported: Boolean,
        val exportError: String?,
    ) : FinishOutcome

    /** Isi bukan audio; `.part` sudah dibuang. Pemanggil: lewati sumber itu / putaran baru (`NOT_AUDIO`). */
    data object NotAudio : FinishOutcome

    /** Berkas ditolak ([problem]); `.part` sudah dibuang. [DownloadProblem.retrySame] = ulangi sumber yang sama. */
    data class Rejected(
        val problem: DownloadProblem,
    ) : FinishOutcome

    /** Tidak bisa diselesaikan (folder/rename gagal); `.part` DIBIARKAN. */
    data class Failed(
        val message: String,
    ) : FinishOutcome
}

/**
 * Bagian akhir `downloadOne`: periksa isi (wadah) -> verifikasi (`checkDownloadedFile`) -> sampul -> finalisasi.
 * Padanan urutan DownloadQueue.java langkah 2-7 dan `downloadOne` JS. Sumber/unduh/resolve BUKAN tugasnya.
 */
class DownloadFinisher(
    private val files: AudioFilePort,
    private val covers: CoverPort,
    private val finalizer: AudioFinalizerPort,
) {
    suspend fun finish(request: FinishRequest): FinishOutcome {
        val key = request.key
        val part = DownloadLayout.partPath(key) ?: return FinishOutcome.Failed("Invalid download key.")

        // 1. Isi harus audio sungguhan; jenis wadah menentukan ekstensi.
        val container =
            files.sniff(part) ?: run {
                files.deletePartFiles(part)
                return FinishOutcome.NotAudio
            }

        // 2. Verifikasi ukuran/durasi. Berkas yang ditolak dibuang.
        val bytes = files.sizeOf(part)
        val problem =
            checkDownloadedFile(
                bytes = bytes,
                expectedSeconds = request.expectedSeconds,
                actualSeconds = files.probeDurationSeconds(part),
                remoteSeconds = request.remoteSeconds,
                declaredBytes = request.declaredBytes,
                free = request.free,
            )
        if (problem != null) {
            files.deletePartFiles(part)
            return FinishOutcome.Rejected(problem)
        }

        // 3. Sampul: usaha terbaik; gagal = tanpa sampul tersemat.
        val coverFileName = "$key.jpg"
        val coverPath = DownloadLayout.coverPath(coverFileName)
        val coverUrl = request.coverUrl
        val haveCover =
            coverPath != null &&
                !coverUrl.isNullOrEmpty() &&
                isSafeHttpUrl(coverUrl) &&
                covers.save(coverUrl, coverPath)

        // 4. Tag + ganti nama atomik + jurnal + salinan publik.
        val fileName = "$key.${container.ext}"
        val finalPath = DownloadLayout.audioPath(fileName) ?: return FinishOutcome.Failed("Invalid file name.")
        val cover = if (haveCover) coverFileName else null
        val track = request.track
        val outcome =
            finalizer.finalize(
                FinalizeRequest(
                    partPath = part,
                    finalPath = finalPath,
                    container = container,
                    tags = AudioTags(title = track.title, artist = track.artistText, album = track.album),
                    coverPath = if (haveCover) coverPath else null,
                    metaPath = DownloadLayout.metaPath(key),
                    metaJson = request.buildMetaJson?.invoke(fileName, cover, bytes),
                    exportName = if (request.exportMusic) exportDisplayName(track, container.ext) else null,
                ),
            )
        return when (outcome) {
            is FinalizeOutcome.Done ->
                FinishOutcome.Done(
                    fileName = fileName,
                    coverFileName = cover,
                    bytes = if (outcome.bytes > 0L) outcome.bytes else bytes,
                    container = container,
                    tagged = outcome.tagged,
                    exported = outcome.exported,
                    exportError = outcome.exportError,
                )
            FinalizeOutcome.NotAudio -> {
                files.deletePartFiles(part)
                FinishOutcome.NotAudio
            }
            is FinalizeOutcome.Failed -> FinishOutcome.Failed(outcome.message)
        }
    }
}
