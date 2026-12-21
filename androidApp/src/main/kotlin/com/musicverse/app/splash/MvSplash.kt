package com.musicverse.app.splash

import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.Path
import androidx.compose.foundation.Canvas
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.shared.theme.SplashColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Angka splash = salinan gaya inline `index.html` legacy 0.5.54.7 (+ `SPLASH_MIN_MS` di `main.tsx`).
 *
 * TEMA: warna (latar, batang logo, nama) dikirim [MvSplashGate] lewat `SplashColors` (dihitung `splashColorsFor` dari tema
 * tersimpan, TANPA aksen ikut sampul), bukan dari `MvTheme.colors`; temanya sudah dibaca sinkron dari penyimpanan sebelum
 * komposisi pertama, jadi benar sejak frame pertama (legacy: cache `musicverse:splash:v1` yang dibaca sebelum JS).
 */
internal object SplashSpec {
    /**
     * Gaya splash. [SplashStyle.Combo123] = pembuka logo draw + scale/fade, penutup lingkaran membesar (gaya 3);
     * [SplashStyle.Combo125] = pembuka yang sama, penutup logo terbang ke pojok (gaya 5); [SplashStyle.Legacy] = splash lama.
     */
    val STYLE = SplashStyle.Combo123

    /** Splash tampil minimal ini sejak komposisi pertama; "Kurangi gerakan" cukup 0,5 dtk tanpa gerakan. */
    const val MIN_VISIBLE_MS = 3400L

    /** Gaya kombo: prelude Bloub 2,0 dtk + logo 2,4 dtk (ComboSpec.INTRO_MS) + sedikit tahan. */
    const val MIN_VISIBLE_COMBO_MS = 4600L
    const val MIN_VISIBLE_REDUCED_MS = 500L

    /** `.splash-zoom`: 0,68 -> 1 selama 2800 ms, lalu ditahan. */
    const val ZOOM_MS = 2800f

    /** Keluar: group membesar 1 -> 2,2 selama 680 ms; splash memudar 600 ms setelah jeda 80 ms. */
    const val EXIT_SCALE_MS = 680f
    const val FADE_DELAY_MS = 80f
    const val FADE_MS = 600f

    /** Panjang jam keluar splash. */
    const val REVEAL_MS = 680f

    /** Aplikasi masuk SESUDAH splash hilang: memudar + membesar 0,97 -> 1. */
    const val ENTER_MS = 360

    const val LOGO_MS = 600f
    const val BAR_MS = 760f
    const val BAR_STAGGER_MS = 80f
    const val LETTER_MS = 640f
    const val LETTER_START_MS = 520f
    const val LETTER_STAGGER_MS = 55f

    val Zoom = CubicBezierEasing(0.22f, 0.6f, 0.3f, 1f)
    val ExitScale = CubicBezierEasing(0.55f, 0f, 0.85f, 0.4f)
    val Standard = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)
    val Bar = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
    val Letter = CubicBezierEasing(0.34f, 1.56f, 0.64f, 1f)

    /** Koordinat batang sebagai pecahan dari kotak logo (`.splash-logo i`): kiri, atas, lebar, tinggi. */
    class BarRect(val left: Float, val top: Float, val width: Float, val height: Float)

    /** Tiga batang equalizer di dalam huruf A. */
    val Bars =
        listOf(
            BarRect(0.395f, 0.584f, 0.05f, 0.111f),
            BarRect(0.475f, 0.514f, 0.05f, 0.211f),
            BarRect(0.555f, 0.584f, 0.05f, 0.111f),
        )

    /** Huruf A: garis tebal berujung bulat, semua angka pecahan dari sisi kotak logo. */
    const val A_STROKE = 0.098f

    fun letterA(side: Float): Path =
        Path().apply {
            moveTo(side * 0.239f, side * 0.777f)
            lineTo(side * 0.5f, side * 0.211f)
            lineTo(side * 0.759f, side * 0.777f)
        }

    val AStyle = { side: Float -> Stroke(width = side * A_STROKE, cap = StrokeCap.Round, join = StrokeJoin.Round) }
}

/** Kemajuan 0..1 (sudah di-easing) untuk gerakan yang mulai di [delayMs] dan berlangsung [durMs]; berlaku "both" CSS. */
internal fun splashPhase(
    t: Float,
    delayMs: Float,
    durMs: Float,
    easing: Easing,
): Float = easing.transform(((t - delayMs) / durMs).coerceIn(0f, 1f))

