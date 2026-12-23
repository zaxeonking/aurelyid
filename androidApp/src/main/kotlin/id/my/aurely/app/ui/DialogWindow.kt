package id.my.aurely.app.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Color
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat

private tailrec fun Context.findActivity(): Activity? =
    when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }

/**
 * Jendela Dialog satu layar penuh dengan bar sistem tembus pandang. Tanpa ini Dialog menggambar
 * latar status bar sendiri (hitam) yang tidak ikut bergeser, lalu memudar sesudah halaman ditutup.
 */
@Suppress("DEPRECATION")
internal fun View.edgeToEdgeDialog() {
    val window = (parent as? DialogWindowProvider)?.window ?: return
    window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    WindowCompat.setDecorFitsSystemWindows(window, false)
    window.setDimAmount(0f)
    window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN)
    window.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS or WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION)
    window.statusBarColor = Color.TRANSPARENT
    window.navigationBarColor = Color.TRANSPARENT
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        window.isStatusBarContrastEnforced = false
        window.isNavigationBarContrastEnforced = false
    }
    val attrs = window.attributes
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        attrs.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) attrs.fitInsetsTypes = 0
    window.attributes = attrs

    // Warna ikon status bar disamakan dengan jendela utama (tema terang/gelap).
    val main = context.findActivity()?.window ?: return
    val from = WindowCompat.getInsetsController(main, main.decorView)
    val to = WindowCompat.getInsetsController(window, window.decorView)
    to.isAppearanceLightStatusBars = from.isAppearanceLightStatusBars
    to.isAppearanceLightNavigationBars = from.isAppearanceLightNavigationBars
}
