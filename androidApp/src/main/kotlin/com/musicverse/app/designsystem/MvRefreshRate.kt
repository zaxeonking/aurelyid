package com.musicverse.app.designsystem

import android.app.Activity
import android.os.Build
import android.view.Display

/**
 * Minta layar berjalan di refresh rate tertinggi (120 Hz bila panel mendukung) selama Activity tampil.
 *
 * Compose sendiri sudah mengikuti laju layar (semua `tween`/`spring`/`withFrameNanos` ditarik dari Choreographer),
 * tetapi Android memilih laju layar lewat heuristik ("smooth display" adaptif) dan sering menahan aplikasi di
 * 60/90 Hz. Tanpa permintaan eksplisit ini animasi tetap terlihat 60 fps walau kodenya sudah bebas-frame.
 *
 * - Hanya memilih mode dengan resolusi fisik SAMA dengan mode aktif, jadi tidak ada kedipan ganti resolusi.
 * - `preferredDisplayModeId` = preferensi, bukan paksaan: sistem tetap boleh menurunkan laju (hemat baterai,
 *   mode hemat daya, atau panel LTPO yang menurunkan sendiri saat layar diam). Perangkat 60 Hz tidak terpengaruh.
 * - API 35+: dorong laju naik saat disentuh supaya gulir/geser langsung 120 Hz.
 */
object MvRefreshRate {
    fun request(activity: Activity) {
        runCatching {
            val window = activity.window
            val lp = window.attributes
            val powerSave = (activity.getSystemService(android.content.Context.POWER_SERVICE) as? android.os.PowerManager)?.isPowerSaveMode == true
            if (!MvPerf.highRefresh || powerSave) {
                // Lepas permintaan lama: biarkan sistem memilih laju (adaptif), bukan dipaksa 120 Hz terus.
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
