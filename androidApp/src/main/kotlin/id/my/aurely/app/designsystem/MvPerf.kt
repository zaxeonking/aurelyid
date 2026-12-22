package id.my.aurely.app.designsystem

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

enum class MvBlurQuality { Low, High }

object MvPerf {
    private const val PREFS = "mv_perf"
    private const val KEY_BLUR_ON = "blur_on"
    private const val KEY_QUALITY = "blur_quality"
    private const val KEY_MOVING_COVERS = "moving_covers"
    private const val KEY_HIGH_REFRESH = "high_refresh"

    var blurOn by mutableStateOf(true)
        private set
    var quality by mutableStateOf(MvBlurQuality.Low)
        private set

    var movingCovers by mutableStateOf(false)
        private set

    var highRefresh by mutableStateOf(false)
        private set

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

    private val strongChips =
        listOf(
            "sm8350", "sm8450", "sm8475", "sm8550", "sm8635", "sm8650", "sm8750",
            "mt6983", "mt6985", "mt6989", "mt6991",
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

    val glassDownscale: Float get() = if (quality == MvBlurQuality.High) 2f else 4f
}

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
                compositingStrategy = CompositingStrategy.Offscreen
                transformOrigin = TransformOrigin(0f, 0f)
                scaleX = w.toFloat() / sw
                scaleY = h.toFloat() / sh
            }
        }
    }
