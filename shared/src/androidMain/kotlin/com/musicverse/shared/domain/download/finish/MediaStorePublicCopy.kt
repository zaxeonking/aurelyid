package com.musicverse.shared.domain.download.finish

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Subfolder di bawah `Music/` (`MediaExporter.SUBDIR`); dijaga sama dengan `MEDIA_EXPORT_DIR` di pemindai Lokal. */
private const val EXPORT_SUBDIR = "MusicVerse"
private const val COPY_BUFFER_BYTES = 64 * 1024

/**
 * [PublicCopyPort] Android: salin berkas unduhan ke `Music/MusicVerse/` lewat MediaStore supaya muncul di pemutar
 * musik dan pengelola berkas lain (`MediaExporter.java`). Berkas utama tetap di folder app. Android 10+ saja: versi
 * lama butuh izin tulis, jadi dilewati dengan pesan. Tidak butuh izin runtime (berkas milik app sendiri).
 *
 * `null` = berhasil ATAU sudah ada (nama + folder sama; tidak dibuat salinan "(1)"). Baris `IS_PENDING` dibuang bila
 * penyalinan gagal atau dibatalkan, jadi tak ada berkas setengah jadi yang terlihat.
 */
class MediaStorePublicCopy(
    private val context: Context,
    private val root: File,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : PublicCopyPort {
    override suspend fun copy(
        path: String,
        displayName: String,
        mime: String,
    ): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return "Requires Android 10 or newer"
        val file = resolveSafe(root, path)?.takeIf { it.isFile }
        if (file == null || displayName.isEmpty()) return "Invalid file or name"
        return withContext(io) {
            try {
                copyBlocking(file, displayName, mime)
            } catch (e: CancellationException) {
                throw e
            } catch (e: RuntimeException) {
                e.message ?: e.javaClass.simpleName
            }
        }
    }

    @android.annotation.TargetApi(Build.VERSION_CODES.Q) // hanya dipanggil sesudah pemeriksaan versi di `copy`
    private suspend fun copyBlocking(
        file: File,
        displayName: String,
        mime: String,
    ): String? {
        val resolver = context.contentResolver
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val relativePath = "${Environment.DIRECTORY_MUSIC}/$EXPORT_SUBDIR/"

        resolver
            .query(
                collection,
                arrayOf(MediaStore.MediaColumns._ID),
                "${MediaStore.MediaColumns.DISPLAY_NAME}=? AND ${MediaStore.MediaColumns.RELATIVE_PATH}=?",
                arrayOf(displayName, relativePath),
                null,
            )?.use { if (it.moveToFirst()) return null }

        val values =
            ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        val uri: Uri = resolver.insert(collection, values) ?: return "MediaStore rejected the file"
        try {
            FileInputStream(file).use { input ->
                val output = resolver.openOutputStream(uri) ?: throw IOException("cannot write to MediaStore")
                output.use { pump(input, it) }
            }
        } catch (e: CancellationException) {
            resolver.delete(uri, null, null)
            throw e
        } catch (e: IOException) {
            resolver.delete(uri, null, null)
            return e.message ?: "copy failed"
        }
        resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        return null
    }

    /**
     * Salin per 64 KB; tiap putaran memeriksa pembatalan supaya berkas besar tidak menahan coroutine yang
     * dibatalkan.
     */
    private suspend fun pump(
        input: InputStream,
        output: OutputStream,
    ) {
        val buffer = ByteArray(COPY_BUFFER_BYTES)
        while (true) {
            currentCoroutineContext().ensureActive()
            val n = input.read(buffer)
            if (n <= 0) break
            output.write(buffer, 0, n)
        }
    }
}
