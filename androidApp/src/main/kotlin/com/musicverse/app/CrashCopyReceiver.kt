package com.musicverse.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Tombol "Salin error" di notifikasi crash. Proses sudah mati saat tombol diketuk, jadi cukup menghidupkannya kembali:
 * [MusicVerseApp.onCreate] menyalin laporan terakhir ke papan klip dan menghapus notifikasinya.
 */
class CrashCopyReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        // Tidak ada kerja di sini; `Application.onCreate` sudah jalan sebelum receiver dipanggil.
    }
}
