package com.musicverse.app.designsystem

import android.content.Context
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints

/** Kualitas blur kaca, sama seperti `BlurQuality` di Mochy: Low = lebih ringan, High = kaca lebih halus. */
enum class MvBlurQuality { Low, High }

/**
 * Pengatur blur, meniru Mochy (`DisableBlurKey` + `BlurQualityKey` + `DefaultBlurQuality`): satu saklar Blur nyala/mati
 * untuk SELURUH aplikasi (kaca navbar + mini player + menu, hero/latar, blur baris lirik) dan kualitas Low/High.
 * Kualitas awal: High hanya di HP kuat (performance class >= 12 atau chip flagship), sisanya Low.
 */
object MvPerf {
    private const val PREFS = "mv_perf"
    private const val KEY_BLUR_ON = "blur_on"
    private const val KEY_QUALITY = "blur_quality"
    private const val KEY_MOVING_COVERS = "moving_covers"
    private const val KEY_HIGH_REFRESH = "high_refresh"

    /** Dibaca di komposisi/gambar, jadi mengubahnya langsung berlaku. */
    var blurOn by mutableStateOf(true)
        private set
    var quality by mutableStateOf(MvBlurQuality.Low)
        private set

    /**
     * Sampul bergerak (klip video/Canvas): memecah video terus-menerus + unduh data, salah satu beban terberat.
     * Awal: hanya di HP kuat. Dibaca di komposisi, jadi mengubahnya langsung berlaku.
     */
    var movingCovers by mutableStateOf(false)
        private set

    /** Minta layar 90/120 Hz. Awal: hanya di HP kuat; selain itu sistem yang memilih (umumnya 60 Hz, separuh kerja GPU). */
    var highRefresh by mutableStateOf(false)
        private set

    /** true bila pengguna belum pernah menyentuh pengaturan blur (dipakai peringatan HP lemah). */
    var untouched: Boolean = true
        private set

    fun init(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        untouched = !prefs.contains(KEY_BLUR_ON) && !prefs.contains(KEY_QUALITY)
        blurOn = prefs.getBoolean(KEY_BLUR_ON, true)
        quality = MvBlurQuality.entries.firstOrNull { it.name == prefs.getString(KEY_QUALITY, null) } ?: defaultQuality
        movingCovers = prefs.getBoolean(KEY_MOVING_COVERS, strongDevice)
        highRefresh = prefs.getBoolean(KEY_HIGH_REFRESH, strongDevice)
    }

    fun setMovingCovers(context: Context, on: Boolean) {
        movingCovers = on
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_MOVING_COVERS, on).apply()
    }

    fun setHighRefresh(context: Context, on: Boolean) {
        highRefresh = on
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_HIGH_REFRESH, on).apply()
    }

    fun setBlurOn(context: Context, on: Boolean) {
        blurOn = on
        untouched = false
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_BLUR_ON, on).apply()
    }

    fun setQuality(context: Context, value: MvBlurQuality) {
        quality = value
        untouched = false
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_QUALITY, value.name).apply()
    }

    // Chip flagship yang tidak selalu mengisi performance class (daftar sama dengan Mochy).
    private val strongChips =
        listOf(
            "sm8350", "sm8450", "sm8475", "sm8550", "sm8635", "sm8650", "sm8750", // Snapdragon 888 sampai 8 Elite
            "mt6983", "mt6985", "mt6989", "mt6991", // Dimensity 9000 sampai 9400
        )

    val strongDevice: Boolean by lazy {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            false
        } else {
            val soc = Build.SOC_MODEL.lowercase(java.util.Locale.ROOT)
            Build.VERSION.MEDIA_PERFORMANCE_CLASS >= Build.VERSION_CODES.S || strongChips.any { soc.startsWith(it) }
        }
    }

    val defaultQuality: MvBlurQuality get() = if (strongDevice) MvBlurQuality.High else MvBlurQuality.Low

    /** Pembagi resolusi blur kaca, seperti `glassDownscale` Mochy pada radius 48: High 2x, Low 4x. */
    val glassDownscale: Float get() = if (quality == MvBlurQuality.High) 2f else 4f
}

/**
 * Blur murah untuk gambar latar besar: isi disusun pada 1/[factor] ukuran lalu direntangkan GPU (bilinear) = kabut halus
 * tanpa RenderEffect. Pengganti `Modifier.blur(36.dp)` yang menghitung ulang Gaussian layar penuh. Pasang sebagai
 * modifier TERAKHIR (paling dalam) dan beri isi batas ukuran tetap (`fillMaxSize` / `matchParentSize`).
 */
fun Modifier.mvSoftBlur(factor: Int = 10): Modifier =
    layout { measurable, constraints ->
        if (!constraints.hasBoundedWidth || !constraints.hasBoundedHeight) {
            val p = measurable.measure(constraints)
            return@layout layout(p.width, p.height) { p.place(0, 0) }
        }
        val w = constraints.maxWidth
        val h = constraints.maxHeight
        val sw = (w / factor).coerceAtLeast(1)
        val sh = (h / factor).coerceAtLeast(1)
        val p = measurable.measure(Constraints.fixed(sw, sh))
        layout(w, h) {
            p.placeWithLayer(0, 0) {
                // Offscreen: gambar dirender dulu sebesar ukuran kecil, baru direntangkan (kalau tidak, bitmap besar
                // yang diambil sampelnya langsung dan hasilnya tetap tajam).
                compositingStrategy = CompositingStrategy.Offscreen
                transformOrigin = TransformOrigin(0f, 0f)
                scaleX = w.toFloat() / sw
                scaleY = h.toFloat() / sh
            }
        }
    }
