package id.my.aurely.shared.data.storage

import android.content.Context
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import id.my.aurely.shared.db.AurelyDb
import java.io.File

private const val DB_NAME = "aurely.db"

/** Membuka (atau membuat) basis data aplikasi. Skema dan migrasi = `AurelyDb.Schema` (berkas `.sq`/`.sqm`). */
fun createAurelyDb(context: Context): AurelyDb =
    AurelyDb(AndroidSqliteDriver(AurelyDb.Schema, context.applicationContext, DB_NAME))

/**
 * Berkas cermin aplikasi lama: `<files eksternal>/data/aurely-data.json`. Karena `applicationId` baru sama dengan
 * legacy (`06`), direktori ini milik aplikasi sendiri dan terbaca tanpa izin **[I, Android 11+ belum diuji]**.
 * Null bila tidak ada, atau penyimpanan eksternal tidak tersedia.
 */
fun legacyMirrorFile(context: Context): File? {
    val dir = context.getExternalFilesDir(null) ?: return null
    return File(File(dir, "data"), "aurely-data.json").takeIf { it.isFile }
}

/** Isi berkas sebagai teks UTF-8, atau null bila tidak ada/tidak terbaca. Memblokir: panggil di dispatcher I/O. */
fun readLegacyMirrorText(context: Context): String? =
    try {
        legacyMirrorFile(context)?.readText(Charsets.UTF_8)
    } catch (e: java.io.IOException) {
        null
    }