/**
 * Pembungkus aplikasi: splash tampil sendirian sampai benar-benar hilang, BARU [content] disusun lalu memudar masuk.
 * Komposisi pertama aplikasi itu berat (apalagi sesudah pasang/pembaruan); bila berjalan di balik splash, akhir
 * animasinya patah-patah. Dengan urutan ini, sendatannya jatuh di latar polos yang diam sehingga tidak terlihat.
 * Strukturnya tetap (tanpa cabang) agar state navigasi di dalam [content] tidak hilang.
 *
 * [onFinished] dipanggil setelah splash hilang DAN aplikasi selesai masuk: kerjaan berat menunggu titik ini.
 */
@Composable
fun MvSplashGate(
    colors: SplashColors,
    onFinished: () -> Unit = {},
    content: @Composable () -> Unit,
) {
    val reduce = MvTheme.motion.reduce
    // Disimpan: setelah rotasi/pemulihan proses yang sudah melewati splash, tidak diulang.
    var done by rememberSaveable { mutableStateOf(false) }
    var entered by remember { mutableStateOf(done) }
    val clock = remember { Animatable(0f) }
    val reveal = remember { Animatable(0f) }
    val enter = remember { Animatable(if (done) 1f else 0f) }
    val combo = SplashSpec.STYLE != SplashStyle.Legacy
    // Kombo: isi aplikasi disusun DI BALIK splash saat layar diam (logo sudah selesai bergerak), supaya penutup
    // (lingkaran / terbang) bisa memperlihatkannya; sendatan komposisi pertama jatuh di latar polos yang diam.
    var contentUp by remember { mutableStateOf(done) }
    val exitClock = remember { Animatable(0f) }
    val shownAt = remember { SystemClock.uptimeMillis() }

    LaunchedEffect(Unit) {
        if (done) {
            // Rotasi / pemulihan proses yang sudah melewati splash: tetap beri tahu (idempoten di sisi penerima).
            enter.snapTo(1f)
            entered = true
            onFinished()
            return@LaunchedEffect
        }
        if (combo) {
            val introEnd = ComboSpec.INTRO_MS
            launch {
                if (reduce) clock.snapTo(introEnd) else clock.animateTo(introEnd, tween(introEnd.toInt(), easing = LinearEasing))
            }
            val minMsCombo = if (reduce) SplashSpec.MIN_VISIBLE_REDUCED_MS else SplashSpec.MIN_VISIBLE_COMBO_MS
            delay((minMsCombo - (SystemClock.uptimeMillis() - shownAt)).coerceAtLeast(0L))
            // Layar diam: susun isi aplikasi sekarang, beri dua frame, baru mulai penutup.
            enter.snapTo(1f)
            contentUp = true
            androidx.compose.runtime.withFrameNanos { }
            androidx.compose.runtime.withFrameNanos { }
            if (!reduce) {
                val exitMs = ComboSpec.exitMs(SplashSpec.STYLE)
                exitClock.animateTo(exitMs, tween(exitMs.toInt(), easing = LinearEasing))
            }
            done = true
            entered = true
            onFinished()
            return@LaunchedEffect
        }
        launch {
            if (reduce) {
                clock.snapTo(SplashSpec.ZOOM_MS)
            } else {
                clock.animateTo(SplashSpec.ZOOM_MS, tween(SplashSpec.ZOOM_MS.toInt(), easing = LinearEasing))
            }
        }
        val minMs = if (reduce) SplashSpec.MIN_VISIBLE_REDUCED_MS else SplashSpec.MIN_VISIBLE_MS
        delay((minMs - (SystemClock.uptimeMillis() - shownAt)).coerceAtLeast(0L))
        if (reduce) {
            reveal.snapTo(SplashSpec.REVEAL_MS)
        } else {
            reveal.animateTo(SplashSpec.REVEAL_MS, tween(SplashSpec.REVEAL_MS.toInt(), easing = LinearEasing))
        }
        // Splash hilang; isi mulai disusun di frame berikutnya.
        done = true
        // Dua frame: komposisi berat selesai dulu, supaya animasi masuk tidak melompat.
        androidx.compose.runtime.withFrameNanos { }
        androidx.compose.runtime.withFrameNanos { }
        if (reduce) {
            enter.snapTo(1f)
        } else {
            enter.animateTo(1f, tween(SplashSpec.ENTER_MS, easing = SplashSpec.Standard))
        }
        entered = true
        onFinished()
    }

    // Selama splash, Kembali tidak boleh menutup aplikasi / mundur di navigasi yang belum terlihat.
    BackHandler(enabled = !done) {}

    Box(Modifier.fillMaxSize().background(colors.bg.toSplashColor())) {
        Box(
            Modifier
                .fillMaxSize()
                .then(
                    if (entered) {
                        Modifier
                    } else {
                        Modifier.graphicsLayer {
                            val p = enter.value
                            alpha = p
                            val s = lerp(0.97f, 1f, p)
                            scaleX = s
                            scaleY = s
                        }
                    },
                ),
        ) {
            if (done || contentUp) content()
        }
        if (!done) {
            if (combo) {
                MvSplashCombo(clock = { clock.value }, exit = { exitClock.value }, style = SplashSpec.STYLE, colors = colors)
            } else {
                MvSplash(clock = { clock.value }, reveal = { reveal.value }, reduce = reduce, colors = colors)
            }
        }
    }
}

