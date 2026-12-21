package com.musicverse.app.ui.image

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Sampul kustom pilihan pengguna (padanan "ganti sampul playlist" Auralys). Gambar dipotong persegi di tengah,
 * diperkecil ke [MAX_SIDE] px, disimpan sebagai JPEG di [dir]. Hasilnya alamat `file://` yang sudah dikenali
 * `CoverImage(..., allowLocal = true)`; simpan alamat itu ke kolom `cover_url` playlist.
 */
class CustomCoverStore(
    private val dir: File,
) {
    /** Salin [uri] jadi sampul untuk [key] (mis. id playlist). Mengembalikan `file://...` atau null bila gagal. */
    suspend fun import(
        context: Context,
        uri: Uri,
        key: String,
    ): String? =
        withContext(Dispatchers.IO) {
            try {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null
                var sample = 1
                while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
                val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                val src =
                    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
                        ?: return@withContext null
                val side = minOf(src.width, src.height)
                val square = Bitmap.createBitmap(src, (src.width - side) / 2, (src.height - side) / 2, side, side)
                val out = if (side > MAX_SIDE) Bitmap.createScaledBitmap(square, MAX_SIDE, MAX_SIDE, true) else square
                dir.mkdirs()
                val safe = key.replace(Regex("[^A-Za-z0-9_-]"), "_")
                // Nama berubah tiap pilih supaya Coil tidak menyajikan gambar lama dari cache memori.
                val dest = File(dir, "$safe-${System.currentTimeMillis()}.jpg")
                val tmp = File(dest.path + ".tmp")
                tmp.outputStream().use { out.compress(Bitmap.CompressFormat.JPEG, 90, it) }
                if (!tmp.renameTo(dest)) return@withContext null
                dir.listFiles { f -> f.name.startsWith("$safe-") && f != dest }?.forEach { it.delete() }
                "file://" + dest.absolutePath
            } catch (e: Exception) {
                null
            }
        }

    /** Hapus sampul kustom [key] (mis. saat playlist dihapus atau pengguna memilih "kembalikan sampul"). */
    fun remove(key: String) {
        val safe = key.replace(Regex("[^A-Za-z0-9_-]"), "_")
        dir.listFiles { f -> f.name.startsWith("$safe-") }?.forEach { it.delete() }
    }

    private companion object {
        const val MAX_SIDE = 1024
    }
}

/**
 * Pemilih gambar bawaan sistem (tanpa izin). Panggil fungsi yang dikembalikan untuk membuka pemilih; [onPicked]
 * menerima `file://...` sampul baru. Contoh: `val pick = rememberCoverPicker(app.customCoverStore, id) { saveCover(id, it) }`.
 */
@Composable
fun rememberCoverPicker(
    store: CustomCoverStore,
    key: String,
    onPicked: (String) -> Unit,
): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val callback by rememberUpdatedState(onPicked)
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) scope.launch { store.import(context, uri, key)?.let { callback(it) } }
        }
    return { launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
}
