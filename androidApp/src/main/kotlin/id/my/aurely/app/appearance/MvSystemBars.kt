package id.my.aurely.app.appearance

import android.provider.Settings
import android.view.Window
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

object MvSystemBars {
    @Volatile
    var hideStatusBar: Boolean = false

    private const val GESTURE_MODE = 2

    fun applyAppDefault(window: Window) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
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
