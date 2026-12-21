package com.musicverse.app.ui

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import java.io.File

/** Nama folder di Galeri (Pictures/Aurely) tempat gambar yang dibagikan ikut disimpan. */
private const val GALLERY_DIR = "Aurely"

/**
 * Salin gambar PNG yang baru dibuat untuk dibagikan ([source], berkas cache) ke Galeri perangkat, supaya tiap bagikan
 * (kartu lagu, rekap) otomatis tersimpan juga. Mengembalikan true bila tersimpan. TIDAK pernah melempar galat: gagal
 * menyimpan tidak boleh menggagalkan bagikan.
 *
 * Android 10+ lewat MediaStore (tanpa izin). Android 6-9 menulis langsung ke Pictures/Aurely dan hanya bila izin
 * penyimpanan sudah diberikan (tidak meminta izin sendiri); bila belum, dilewati diam-diam.
 */
fun saveImageToGallery(
    context: Context,
    source: File,
    displayName: String,
): Boolean =
    runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values =
                ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/$GALLERY_DIR")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return@runCatching false
            try {
                resolver.openOutputStream(uri)?.use { out -> source.inputStream().use { it.copyTo(out) } } ?: error("no stream")
                resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
                true
            } catch (e: Exception) {
                resolver.delete(uri, null, null) // buang entri setengah jadi
                false
            }
        } else {
            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
            if (!granted) return@runCatching false
            @Suppress("DEPRECATION")
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), GALLERY_DIR).apply { mkdirs() }
            val target = File(dir, displayName)
            source.copyTo(target, overwrite = true)
            MediaScannerConnection.scanFile(context, arrayOf(target.absolutePath), arrayOf("image/png"), null)
            true
        }
    }.getOrDefault(false)

/**
 * Simpan [bitmap] (mis. poster yang sudah tampil di layar) ke Galeri sebagai PNG. Berkas sementara di cache dibuang setelahnya.
 * Sama seperti [saveImageToGallery]: tidak melempar galat; Android 6-9 butuh izin penyimpanan yang sudah diberikan.
 * Jalankan di luar thread utama (kompresi PNG + tulis berkas).
 */
fun saveBitmapToGallery(
    context: Context,
    bitmap: android.graphics.Bitmap,
    displayName: String,
): Boolean =
    runCatching {
        val dir = File(context.cacheDir, "gallery").apply { mkdirs() }
        val tmp = File(dir, displayName)
        try {
            tmp.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            saveImageToGallery(context, tmp, displayName)
        } finally {
            tmp.delete()
        }
    }.getOrDefault(false)
