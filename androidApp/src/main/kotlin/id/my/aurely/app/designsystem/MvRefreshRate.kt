package id.my.aurely.app.designsystem

import android.app.Activity
import android.os.Build
import android.view.Display

object MvRefreshRate {
    fun request(activity: Activity) {
        runCatching {
            val window = activity.window
            val lp = window.attributes
            val powerSave = (activity.getSystemService(android.content.Context.POWER_SERVICE) as? android.os.PowerManager)?.isPowerSaveMode == true
            if (!MvPerf.highRefresh || powerSave) {
                if (lp.preferredDisplayModeId != 0 || lp.preferredRefreshRate != 0f) {
                    lp.preferredDisplayModeId = 0
                    lp.preferredRefreshRate = 0f
                    window.attributes = lp
                }
                return
            }
            val display = displayOf(activity) ?: return
            val current = display.mode
            val best =
                display.supportedModes
                    .filter { it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight }
                    .maxByOrNull { it.refreshRate }
                    ?: return
            if (lp.preferredDisplayModeId != best.modeId || lp.preferredRefreshRate != best.refreshRate) {
                lp.preferredDisplayModeId = best.modeId
                lp.preferredRefreshRate = best.refreshRate
                window.attributes = lp
            }
            if (Build.VERSION.SDK_INT >= 35) window.setFrameRateBoostOnTouchEnabled(true)
        }
    }

    @Suppress("DEPRECATION")
    private fun displayOf(activity: Activity): Display? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) activity.display else activity.windowManager.defaultDisplay
}
