package id.my.aurely.shared.domain.download.finish

import id.my.aurely.shared.domain.download.DownloadProblem
import id.my.aurely.shared.domain.download.checkDownloadedFile
import id.my.aurely.shared.domain.download.exportDisplayName
import id.my.aurely.shared.domain.download.transfer.DownloadLayout
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.domain.track.isSafeHttpUrl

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

    data object NotAudio : FinishOutcome

    data class Rejected(
        val problem: DownloadProblem,
    ) : FinishOutcome

    data class Failed(
        val message: String,
    ) : FinishOutcome
}

class DownloadFinisher(
    private val files: AudioFilePort,
    private val covers: CoverPort,
    private val finalizer: AudioFinalizerPort,
) {
    suspend fun finish(request: FinishRequest): FinishOutcome {
        val key = request.key
        val part = DownloadLayout.partPath(key) ?: return FinishOutcome.Failed("Invalid download key.")

        val container =
            files.sniff(part) ?: run {
                files.deletePartFiles(part)
                return FinishOutcome.NotAudio
            }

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

        val coverFileName = "$key.jpg"
        val coverPath = DownloadLayout.coverPath(coverFileName)
        val coverUrl = request.coverUrl
        val haveCover =
            coverPath != null &&
                !coverUrl.isNullOrEmpty() &&
                isSafeHttpUrl(coverUrl) &&
                covers.save(coverUrl, coverPath)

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
