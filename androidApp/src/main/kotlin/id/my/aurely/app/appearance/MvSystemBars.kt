package id.my.aurely.app.appearance

import android.provider.Settings
import android.view.Window
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/**
 * Layar penuh (29 Nov 2026): bilah NAVIGASI sistem (tombol kembali/beranda/terbaru ATAU garis gestur) disembunyikan,
 * jadi aplikasi memakai seluruh tinggi layar. Sebelumnya, di HP dengan navigasi 3 tombol, bilah itu memakan +-48 dp
 * dan aplikasi (nav bar Aurely + mini player) terdorong naik dan terasa pendek.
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

    private const val GESTURE_MODE = 2

    fun applyAppDefault(window: Window) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        // Navigasi gestur: bilah yang disembunyikan membuat geser pertama hanya memunculkannya (keluar app jadi 2x geser),
        // jadi hanya disembunyikan di layar penuh (video, ambient). Navigasi 3 tombol tetap disembunyikan.
        val gesture = Settings.Secure.getInt(window.context.contentResolver, "navigation_mode", 0) == GESTURE_MODE
        if (gesture && !hideStatusBar) {
            controller.show(WindowInsetsCompat.Type.navigationBars())
        } else {
            controller.hide(WindowInsetsCompat.Type.navigationBars())
        }
        if (hideStatusBar) {
            controller.hide(WindowInsetsCompat.Type.statusBars())
        } else {
            controller.show(WindowInsetsCompat.Type.statusBars())
        }
    }
}
