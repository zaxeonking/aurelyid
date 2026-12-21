package com.musicverse.app.appearance

import android.view.Window
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/**
 * Layar penuh (29 Nov 2026): bilah NAVIGASI sistem (tombol kembali/beranda/terbaru ATAU garis gestur) disembunyikan,
 * jadi aplikasi memakai seluruh tinggi layar. Sebelumnya, di HP dengan navigasi 3 tombol, bilah itu memakan +-48 dp
 * dan aplikasi (nav bar MusicVerse + mini player) terdorong naik dan terasa pendek.
 *
 * - Geser dari tepi bawah = bilah muncul sementara (transparan, di atas aplikasi) lalu hilang sendiri; tata letak
 *   tidak ikut melompat.
 * - Bilah status (jam, baterai) tetap tampil.
 * - Dipasang ulang tiap jendela kembali fokus (sesudah dialog, keyboard, izin, kembali dari aplikasi lain).
 */
object MvSystemBars {
    /** true selama mode ambient: bilah status ikut disembunyikan (lihat `AmbientMode.kt`). */
    @Volatile
    var hideStatusBar: Boolean = false

    fun applyAppDefault(window: Window) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.navigationBars())
        if (hideStatusBar) {
            controller.hide(WindowInsetsCompat.Type.statusBars())
        } else {
            controller.show(WindowInsetsCompat.Type.statusBars())
        }
    }
}
