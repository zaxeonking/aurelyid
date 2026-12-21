package com.musicverse.app.local

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings

/**
 * Halaman info aplikasi (`openAppSettings` legacy): jalan keluar bila izin audio ditolak permanen (dialog sistem tidak
 * muncul lagi). false bila tak ada yang bisa membukanya. Tombolnya = fase UI.
 */
fun openAppSettings(context: Context): Boolean {
    val intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    return try {
        context.startActivity(intent)
        true
    } catch (e: android.content.ActivityNotFoundException) {
        false
    }
}
