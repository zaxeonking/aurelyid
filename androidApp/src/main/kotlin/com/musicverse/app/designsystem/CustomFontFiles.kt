package com.musicverse.app.designsystem

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import com.musicverse.shared.designsystem.CUSTOM_FONT_MAX_BYTES
import com.musicverse.shared.designsystem.CustomFontFiles
import com.musicverse.shared.designsystem.FontWriteResult
import com.musicverse.shared.designsystem.isSafeCustomFontFileName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream

/** Lokasi salinan font kustom. Terpisah dari cache font unduhan (`fonts/v<N>`) supaya pembersihan satu tidak menyentuh yang lain. */
internal fun customFontDir(context: Context): File = File(context.applicationContext.filesDir, "fonts/custom")

/**
 * Salinan font kustom di penyimpanan privat aplikasi. Tulis = berkas sementara -> diperiksa bisa dimuat mesin teks ->
 * ganti nama, jadi berkas setengah jadi atau yang ditolak mesin tidak pernah dipakai.
 */
internal class DirCustomFontFiles(private val dir: File) : CustomFontFiles {
    override suspend fun write(
        name: String,
        bytes: ByteArray,
    ): FontWriteResult =
        withContext(Dispatchers.IO) {
            if (!isSafeCustomFontFileName(name)) return@withContext FontWriteResult.Failed
            val temp = File(dir, "$name.part")
            try {
                dir.mkdirs()
                temp.writeBytes(bytes)
                if (!canLoad(temp)) {
                    temp.delete()
                    return@withContext FontWriteResult.Unloadable
                }
                if (temp.renameTo(File(dir, name))) {
                    FontWriteResult.Ok
                } else {
                    temp.delete()
                    FontWriteResult.Failed
                }
            } catch (e: IOException) {
                temp.delete()
                FontWriteResult.Failed
            } catch (e: SecurityException) {
                temp.delete()
                FontWriteResult.Failed
            }
        }

    override suspend fun delete(name: String) {
        if (!isSafeCustomFontFileName(name)) return
        withContext(Dispatchers.IO) { File(dir, name).delete() }
    }

    override suspend fun deleteAllExcept(keep: String?) {
        withContext(Dispatchers.IO) {
            dir.listFiles()?.forEach { if (it.name != keep) it.delete() }
        }
    }

    /**
     * `Typeface.Builder(File).build()` mengembalikan null bila berkas tidak bisa dimuat dan tak ada cadangan diset
     * **[I]** (dari dokumentasi API 26; belum dicoba pada perangkat). Di bawah API 26 pemeriksaan dilewati, jadi
     * hanya pemeriksaan tajuk SFNT di shared yang berlaku.
     */
    private fun canLoad(file: File): Boolean =
        if (Build.VERSION.SDK_INT >= 26) {
            runCatching { Typeface.Builder(file).build() != null }.getOrDefault(false)
        } else {
            true
        }
}

/** Isi berkas pilihan pengguna. [bytes] paling banyak [CUSTOM_FONT_MAX_BYTES] + 1 (lebih satu = berkas terlalu besar). */
internal class FontPick(val bytes: ByteArray, val displayName: String?)

/** Membaca `Uri` dari pemilih berkas (SAF). Blokir: panggil dari `Dispatchers.IO`. */
internal class UriFontReader(context: Context) {
    private val resolver = context.applicationContext.contentResolver

    /** null = tidak terbaca (izin dicabut, penyedia berkas gagal, aliran kosong). */
    fun read(uri: Uri): FontPick? =
        try {
            val bytes = resolver.openInputStream(uri)?.use { readCapped(it, CUSTOM_FONT_MAX_BYTES + 1) }
            if (bytes == null || bytes.isEmpty()) null else FontPick(bytes, displayName(uri))
        } catch (e: IOException) {
            null
        } catch (e: SecurityException) {
            null
        } catch (e: IllegalArgumentException) {
            null
        }

    private fun displayName(uri: Uri): String? =
        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()

    private fun readCapped(
        input: InputStream,
        max: Int,
    ): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(64 * 1024)
        while (out.size() < max) {
            val n = input.read(buf, 0, minOf(buf.size, max - out.size()))
            if (n < 0) break
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }
}
