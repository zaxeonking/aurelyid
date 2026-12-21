package com.musicverse.app.designsystem

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.FrameMetrics
import android.view.Window
import android.view.WindowManager
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.musicverse.app.R
import java.util.Locale
import kotlinx.coroutines.delay

/**
 * Peringatan "HP mungkin kurang kuat untuk blur" ala onboarding Mochy (`BlurCapability`): mengukur waktu frame asli sekali
 * saja setelah aplikasi tampil, lalu bila HP terbaca lag menawarkan mematikan blur. Pilihan bisa diubah lagi di
 * Pengaturan > Tema > Gerak.
 */
object MvBlurCheck {
    enum class Verdict { Fine, Laggy }

    data class Probe(val frames: Int, val slowFrames: Int, val averageFrameMs: Float, val refreshHz: Float) {
        val slowRatio: Float get() = if (frames == 0) 0f else slowFrames.toFloat() / frames
    }

    data class Result(val verdict: Verdict, val summary: String)

    // Chip yang terbukti patah-patah di bawah kaca (sama dengan Mochy), dan yang terbukti aman walau ukuran frame mepet.
    private val knownLaggy = listOf("mt6781") // Helio G96
    private val knownFine = listOf("mt6789", "t606", "ums9230", "sc9863")

    private const val PREFS = "mv_perf"
    private const val KEY_SNOOZE = "blur_ask_snooze_until"
    private const val SLOW_RATIO_LIMIT = 0.2f
    private const val AVERAGE_LIMIT = 1.3f
    private const val DAY_MS = 24L * 60 * 60 * 1000

    /** true bila baru saja ditanya: jangan tanya lagi sebelum waktunya habis. */
    fun snoozed(context: Context): Boolean =
        System.currentTimeMillis() < context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(KEY_SNOOZE, 0L)

    fun snooze(context: Context, days: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong(KEY_SNOOZE, System.currentTimeMillis() + days * DAY_MS).apply()
    }

    /** Satu jendela frame dianggap lag: banyak frame terlambat, atau rata-rata frame jauh melewati selang refresh. */
    fun isLaggy(probe: Probe): Boolean =
        probe.frames >= 20 && (probe.slowRatio > SLOW_RATIO_LIMIT || probe.averageFrameMs > (1000f / probe.refreshHz) * AVERAGE_LIMIT)

    private fun socName(): String {
        val parts =
            buildList {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    add(Build.SOC_MANUFACTURER)
                    add(Build.SOC_MODEL)
                }
                add(Build.HARDWARE)
                add(Build.BOARD)
            }
        return parts.filter { it.isNotBlank() && it != Build.UNKNOWN }.joinToString(" ").lowercase(Locale.ROOT)
    }

    private fun socLabel(): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val model = Build.SOC_MODEL.takeIf { it.isNotBlank() && it != Build.UNKNOWN }
            val maker = Build.SOC_MANUFACTURER.takeIf { it.isNotBlank() && it != Build.UNKNOWN }
            if (model != null) return listOfNotNull(maker, model).joinToString(" ")
        }
        return Build.HARDWARE.ifBlank { Build.MODEL }
    }

    fun refreshRate(context: Context): Float {
        val display =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                context.display
            } else {
                @Suppress("DEPRECATION")
                (context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager)?.defaultDisplay
            }
        return display?.refreshRate?.takeIf { it >= 30f } ?: 60f
    }

    fun decide(context: Context, probe: Probe?): Result {
        val soc = socName()
        val label = socLabel()
        val hz = probe?.refreshHz ?: refreshRate(context)
        val timing =
            probe?.let { context.getString(R.string.blur_check_slow_frames, (it.slowRatio * 100).toInt(), hz.toInt()) }
                ?: "${hz.toInt()} Hz"
        val lowRam = (context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.isLowRamDevice == true
        if (lowRam) return Result(Verdict.Laggy, context.getString(R.string.blur_check_low_memory, label))
        if (knownLaggy.any { it in soc }) return Result(Verdict.Laggy, "$label · $timing")
        val probeSaysLaggy =
            probe != null && probe.frames >= 20 &&
                (probe.slowRatio > SLOW_RATIO_LIMIT || probe.averageFrameMs > (1000f / probe.refreshHz) * AVERAGE_LIMIT)
        if (knownFine.any { it in soc }) {
            val terrible = probe != null && probe.slowRatio > 0.5f
            return Result(if (terrible) Verdict.Laggy else Verdict.Fine, "$label · $timing")
        }
        return Result(if (probeSaysLaggy) Verdict.Laggy else Verdict.Fine, "$label · $timing")
    }
}

