package com.musicverse.app.ui.image

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.musicverse.shared.data.storage.KeyValueStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

/** Hasil memilih foto profil kustom. */
sealed interface AvatarImportResult {
    data class Ok(
        val fileUri: String,
        val animated: Boolean,
    ) : AvatarImportResult

    data object TooLarge : AvatarImportResult

    data object Unsupported : AvatarImportResult

    data object Failed : AvatarImportResult
}

/**
 * Foto profil kustom per akun, disimpan di perangkat. GIF dan WebP animasi disalin apa adanya (supaya tetap
 * bergerak, maks. [MAX_ANIMATED_BYTES]); gambar diam dipotong persegi dan diperkecil ke [STATIC_SIDE] px (JPEG).
 * Penunjuk `file://` disimpan di [kv] dengan kunci per userId.
 */
class ProfileAvatarStore(
    private val dir: File,
    private val kv: KeyValueStore,
) {
    private val state = MutableStateFlow<Map<String, String?>>(emptyMap())

    /** Peta userId -> `file://` foto kustom (null = tidak ada). Isi lewat [load]. */
    val avatars: StateFlow<Map<String, String?>> = state

    suspend fun load(userId: String) {
        val uri = kv.get(key(userId))?.takeIf { it.startsWith("file://") && File(it.removePrefix("file://")).exists() }
        state.value = state.value + (userId to uri)
    }

    suspend fun import(
        context: Context,
        uri: Uri,
        userId: String,
    ): AvatarImportResult =
        withContext(Dispatchers.IO) {
            try {
                val mime = context.contentResolver.getType(uri)?.lowercase().orEmpty()
                if (mime !in SUPPORTED) return@withContext AvatarImportResult.Unsupported
                val bytes = readLimited(context, uri) ?: return@withContext AvatarImportResult.TooLarge
                store(bytes, mime, userId, processed = false)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                AvatarImportResult.Failed
            }
        }

    /** Pasang foto hasil potongan editor ([AvatarCropDialog]): JPEG persegi yang sudah jadi, tidak diolah ulang. */
    suspend fun importCropped(
        jpeg: ByteArray,
        userId: String,
    ): AvatarImportResult = importBytes(jpeg, "image/jpeg", userId)

    /** Apakah [uri] gambar diam (bisa dipotong di editor)? GIF/WebP bergerak disalin apa adanya. */
    suspend fun isStaticImage(
        context: Context,
        uri: Uri,
    ): Boolean =
        withContext(Dispatchers.IO) {
            try {
                val mime = context.contentResolver.getType(uri)?.lowercase().orEmpty()
                if (mime != "image/gif" && mime != "image/webp") {
                    mime in SUPPORTED
                } else {
                    val bytes = readLimited(context, uri) ?: return@withContext false
                    !isAnimated(mime, bytes)
                }
            } catch (e: Exception) {
                false
            }
        }

    /**
     * Pasang foto dari byte (mis. hasil unduh cloud). Foto cloud sudah hasil olahan app (JPEG persegi <=512 px atau
     * GIF/WebP bergerak), jadi JPEG tidak diolah ulang supaya kualitas tidak turun tiap sinkron.
     */
    suspend fun importBytes(
        bytes: ByteArray,
        mime: String,
        userId: String,
    ): AvatarImportResult =
        withContext(Dispatchers.IO) {
            try {
                val m = mime.lowercase()
                if (m !in SUPPORTED) AvatarImportResult.Unsupported else store(bytes, m, userId, processed = true)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                AvatarImportResult.Failed
            }
        }

    /** Foto kustom saat ini (byte + jenis) untuk diunggah ke cloud; null bila tidak ada. */
    suspend fun localCopy(userId: String): Pair<ByteArray, String>? =
        withContext(Dispatchers.IO) {
            val uri = kv.get(key(userId))?.takeIf { it.startsWith("file://") } ?: return@withContext null
            val f = File(uri.removePrefix("file://"))
            if (!f.exists()) return@withContext null
            val mime =
                when (f.extension.lowercase()) {
                    "gif" -> "image/gif"
                    "webp" -> "image/webp"
                    else -> "image/jpeg"
                }
            f.readBytes() to mime
        }

    /** Kerjaan cloud yang belum selesai untuk [userId]: [PENDING_PUT] (unggah foto baru), [PENDING_DELETE] (hapus backup), atau null. */
    suspend fun pendingCloud(userId: String): String? = kv.get(pendingKey(userId))?.takeIf { it == PENDING_PUT || it == PENDING_DELETE }

    suspend fun markPendingCloud(
        userId: String,
        op: String,
    ) {
        kv.set(pendingKey(userId), op)
    }

    suspend fun clearPendingCloud(userId: String) {
        kv.remove(pendingKey(userId))
    }

    /** Waktu (ms) foto kustom perangkat ini terakhir DIUBAH pengguna / diterima dari cloud; 0 = belum pernah (foto lama). */
    suspend fun localStamp(userId: String): Long = kv.get(stampKey(userId))?.toLongOrNull() ?: 0L

    suspend fun setLocalStamp(
        userId: String,
        ms: Long,
    ) {
        kv.set(stampKey(userId), ms.toString())
    }

    /** Pengguna mengganti/menghapus foto: catat waktunya supaya rekonsiliasi antar-HP tahu mana yang terbaru. */
    suspend fun markChanged(userId: String) = setLocalStamp(userId, System.currentTimeMillis())

    private suspend fun store(
        bytes: ByteArray,
        mime: String,
        userId: String,
        processed: Boolean,
    ): AvatarImportResult {
        val animated = isAnimated(mime, bytes)
        val safe = userId.replace(Regex("[^A-Za-z0-9_-]"), "_")
        dir.mkdirs()
        // Nama berubah tiap pilih: Coil tidak menyajikan foto lama dari cache.
        val ext = if (animated) (if (mime == "image/gif") "gif" else "webp") else "jpg"
        val dest = File(dir, "$safe-${System.currentTimeMillis()}.$ext")
        val tmp = File(dest.path + ".tmp")
        if (animated) {
            if (bytes.size > MAX_ANIMATED_BYTES) return AvatarImportResult.TooLarge
            if (!decodable(bytes)) return AvatarImportResult.Unsupported
            tmp.writeBytes(bytes)
        } else {
            val jpeg =
                (
                    if (processed && mime == "image/jpeg") {
                        bytes.takeIf { decodable(it) }
                    } else {
                        squareJpeg(bytes)
                    }
                ) ?: return AvatarImportResult.Unsupported
            tmp.writeBytes(jpeg)
        }
        if (!tmp.renameTo(dest)) return AvatarImportResult.Failed
        dir.listFiles { f -> f.name.startsWith("$safe-") && f != dest }?.forEach { it.delete() }
        val fileUri = "file://" + dest.absolutePath
        kv.set(key(userId), fileUri)
        state.value = state.value + (userId to fileUri)
        return AvatarImportResult.Ok(fileUri, animated)
    }

    /** Kembali ke foto akun Google. */
    suspend fun remove(userId: String) {
        withContext(Dispatchers.IO) {
            val safe = userId.replace(Regex("[^A-Za-z0-9_-]"), "_")
            dir.listFiles { f -> f.name.startsWith("$safe-") }?.forEach { it.delete() }
            kv.remove(key(userId))
            kv.remove(pendingKey(userId))
        }
        state.value = state.value + (userId to null)
    }

    private fun key(userId: String) = "profile_avatar:$userId"

    private fun stampKey(userId: String) = "profile_avatar_stamp:$userId"

    private fun pendingKey(userId: String) = "profile_avatar_cloud_pending:$userId"

    /** Baca isi maksimal [MAX_READ_BYTES]; null bila melebihi batas. */
    private fun readLimited(
        context: Context,
        uri: Uri,
    ): ByteArray? {
        context.contentResolver.openInputStream(uri)?.use { input ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                out.write(buf, 0, n)
                if (out.size() > MAX_READ_BYTES) return null
            }
            return out.toByteArray()
        }
        return null
    }

    private fun decodable(bytes: ByteArray): Boolean {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
        return o.outWidth > 0 && o.outHeight > 0
    }

    private fun squareJpeg(bytes: ByteArray): ByteArray? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= STATIC_SIDE) sample *= 2
        val src =
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
                ?: return null
        val side = minOf(src.width, src.height)
        val square = Bitmap.createBitmap(src, (src.width - side) / 2, (src.height - side) / 2, side, side)
        val out = if (side > STATIC_SIDE) Bitmap.createScaledBitmap(square, STATIC_SIDE, STATIC_SIDE, true) else square
        return ByteArrayOutputStream().also { out.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
    }

    companion object {
        private val SUPPORTED = setOf("image/gif", "image/webp", "image/jpeg", "image/png")
        const val STATIC_SIDE = 512
        const val MAX_ANIMATED_BYTES = 6 * 1024 * 1024
        private const val MAX_READ_BYTES = 24 * 1024 * 1024
        const val PENDING_PUT = "put"
        const val PENDING_DELETE = "delete"

        /** GIF dianggap bergerak bila punya >1 frame (cari blok gambar kedua); WebP bila ada chunk `ANIM`. */
        internal fun isAnimated(
            mime: String,
            b: ByteArray,
        ): Boolean =
            when (mime) {
                "image/gif" -> gifFrames(b) > 1
                "image/webp" -> webpHasAnim(b)
                else -> false
            }

        private fun webpHasAnim(b: ByteArray): Boolean {
            if (b.size < 21 || String(b, 0, 4, Charsets.ISO_8859_1) != "RIFF" || String(b, 8, 4, Charsets.ISO_8859_1) != "WEBP") return false
            // Chunk VP8X membawa flag animasi (bit 0x02 pada byte flag).
            return String(b, 12, 4, Charsets.ISO_8859_1) == "VP8X" && (b[20].toInt() and 0x02) != 0
        }

        /** Hitung kasar jumlah frame GIF dengan menelusuri blok; berhenti di 2 karena cukup untuk keputusan. */
        private fun gifFrames(b: ByteArray): Int {
            if (b.size < 13 || String(b, 0, 3, Charsets.ISO_8859_1) != "GIF") return 0
            var i = 13
            val flags = b[10].toInt() and 0xFF
            if (flags and 0x80 != 0) i += 3 * (1 shl ((flags and 0x07) + 1))
            var frames = 0
            while (i < b.size && frames < 2) {
                when (b[i].toInt() and 0xFF) {
                    0x21 -> { // extension: lewati sub-blok
                        i += 2
                        while (i < b.size && b[i].toInt() != 0) i += (b[i].toInt() and 0xFF) + 1
                        i++
                    }
                    0x2C -> { // image descriptor
                        frames++
                        if (i + 10 > b.size) break
                        val lf = b[i + 9].toInt() and 0xFF
                        i += 10
                        if (lf and 0x80 != 0) i += 3 * (1 shl ((lf and 0x07) + 1))
                        i++ // LZW min code size
                        while (i < b.size && b[i].toInt() != 0) i += (b[i].toInt() and 0xFF) + 1
                        i++
                    }
                    0x3B -> break
                    else -> break
                }
            }
            return frames
        }
    }
}
