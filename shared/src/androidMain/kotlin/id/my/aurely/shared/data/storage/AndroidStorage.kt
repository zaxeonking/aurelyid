package id.my.aurely.shared.data.storage

import android.content.Context
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import id.my.aurely.shared.db.AurelyDb
import java.io.File

private const val DB_NAME = "aurely.db"

fun createAurelyDb(context: Context): AurelyDb =
    AurelyDb(AndroidSqliteDriver(AurelyDb.Schema, context.applicationContext, DB_NAME))

fun legacyMirrorFile(context: Context): File? {
    val dir = context.getExternalFilesDir(null) ?: return null
    return File(File(dir, "data"), "aurely-data.json").takeIf { it.isFile }
}

fun readLegacyMirrorText(context: Context): String? =
    try {
        legacyMirrorFile(context)?.readText(Charsets.UTF_8)
    } catch (e: java.io.IOException) {
        null
    }
