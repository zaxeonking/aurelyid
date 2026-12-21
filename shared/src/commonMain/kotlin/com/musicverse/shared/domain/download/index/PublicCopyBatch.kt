package com.musicverse.shared.domain.download.index

import com.musicverse.shared.domain.download.Download
import com.musicverse.shared.domain.download.exportDisplayName
import com.musicverse.shared.domain.download.finish.PublicCopyPort
import com.musicverse.shared.domain.download.mimeForExtension
import com.musicverse.shared.domain.download.transfer.DownloadLayout

private val EXTENSION_PATTERN = Regex("\\.([a-z0-9]+)$")

/**
 * Ringkasan [copyDownloadsToPublicFolder]: berapa yang tersalin (atau sudah ada), gagal, dan apakah berhenti di
 * tengah.
 */
data class PublicCopySummary(
    val copied: Int,
    val failed: Int,
    val interrupted: Boolean,
    val firstError: String?,
)

/**
 * Padanan `setExportMusicEnabled(true)`: menyalin unduhan yang SUDAH ada ke `Music/MusicVerse` satu per satu; yang
 * sudah
 * pernah disalin dilewati oleh [copy] (`null` = berhasil termasuk "sudah ada"). Berhenti segera bila [stillEnabled]
 * menjadi false (saklar dimatikan di tengah jalan). Kegagalan satu lagu tidak menghentikan yang lain (legacy
 * mengabaikannya); pesan pertama disimpan untuk log. Ekstensi dari nama berkas, bawaan `mp3`.
 */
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