/** Layar splash: logo 4 batang -> nama huruf per huruf -> zoom pelan; [reveal] > 0 = zoom keluar + memudar. */
@Composable
internal fun MvSplash(
    clock: () -> Float,
    reveal: () -> Float,
    reduce: Boolean,
    colors: SplashColors,
) {
    val ink = colors.ink.toSplashColor()
    val nameStyle =
        MvTheme.type.pageTitle.copy(
            fontSize = 45.sp,
            lineHeight = 45.sp,
            letterSpacing = (-0.02).em,
            color = ink,
        )
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = 1f - splashPhase(reveal(), SplashSpec.FADE_DELAY_MS, SplashSpec.FADE_MS, SplashSpec.Standard)
            }
            .background(colors.bg.toSplashColor())
            // Ketukan tidak boleh tembus ke aplikasi di baliknya.
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent().changes.forEach { it.consume() }
                }
            }
            .clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.graphicsLayer {
                val s = if (reduce) 1f else lerp(0.68f, 1f, splashPhase(clock(), 0f, SplashSpec.ZOOM_MS, SplashSpec.Zoom))
                scaleX = s
                scaleY = s
            },
        ) {
            Column(
                Modifier.graphicsLayer {
                    val p = SplashSpec.ExitScale.transform((reveal() / SplashSpec.EXIT_SCALE_MS).coerceIn(0f, 1f))
                    val s = lerp(1f, 2.2f, p)
                    scaleX = s
                    scaleY = s
                },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                SplashLogo(clock, colors.accent.toSplashColor())
                Row {
                    "Aurely".forEachIndexed { i, ch ->
                        BasicText(
                            text = ch.toString(),
                            style = nameStyle,
                            modifier =
                                Modifier.graphicsLayer {
                                    val delay = SplashSpec.LETTER_START_MS + i * SplashSpec.LETTER_STAGGER_MS
                                    val p = splashPhase(clock(), delay, SplashSpec.LETTER_MS, SplashSpec.Letter)
                                    alpha = p.coerceIn(0f, 1f)
                                    translationY = 18.dp.toPx() * (1f - p)
                                    val s = lerp(0.8f, 1f, p)
                                    scaleX = s
                                    scaleY = s
                                },
                        )
                    }
                }
            }
        }
    }
}

private val LOGO_SIZE = 138.dp

@Composable
private fun SplashLogo(
    clock: () -> Float,
    accent: Color,
) {
    Box(
        Modifier
            .size(LOGO_SIZE)
            .graphicsLayer {
                val p = splashPhase(clock(), 0f, SplashSpec.LOGO_MS, SplashSpec.Standard)
                alpha = p
                val s = lerp(0.8f, 1f, p)
                scaleX = s
                scaleY = s
            },
    ) {
        Canvas(Modifier.matchParentSize()) {
            val side = size.minDimension
            drawPath(SplashSpec.letterA(side), accent, style = SplashSpec.AStyle(side))
        }
        SplashSpec.Bars.forEachIndexed { i, bar ->
            Box(
                Modifier
                    .offset(x = LOGO_SIZE * bar.left, y = LOGO_SIZE * bar.top)
                    .size(width = LOGO_SIZE * bar.width, height = LOGO_SIZE * bar.height)
                    .graphicsLayer {
                        transformOrigin = TransformOrigin(0.5f, 1f)
                        val delay = i * SplashSpec.BAR_STAGGER_MS
                        scaleY = lerp(0.35f, 1f, splashPhase(clock(), delay, SplashSpec.BAR_MS, SplashSpec.Bar))
                    }
                    .background(accent, RoundedCornerShape(percent = 50)),
            )
        }
    }
}

/** `#RRGGBB` (sudah dijamin sah oleh `splashColorsFor`) -> [Color] buram. */
private fun String.toSplashColor(): Color = Color(0xFF000000.toInt() or removePrefix("#").toInt(16))
