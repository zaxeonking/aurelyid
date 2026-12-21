package com.musicverse.app.designsystem

import androidx.compose.runtime.withFrameNanos

/**
 * Menunggu isi overlay yang baru dibuka selesai disusun, diukur, dan digambar sekali, SEBELUM animasi masuknya mulai.
 * Tanpa ini, frame pertama yang berat (apalagi saat pertama kali dipakai) terhitung sebagai waktu animasi sehingga
 * geraknya melompat. Biayanya sekitar dua frame.
 */
suspend fun awaitFirstDraw() {
    withFrameNanos { }
    withFrameNanos { }
}
