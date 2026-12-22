package id.my.aurely.shared.domain.download.index

import id.my.aurely.shared.domain.download.Download
import id.my.aurely.shared.domain.download.exportDisplayName
import id.my.aurely.shared.domain.download.finish.PublicCopyPort
import id.my.aurely.shared.domain.download.mimeForExtension
import id.my.aurely.shared.domain.download.transfer.DownloadLayout

private val EXTENSION_PATTERN = Regex("\\.([a-z0-9]+)$")

data class PublicCopySummary(
    val copied: Int,
    val failed: Int,
    val interrupted: Boolean,
    val firstError: String?,
)

suspend fun copyDownloadsToPublicFolder(
    items: List<Download>,
    stillEnabled: () -> Boolean,
    copy: PublicCopyPort,
): PublicCopySummary {
    var copied = 0
    var failed = 0
    var firstError: String? = null
    for (item in items) {
        if (!stillEnabled()) return PublicCopySummary(copied, failed, interrupted = true, firstError = firstError)
        val ext = EXTENSION_PATTERN.find(item.fileName)?.groupValues?.get(1) ?: "mp3"
        val path = DownloadLayout.audioPath(item.fileName)
        val error =
            if (path == null) {
                "Invalid file or name"
            } else {
                copy.copy(path, exportDisplayName(item.track, ext), mimeForExtension(ext))
            }
        if (error == null) {
            copied++
        } else {
            failed++
            if (firstError == null) firstError = error
        }
    }
    return PublicCopySummary(copied, failed, interrupted = false, firstError = firstError)
}