private tailrec fun Context.findActivity(): Activity? =
    when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }

/**
 * Memantau frame yang BENAR-BENAR digambar aplikasi (FrameMetrics, tidak memaksa frame tambahan, jadi tidak boros baterai).
 * Tiap jendela [WINDOW] frame dinilai; jendela lag menaikkan hitungan, jendela mulus menurunkannya. Setelah [BAD_LIMIT]
 * jendela lag yang tak terputus (patah-patah berkelanjutan, bukan sekali lompat saat membuka halaman berat) baru [onLaggy].
 */
@RequiresApi(Build.VERSION_CODES.N)
internal class FrameWatcher(
    private val refreshHz: Float,
    private val onLaggy: (MvBlurCheck.Probe) -> Unit,
) : Window.OnFrameMetricsAvailableListener {
    private var frames = 0
    private var slow = 0
    private var totalNanos = 0L
    private var bad = 0

    override fun onFrameMetricsAvailable(window: Window?, frameMetrics: FrameMetrics, dropCountSinceLastInvocation: Int) {
        // Frame pertama setelah layar muncul selalu mahal (inflate, shader): tidak mewakili.
        if (frameMetrics.getMetric(FrameMetrics.FIRST_DRAW_FRAME) == 1L) return
        val total = frameMetrics.getMetric(FrameMetrics.TOTAL_DURATION)
        frames++
        totalNanos += total
        if (total > (1_000_000_000f / refreshHz) * 1.5f) slow++
        if (frames < WINDOW) return
        val probe = MvBlurCheck.Probe(frames, slow, totalNanos / frames / 1_000_000f, refreshHz)
        frames = 0
        slow = 0
        totalNanos = 0L
        if (MvBlurCheck.isLaggy(probe)) {
            bad++
            if (bad >= BAD_LIMIT) {
                bad = 0
                onLaggy(probe)
            }
        } else {
            bad = maxOf(0, bad - 1)
        }
    }

    private companion object {
        const val WINDOW = 90 // sekitar 1,5 dtk gerak terus-menerus di 60 Hz
        const val BAD_LIMIT = 3
    }
}

/**
 * Dipasang sekali di akar aplikasi. Selama blur NYALA (Android 12+):
 * 1) HP yang memang lemah (low-RAM / chip yang terbukti lag) -> ditanya sekali di awal pemakaian;
 * 2) HP yang sering patah-patah saat dipakai (jendela frame lag berturut-turut) -> ditanya kapan pun terjadi.
 * Pilihan "Tidak, lanjut" menunda pertanyaan 3 hari. Menjawab "Matikan blur" menunda 1 hari bila blur dinyalakan lagi.
 */
@Composable
fun MvBlurCheckHost() {
    val context = LocalContext.current
    var summary by remember { mutableStateOf<String?>(null) }
    val blurOn = MvPerf.blurOn
    val canWatch = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    LaunchedEffect(blurOn) {
        if (!canWatch || !blurOn || MvBlurCheck.snoozed(context)) return@LaunchedEffect
        // HP lemah dari spesifikasinya (tanpa perlu menunggu patah-patah): tanya setelah splash + beranda selesai tampil.
        delay(2500)
        val result = MvBlurCheck.decide(context, null)
        if (result.verdict == MvBlurCheck.Verdict.Laggy && summary == null && !MvBlurCheck.snoozed(context)) summary = result.summary
    }

    DisposableEffect(blurOn) {
        val window = context.findActivity()?.window
        if (!canWatch || !blurOn || window == null) return@DisposableEffect onDispose {}
        val watcher =
            FrameWatcher(MvBlurCheck.refreshRate(context)) { probe ->
                if (summary == null && !MvBlurCheck.snoozed(context)) summary = MvBlurCheck.decide(context, probe).summary
            }
        window.addOnFrameMetricsAvailableListener(watcher, Handler(Looper.getMainLooper()))
        onDispose { window.removeOnFrameMetricsAvailableListener(watcher) }
    }

    val detected = summary ?: return
    MvConfirmDialog(
        title = stringResource(R.string.blur_check_title),
        message = stringResource(R.string.blur_check_body, detected),
        confirmText = stringResource(R.string.blur_check_disable),
        dismissText = stringResource(R.string.blur_check_keep),
        danger = false,
        onConfirm = {
            MvPerf.setBlurOn(context, false)
            MvBlurCheck.snooze(context, 1)
            summary = null
        },
        onDismiss = {
            MvBlurCheck.snooze(context, 3)
            summary = null
        },
    )
}
