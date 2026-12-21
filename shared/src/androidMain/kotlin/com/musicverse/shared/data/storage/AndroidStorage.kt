package com.musicverse.shared.data.storage

import android.content.Context
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import com.musicverse.shared.db.MusicVerseDb
import java.io.File

private const val DB_NAME = "musicverse.db"

/** Membuka (atau membuat) basis data aplikasi. Skema dan migrasi = `MusicVerseDb.Schema` (berkas `.sq`/`.sqm`). */
fun createMusicVerseDb(context: Context): MusicVerseDb =
    MusicVerseDb(AndroidSqliteDriver(MusicVerseDb.Schema, context.applicationContext, DB_NAME))

/**
 * Berkas cermin aplikasi lama: `<files eksternal>/data/musicverse-data.json`. Karena `applicationId` baru sama dengan
 * legacy (`06`), direktori ini milik aplikasi sendiri dan terbaca tanpa izin **[I, Android 11+ belum diuji]**.
 * Null bila tidak ada, atau penyimpanan eksternal tidak tersedia.
 */
fun legacyMirrorFile(context: Context): File? {
    val dir = context.getExternalFilesDir(null) ?: return null
    return File(File(dir, "data"), "musicverse-data.json").takeIf { it.isFile }
}

/** Isi berkas sebagai teks UTF-8, atau null bila tidak ada/tidak terbaca. Memblokir: panggil di dispatcher I/O. */
fun readLegacyMirrorText(context: Context): String? =
    try {
        legacyMirrorFile(context)?.readText(Charsets.UTF_8)
    } catch (e: java.io.IOException) {
        null
    }
