package com.musicverse.shared.domain.download.run

import com.musicverse.shared.domain.download.finish.moveReplace
import com.musicverse.shared.domain.download.finish.resolveSafe
import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** [TextFilePort] di atas `java.io`: UTF-8, tulis lewat berkas `.tmp` lalu ganti. */
class AndroidTextFiles(
    private val root: File,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : TextFilePort {
    override suspend fun read(path: String): String? =
        withContext(io) {
            val file = resolveSafe(root, path)?.takeIf { it.isFile } ?: return@withContext null
            try {
                file.readText(Charsets.UTF_8)
            } catch (e: Exception) {
                null
            }
        }

    override suspend fun write(
        path: String,
        text: String,
    ): Boolean =
        withContext(io) {
            val dest = resolveSafe(root, path) ?: return@withContext false
            val tmp = File(dest.path + ".tmp")
            try {
                dest.parentFile?.mkdirs()
                tmp.writeText(text, Charsets.UTF_8)
                moveReplace(tmp, dest)
                true
            } catch (e: Exception) {
                false
            } finally {
                if (tmp.exists() && !tmp.delete()) tmp.deleteOnExit()
            }
        }
}
