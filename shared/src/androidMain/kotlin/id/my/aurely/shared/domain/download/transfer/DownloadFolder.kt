package id.my.aurely.shared.domain.download.transfer

import java.io.File

class DownloadFolder(
    private val root: File,
) {
    fun partFile(key: String): FilePartFile? = DownloadLayout.partPath(key)?.let { FilePartFile(File(root, it)) }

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
