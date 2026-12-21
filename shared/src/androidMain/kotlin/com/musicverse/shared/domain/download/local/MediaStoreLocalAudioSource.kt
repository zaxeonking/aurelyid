package com.musicverse.shared.domain.download.local

import android.content.ContentUris
import android.content.Context
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.data.dto.LocalAudioDto
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val COVER_DIR = "localcovers"
private const val COVER_SIZE = 512
private const val COVER_QUALITY = 85
private const val EMBEDDED_COVER_MAX_SIDE = 1024

/**
 * `DATA` ditandai usang sejak Android 10, tetapi satu-satunya cara menyaring berkas app sendiri di Android 9 ke
 * bawah.
 */
@Suppress("DEPRECATION")
private const val DATA_COLUMN = MediaStore.Audio.Media.DATA

/**
 * [LocalAudioSource] di atas MediaStore (`LocalAudioScanner.java`). Hanya MEMBACA. Sampul disimpan di
 * `cacheDir/localcovers/<id>.jpg` (cache aplikasi: boleh dibersihkan sistem, dibuat ulang saat diminta).
 * Kueri: durasi > 0, ukuran > 0, bukan nada dering/notifikasi/alarm. Berkas milik app sendiri disaring
 * ([isOwnMediaFile]).
 */
class MediaStoreLocalAudioSource(
    private val context: Context,
    private val permission: LocalAudioPermission,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : LocalAudioSource {
    override suspend fun scan(): Outcome<List<LocalAudioDto>, LocalScanError> {
        if (!permission.isGranted()) return Outcome.Err(LocalScanError.Permission)
        return withContext(io) {
            try {
                Outcome.Ok(scanBlocking())
            } catch (e: CancellationException) {
                throw e
            } catch (e: SecurityException) {
                Outcome.Err(LocalScanError.Permission) // izin dicabut di tengah jalan
            } catch (e: RuntimeException) {
                Outcome.Err(LocalScanError.Failed)
            }
        }
    }

    override suspend fun cover(id: String): Outcome<String?, LocalScanError> {
        val mediaId = id.toLongOrNull() ?: return Outcome.Err(LocalScanError.Failed)
        if (!permission.isGranted()) return Outcome.Err(LocalScanError.Permission)
        return withContext(io) {
            try {
                Outcome.Ok(coverBlocking(mediaId)?.absolutePath)
            } catch (e: CancellationException) {
                throw e
            } catch (e: SecurityException) {
                Outcome.Err(LocalScanError.Permission)
            }
        }
    }

    // `RELATIVE_PATH`/`OWNER_PACKAGE_NAME` hanya dibaca bila `q` (Android 10+); lint tak melacak variabel lokal.
    @Suppress("NewApi")
    private fun scanBlocking(): List<LocalAudioDto> {
        val q = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        val projection =
            buildList {
                add(MediaStore.Audio.Media._ID)
                add(MediaStore.Audio.Media.TITLE)
                add(MediaStore.Audio.Media.ARTIST)
                add(MediaStore.Audio.Media.ALBUM)
                add(MediaStore.Audio.Media.DURATION)
                add(MediaStore.Audio.Media.SIZE)
                add(MediaStore.Audio.Media.DATE_ADDED)
                add(MediaStore.Audio.Media.DISPLAY_NAME)
                if (q) {
                    add(MediaStore.Audio.Media.RELATIVE_PATH)
                    add(MediaStore.Audio.Media.OWNER_PACKAGE_NAME)
                } else {
                    add(DATA_COLUMN)
                }
            }.toTypedArray()
        val selection =
            "${MediaStore.Audio.Media.DURATION}>0 AND ${MediaStore.Audio.Media.SIZE}>0 AND " +
                "${MediaStore.Audio.Media.IS_RINGTONE}=0 AND ${MediaStore.Audio.Media.IS_NOTIFICATION}=0 AND " +
                "${MediaStore.Audio.Media.IS_ALARM}=0"
        val cursor =
            context.contentResolver
                .query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, projection, selection, null, null)
                ?: return emptyList()
        cursor.use { c ->
            val rows = generateSequence { if (c.moveToNext()) rowOf(c, q) else null }
            return scanMediaStoreRows(rows, context.packageName)
        }
    }

    @Suppress("NewApi") // lihat scanBlocking
    private fun rowOf(
        c: Cursor,
        q: Boolean,
    ): MediaStoreAudioRow {
        fun text(column: String): String {
            val i = c.getColumnIndex(column)
            return if (i < 0 || c.isNull(i)) "" else c.getString(i)
        }

        fun number(column: String): Long {
            val i = c.getColumnIndex(column)
            return if (i < 0 || c.isNull(i)) 0L else c.getLong(i)
        }
        return MediaStoreAudioRow(
            id = number(MediaStore.Audio.Media._ID),
            title = text(MediaStore.Audio.Media.TITLE),
            artist = text(MediaStore.Audio.Media.ARTIST),
            album = text(MediaStore.Audio.Media.ALBUM),
            durationMs = number(MediaStore.Audio.Media.DURATION),
            size = number(MediaStore.Audio.Media.SIZE),
            dateAddedSeconds = number(MediaStore.Audio.Media.DATE_ADDED),
            displayName = text(MediaStore.Audio.Media.DISPLAY_NAME),
            relativePath = if (q) text(MediaStore.Audio.Media.RELATIVE_PATH) else null,
            data = if (q) null else text(DATA_COLUMN),
            owner = if (q) text(MediaStore.Audio.Media.OWNER_PACKAGE_NAME) else null,
        )
    }

    /** Padanan `LocalAudioScanner.cover`; null = tak punya sampul atau berkas tak terbaca. */
    private fun coverBlocking(id: Long): File? {
        val dir = File(context.cacheDir, COVER_DIR)
        val file = File(dir, "$id.jpg")
        if (file.isFile && file.length() > 0) return file
        if (!dir.isDirectory && !dir.mkdirs() && !dir.isDirectory) return null
        val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
        val bitmap = loadCoverBitmap(uri) ?: return null
        val tmp = File(dir, "$id.tmp")
        try {
            val ok = FileOutputStream(tmp).use { bitmap.compress(Bitmap.CompressFormat.JPEG, COVER_QUALITY, it) }
            if (!ok) {
                tmp.delete()
                return null
            }
        } catch (e: IOException) {
            tmp.delete()
            return null
        } finally {
            bitmap.recycle()
        }
        if (!tmp.renameTo(file)) {
            tmp.delete()
            return null
        }
        return file
    }

    /** Android 10+: thumbnail MediaStore (termasuk cover.jpg di folder album); lebih lama: gambar tersemat. */
    private fun loadCoverBitmap(uri: android.net.Uri): Bitmap? =
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                context.contentResolver.loadThumbnail(uri, Size(COVER_SIZE, COVER_SIZE), null)
            } else {
                embeddedPicture(uri)
            }
        } catch (e: IOException) {
            null // tak punya sampul / berkas tak terbaca
        } catch (e: RuntimeException) {
            null
        }

    /** Android 9 ke bawah: gambar yang disematkan di tag, diperkecil bila sisinya >= 1024. */
    private fun embeddedPicture(uri: android.net.Uri): Bitmap? {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(context, uri)
            val art = r.embeddedPicture ?: return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(art, 0, art.size, bounds)
            val opts = BitmapFactory.Options()
            val side = maxOf(bounds.outWidth, bounds.outHeight)
            while (side / (opts.inSampleSize + 1) >= EMBEDDED_COVER_MAX_SIDE) opts.inSampleSize++
            return BitmapFactory.decodeByteArray(art, 0, art.size, opts)
        } finally {
            try {
                r.release()
            } catch (ignored: Exception) {
                // abaikan
            }
        }
    }
}
