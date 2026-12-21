package com.musicverse.shared.domain.download.transfer

import java.io.File

/**
 * Folder unduhan di penyimpanan app ([root] = `getExternalFilesDir(null)`, sama dengan `Directory.External` legacy
 * **[K]**). Hanya jalur dari [DownloadLayout] yang dipakai, jadi kunci/nama tak sah tidak pernah menjadi jalur berkas.
 */
class DownloadFolder(
    private val root: File,
) {
    /** Berkas sementara satu lagu, atau null bila [key] tak sah. */
    fun partFile(key: String): FilePartFile? = DownloadLayout.partPath(key)?.let { FilePartFile(File(root, it)) }

    /** Buang `.part` dan `.part.mp3.meta` (padanan `safeDeletePart`). Mengembalikan true bila tak ada yang tersisa. */
    fun deletePart(key: String): Boolean {
        val path = DownloadLayout.partPath(key) ?: return false
        val part = File(root, path)
        val meta = File(root, "$path.meta")
        var ok = true
        for (file in listOf(part, meta)) {
            if (file.exists() && !file.delete()) ok = false
        }
        return ok
    }
}
