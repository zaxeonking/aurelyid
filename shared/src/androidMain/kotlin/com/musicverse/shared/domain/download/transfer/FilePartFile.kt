package com.musicverse.shared.domain.download.transfer

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * [PartFile] di atas `java.io.File`. [dest] = berkas `.part`; catatan ukuran total di `<dest>.meta` (angka teks UTF-8),
 * seperti `NativeDownloader` **[K]**. Folder induk dibuat bila belum ada.
 */
class FilePartFile(
    private val dest: File,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : PartFile {
    private val meta = File(dest.path + ".meta")

    override suspend fun length(): Long = withContext(io) { if (dest.exists()) dest.length() else 0L }

    override suspend fun truncate(): Long =
        withContext(io) {
            ensureParent()
            try {
                FileOutputStream(dest, false).close()
            } catch (e: IOException) {
                throw PartFileException("The temporary file cannot be written.", e)
            }
            0L
        }

    override suspend fun openAppend(): PartSink =
        withContext(io) {
            ensureParent()
            try {
                OutputSink(FileOutputStream(dest, true), io)
            } catch (e: IOException) {
                throw PartFileException("The temporary file cannot be opened.", e)
            }
        }

    override suspend fun readTotal(): Long =
        withContext(io) {
            try {
                if (!meta.exists()) -1L else meta.readText(Charsets.UTF_8).trim().toLong()
            } catch (e: IOException) {
                -1L
            } catch (e: NumberFormatException) {
                -1L
            }
        }

    override suspend fun writeTotal(total: Long) {
        withContext(io) {
            try {
                meta.writeText(total.toString(), Charsets.UTF_8)
            } catch (ignored: IOException) {
                // Tanpa catatan, sisa .part tidak disambung lain kali (aman: mulai dari awal).
            }
        }
    }

    override suspend fun clearTotal() {
        withContext(io) {
            try {
                if (meta.exists() && !meta.delete()) meta.deleteOnExit()
            } catch (ignored: SecurityException) {
                // abaikan
            }
        }
    }

    private fun ensureParent() {
        val parent = dest.parentFile ?: return
        if (!parent.exists() && !parent.mkdirs() && !parent.exists()) {
            throw PartFileException("The download folder cannot be created.")
        }
    }

    private class OutputSink(
        private val out: FileOutputStream,
        private val io: CoroutineDispatcher,
    ) : PartSink {
        override suspend fun write(
            buffer: ByteArray,
            count: Int,
        ) {
            withContext(io) {
                try {
                    out.write(buffer, 0, count)
                } catch (e: IOException) {
                    throw PartFileException("The temporary file cannot be written.", e)
                }
            }
        }

        override suspend fun close() {
            // Dipanggil dari blok finally, termasuk saat dibatalkan: tetap harus menutup berkas.
            withContext(io + NonCancellable) {
                try {
                    out.close()
                } catch (ignored: IOException) {
                    // sudah tertutup
                }
            }
        }
    }
}
