package com.musicverse.app.designsystem

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Suasana maskot Bloub (diturunkan dari video siklus bloub).
 *
 * - [Idle]: awan dengan dua mata miring, bernapas pelan dan berkedip.
 * - [Alert]: tanda seru yang bergoyang (galat / tanpa koneksi).
 * - [Notify]: awan + titik biru berdenyut (ada kabar).
 * - [Morph]: awan -> telur -> segi enam -> segitiga -> bola -> segitiga beredar dengan cincin orbit, lalu mengulang.
 */
enum class BloubMood { Idle, Alert, Notify, Morph }

/**
 * Maskot Bloub, digambar murni lewat `Canvas` (tanpa berkas video/Lottie).
 *
 * Murah: SATU animasi tak berujung per instans, nilainya hanya dibaca di fase gambar (tanpa rekomposisi per frame).
 * Kurangi-gerakan ([MvTheme.motion]) = pose diam. [body] = warna badan (bawaan: aksen tema), [eye] = warna mata
 * (biasanya warna latar di belakangnya supaya mata tampak berlubang). [accent] = dasar palet titik notifikasi dan cincin
 * orbit (ikut tema, bukan warna tetap). [contentDescription] null = dekoratif (disembunyikan dari TalkBack).
 *
 * [playful] = Easter egg (hanya suasana [BloubMood.Idle]/[BloubMood.Notify], mati saat Kurangi gerakan):
 * ketuk 1x = lompat, 2x = kedip sebelah, 3x = pusing, 5x = mata hati, 8x = konfeti; tahan lama = tidur (ketuk = kaget).
 * [tappable] = false untuk Bloub di dalam kartu yang bisa diketuk (hiasan musiman tetap tampil, ketukan tetap milik kartu).
 * Tanpa ketukan: topi musiman (Natal 15-26 Des, Tahun Baru 30 Des-2 Jan, Valentine 13-15 Feb, 17 Agustusan 14-17 Agu)
 * dan mata setengah mengantuk pada pukul 00.00-04.59.
 */
@Composable
fun Bloub(
    mood: BloubMood,
    modifier: Modifier = Modifier,
    size: Dp = 64.dp,
    body: Color = MvTheme.colors.accent,
    eye: Color = MvTheme.colors.bg,
    contentDescription: String? = null,
    accent: Color = MvTheme.colors.accent,
    playful: Boolean = false,
    tappable: Boolean = true,
) {
    val reduce = MvTheme.motion.reduce
    val phase: State<Float>? =
        if (reduce) {
            null
        } else {
            rememberInfiniteTransition(label = "bloub").animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(periodMs(mood), easing = LinearEasing), RepeatMode.Restart),
                label = "bloubPhase",
            )
        }
    val semantic =
        if (contentDescription != null) {
            Modifier.semantics { this.contentDescription = contentDescription }
        } else {
            Modifier.clearAndSetSemantics { }
        }
    val palette = remember(accent) { paletteOf(accent) }
    val faceMood = mood == BloubMood.Idle || mood == BloubMood.Notify

    // ---- Easter egg: satu jam kecil (0..1) + jenis yang sedang main; dibaca hanya di fase gambar.
    val scope = rememberCoroutineScope()
    var egg by remember { mutableStateOf(Egg.None) }
    val eggT = remember { Animatable(0f) }
    val job = remember { arrayOfNulls<Job>(1) }
    val taps = remember { longArrayOf(0L, 0L) } // [0] waktu ketukan terakhir, [1] jumlah beruntun
    val sleepy = remember(playful) { playful && java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY) in 0..4 }

    fun play(kind: Egg, ms: Int) {
        job[0]?.cancel()
        job[0] =
            scope.launch {
                egg = kind
                eggT.snapTo(0f)
                eggT.animateTo(1f, tween(ms, easing = LinearEasing))
                egg = Egg.None
            }
    }

    val gestures =
        if (playful && tappable && !reduce && faceMood) {
            Modifier.pointerInput(mood) {
                detectTapGestures(
                    onLongPress = {
                        taps[1] = 0L
                        play(Egg.Sleep, 5200)
                    },
                    onTap = {
                        val now = SystemClock.uptimeMillis()
                        if (egg == Egg.Sleep) {
                            // Dibangunkan: kaget (lompat), rangkaian ketukan mulai dari awal.
                            taps[1] = 0L
                            taps[0] = now
                            play(Egg.Hop, 520)
                            return@detectTapGestures
                        }
                        taps[1] = if (now - taps[0] > 900L) 1L else taps[1] + 1L
                        taps[0] = now
                        when (taps[1].toInt()) {
                            2 -> play(Egg.Wink, 700)
                            3 -> play(Egg.Dizzy, 1300)
                            5 -> play(Egg.Hearts, 1800)
                            8 -> {
                                play(Egg.Party, 2000)
                                taps[1] = 0L
                            }
                            else -> play(Egg.Hop, 520)
                        }
                    },
                )
            }
        } else {
            Modifier
        }

    Canvas(modifier.size(size).then(semantic).then(gestures)) {
        val s = this.size.minDimension
        // Diam (kurangi gerak): pose yang paling mudah dikenali untuk tiap suasana.
        val t = phase?.value ?: STILL_T
        val hat = if (playful && faceMood && s >= 28.dp.toPx()) currentSeason else Season.None
        when (mood) {
            BloubMood.Idle -> drawIdle(s, t, body, eye, false, palette, egg, eggT.value, sleepy, hat)
            BloubMood.Notify -> drawIdle(s, t, body, eye, true, palette, egg, eggT.value, sleepy, hat)
            BloubMood.Alert -> drawAlert(s, t, body)
            BloubMood.Morph -> drawMorph(s, if (phase == null) STILL_MORPH_T else t, body, eye, palette.orbit)
        }
    }
}

private fun periodMs(mood: BloubMood): Int =
    when (mood) {
        BloubMood.Idle, BloubMood.Notify -> 4200
        BloubMood.Alert -> 1600
        BloubMood.Morph -> 10800
    }

private const val STILL_T = 0.25f

// Di tengah segmen "awan" (segmen pertama dari enam).
private const val STILL_MORPH_T = 0.07f

/** Palet turunan warna aksen tema: titik notifikasi (komplemen) dan enam warna cincin orbit/konfeti. */
private class BloubPalette(val dot: Color, val orbit: List<Color>)

private fun paletteOf(accent: Color): BloubPalette =
    BloubPalette(dot = hueShift(accent, 150f), orbit = List(6) { hueShift(accent, it * 60f) })

/** Geser rona; jenuh/terang dijaga minimal supaya tetap terlihat di latar terang maupun gelap. */
private fun hueShift(c: Color, deg: Float): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(c.toArgb(), hsv)
    hsv[0] = ((hsv[0] + deg) % 360f + 360f) % 360f
    hsv[1] = hsv[1].coerceAtLeast(0.45f)
    hsv[2] = hsv[2].coerceAtLeast(0.75f)
    return Color(android.graphics.Color.HSVToColor(hsv))
}

private enum class Egg { None, Hop, Wink, Dizzy, Hearts, Party, Sleep }

private enum class Season { None, Santa, Party, Heart, Flag }

/** Dihitung sekali per proses (tanggal tidak berubah selama aplikasi hidup, cukup untuk hiasan). */
private val currentSeason: Season by lazy {
    val c = java.util.Calendar.getInstance()
    val m = c.get(java.util.Calendar.MONTH) + 1
    val d = c.get(java.util.Calendar.DAY_OF_MONTH)
    when {
        m == 12 && d in 15..26 -> Season.Santa
        (m == 12 && d >= 30) || (m == 1 && d <= 2) -> Season.Party
        m == 2 && d in 13..15 -> Season.Heart
        m == 8 && d in 14..17 -> Season.Flag
        else -> Season.None
    }
}

private fun smooth(x: Float): Float = x * x * (3f - 2f * x)

private fun twoPi() = 2f * PI.toFloat()

/** 1 = mata terbuka, turun ke ~0 sebentar saat berkedip (dua kali berdekatan lalu jeda panjang). */
private fun blink(t: Float): Float {
    fun dip(center: Float, half: Float): Float {
        val d = kotlin.math.abs(t - center)
        return if (d >= half) 0f else sin(PI.toFloat() * (1f - d / half) / 2f).let { it * it }
    }
    return 1f - 0.92f * max(dip(0.80f, 0.035f), dip(0.90f, 0.035f))
}

private fun easeOutBack(x: Float): Float {
    val c1 = 1.70158f
    val c3 = c1 + 1f
    val p = x - 1f
    return 1f + c3 * p * p * p + c1 * p * p
}

private val CLOUD =
    listOf(
        Triple(0.50f, 0.52f, 0.30f),
        Triple(0.33f, 0.34f, 0.20f),
        Triple(0.67f, 0.32f, 0.20f),
        Triple(0.24f, 0.58f, 0.20f),
        Triple(0.77f, 0.58f, 0.20f),
        Triple(0.50f, 0.74f, 0.22f),
        Triple(0.32f, 0.72f, 0.18f),
        Triple(0.68f, 0.72f, 0.18f),
    )

internal fun DrawScope.bloubCloud(s: Float, color: Color) {
    for ((x, y, r) in CLOUD) drawCircle(color, r * s, Offset(x * s, y * s))
}

/** Dua mata berbentuk kapsul, miring [tilt] derajat; [open] 0..1 = tinggi relatif (kedip). */
internal fun DrawScope.bloubEyes(
    s: Float,
    cx: Float,
    cy: Float,
    w: Float,
    h: Float,
    gap: Float,
    tilt: Float,
    open: Float,
    color: Color,
    look: Float = 0f,
    openRight: Float = Float.NaN,
) {
    val ew = w * s
    for (side in intArrayOf(-1, 1)) {
        val o = if (side == 1 && !openRight.isNaN()) openRight else open
        val eh = h * s * o.coerceAtLeast(0.08f)
        val x = (cx + side * gap) * s + look
        val y = cy * s
        rotate(tilt, Offset(x, y)) {
            drawRoundRect(color, Offset(x - ew / 2f, y - eh / 2f), Size(ew, eh), CornerRadius(ew / 2f))
        }
    }
}

private fun DrawScope.drawIdle(
    s: Float,
    t: Float,
    body: Color,
    eye: Color,
    notify: Boolean,
    pal: BloubPalette,
    egg: Egg,
    et: Float,
    sleepy: Boolean,
    season: Season,
) {
    val breath = sin(twoPi() * t) * (if (egg == Egg.Sleep) 2.2f else 1f)
    var lift = 0f
    var sx = 1f
    var sy = 1f
    var spin = 0f
    when (egg) {
        Egg.Hop -> {
            val k = sin(PI.toFloat() * et)
            lift = 0.13f * s * k
            sy = 1f + 0.10f * k
            sx = 1f - 0.06f * k
        }
        Egg.Dizzy -> spin = 360f * smooth(et)
        else -> Unit
    }
    withTransform({
        translate(0f, -lift)
        rotate(spin, Offset(s / 2f, s * 0.6f))
        scale((1f - 0.015f * breath) * sx, (1f + 0.022f * breath) * sy, Offset(s / 2f, s * 0.95f))
    }) {
        bloubCloud(s, body)
        drawFace(s, t, eye, egg, et, sleepy)
        drawSeason(s, season, body, pal)
    }
    when (egg) {
        Egg.Hearts -> drawFloatingHearts(s, et)
        Egg.Party -> drawConfetti(s, et, pal)
        Egg.Sleep -> drawZzz(s, et, body)
        else -> Unit
    }
    if (notify) {
        val pulse = 1f + 0.12f * sin(twoPi() * t * 2f)
        val r = 0.105f * s * pulse
        val c = Offset(0.8f * s, 0.2f * s)
        drawCircle(eye, r + 0.03f * s, c) // cincin pemisah berwarna latar
        drawCircle(pal.dot, r, c)
    }
}

private fun DrawScope.drawFace(s: Float, t: Float, eye: Color, egg: Egg, et: Float, sleepy: Boolean) {
    val open = blink(t) * (if (sleepy) 0.5f else 1f)
    val look = sin(twoPi() * t * 0.5f) * 0.012f * s
    when (egg) {
        Egg.Sleep -> bloubEyes(s, 0.5f, 0.5f, 0.12f, 0.27f, 0.145f, 14f, 0.1f, eye)
        Egg.Wink -> {
            val right = if (et in 0.15f..0.75f) 0.08f else open
            bloubEyes(s, 0.5f, 0.5f, 0.12f, 0.27f, 0.145f, 14f, open, eye, look, right)
        }
        Egg.Dizzy -> {
            for (side in intArrayOf(-1, 1)) {
                spiralEye((0.5f + side * 0.145f) * s, 0.5f * s, 0.085f * s, et * 720f * PI.toFloat() / 180f, eye, 0.028f * s)
            }
        }
        Egg.Hearts -> {
            val beat = 1f + 0.12f * sin(twoPi() * et * 4f)
            for (side in intArrayOf(-1, 1)) {
                drawPath(heartPath((0.5f + side * 0.145f) * s, 0.5f * s, 0.095f * s * beat), eye)
            }
        }
        else -> bloubEyes(s, 0.5f, 0.5f, 0.12f, 0.27f, 0.145f, 14f, open, eye, look)
    }
}

private fun DrawScope.spiralEye(cx: Float, cy: Float, r: Float, rot: Float, color: Color, stroke: Float) {
    val p = Path()
    val n = 36
    for (i in 0..n) {
        val f = i / n.toFloat()
        val a = rot + f * 2.2f * twoPi()
        val x = cx + r * f * cos(a)
        val y = cy + r * f * sin(a)
        if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
    }
    drawPath(p, color, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

private fun heartPath(cx: Float, cy: Float, w: Float): Path =
    Path().apply {
        moveTo(cx, cy + w * 0.35f)
        cubicTo(cx - w * 0.9f, cy - w * 0.1f, cx - w * 0.45f, cy - w * 0.7f, cx, cy - w * 0.25f)
        cubicTo(cx + w * 0.45f, cy - w * 0.7f, cx + w * 0.9f, cy - w * 0.1f, cx, cy + w * 0.35f)
        close()
    }

private fun DrawScope.drawFloatingHearts(s: Float, et: Float) {
    for (k in 0 until 5) {
        val u = (et * 1.25f - k * 0.1f).coerceIn(0f, 1f)
        if (u <= 0f || u >= 1f) continue
        val x = (0.26f + 0.12f * k) * s + sin(u * 6f + k) * 0.02f * s
        val y = (0.30f - 0.34f * u) * s
        drawPath(heartPath(x, y, 0.07f * s), Color(0xFFFF6B8A).copy(alpha = 1f - u))
    }
}

private fun DrawScope.drawConfetti(s: Float, et: Float, pal: BloubPalette) {
    for (k in 0 until 22) {
        val a = k * 0.29f + (k % 3) * 0.2f
        val speed = 0.22f + 0.07f * (k % 4)
        val x = 0.5f * s + cos(a) * speed * et * s
        val y = 0.4f * s + sin(a) * speed * et * s - 0.18f * s * et + 0.5f * et * et * s
        val alpha = (1f - et * et).coerceIn(0f, 1f)
        drawCircle(pal.orbit[k % pal.orbit.size].copy(alpha = alpha), 0.018f * s, Offset(x, y))
    }
}

private fun DrawScope.drawZzz(s: Float, et: Float, color: Color) {
    for (k in 0 until 3) {
        val f = (et * 2f + k / 3f) % 1f
        val z = (0.04f + 0.02f * k) * s
        val x = (0.74f + 0.10f * f + 0.02f * k) * s
        val y = (0.24f - 0.22f * f) * s
        val alpha = sin(PI.toFloat() * f).coerceIn(0f, 1f)
        val p =
            Path().apply {
                moveTo(x - z, y - z)
                lineTo(x + z, y - z)
                lineTo(x - z, y + z)
                lineTo(x + z, y + z)
            }
        drawPath(p, color.copy(alpha = alpha), style = Stroke(width = 0.018f * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/** Hiasan musiman di atas kepala (dalam koordinat badan, ikut napas/lompat). */
private fun DrawScope.drawSeason(s: Float, season: Season, body: Color, pal: BloubPalette) {
    when (season) {
        Season.Santa ->
            rotate(-12f, Offset(0.5f * s, 0.2f * s)) {
                val tip = Path().apply {
                    moveTo(0.33f * s, 0.20f * s)
                    lineTo(0.67f * s, 0.20f * s)
                    lineTo(0.62f * s, 0.03f * s)
                    close()
                }
                drawPath(tip, Color(0xFFD64545))
                drawRoundRect(Color.White, Offset(0.29f * s, 0.17f * s), Size(0.42f * s, 0.07f * s), CornerRadius(0.035f * s))
                drawCircle(Color.White, 0.04f * s, Offset(0.62f * s, 0.03f * s))
            }
        Season.Party ->
            rotate(10f, Offset(0.5f * s, 0.2f * s)) {
                val cone = Path().apply {
                    moveTo(0.39f * s, 0.20f * s)
                    lineTo(0.61f * s, 0.20f * s)
                    lineTo(0.50f * s, 0.01f * s)
                    close()
                }
                drawPath(cone, pal.dot)
                drawCircle(Color.White, 0.012f * s, Offset(0.47f * s, 0.15f * s))
                drawCircle(Color.White, 0.012f * s, Offset(0.53f * s, 0.12f * s))
                drawCircle(Color(0xFFFFD166), 0.035f * s, Offset(0.50f * s, 0.015f * s))
            }
        Season.Heart -> drawPath(heartPath(0.80f * s, 0.10f * s, 0.08f * s), Color(0xFFFF6B8A))
        Season.Flag -> {
            val pole = 0.012f * s
            drawLine(body, Offset(0.5f * s, 0.22f * s), Offset(0.5f * s, 0.0f), strokeWidth = pole, cap = StrokeCap.Round)
            drawRect(Color(0xFFE53935), Offset(0.5f * s, 0.0f), Size(0.2f * s, 0.045f * s))
            drawRect(Color.White, Offset(0.5f * s, 0.045f * s), Size(0.2f * s, 0.045f * s))
            drawRect(body, Offset(0.5f * s, 0.0f), Size(0.2f * s, 0.09f * s), style = Stroke(width = 0.006f * s))
        }
        Season.None -> Unit
    }
}

private fun DrawScope.drawAlert(s: Float, t: Float, body: Color) {
    // Goyang cepat di paruh awal siklus, lalu diam sebentar.
    val shake = if (t < 0.5f) sin(twoPi() * t * 4f) * 7f * (1f - t * 2f) else 0f
    rotate(shake, Offset(s / 2f, s / 2f)) {
        val bw = 0.14f * s
        drawRoundRect(body, Offset(s / 2f - bw / 2f, 0.08f * s), Size(bw, 0.54f * s), CornerRadius(bw / 2f))
        drawCircle(body, 0.08f * s, Offset(s / 2f, 0.84f * s))
    }
}

private fun polygon(n: Int, r: Float, rotDeg: Float, cx: Float, cy: Float, s: Float): Path {
    val p = Path()
    for (i in 0 until n) {
        val a = (rotDeg + 360f * i / n) * PI.toFloat() / 180f
        val x = (cx + r * cos(a)) * s
        val y = (cy + r * sin(a)) * s
        if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
    }
    p.close()
    return p
}

/** Poligon membulat: isi + garis tepi tebal bersambungan bulat. */
private fun DrawScope.roundedPoly(path: Path, color: Color, s: Float) {
    drawPath(path, color, style = Fill)
    drawPath(path, color, style = Stroke(width = 0.1f * s, join = StrokeJoin.Round))
}

private fun eggPath(s: Float): Path =
    Path().apply {
        moveTo(0.5f * s, 0.10f * s)
        cubicTo(0.68f * s, 0.10f * s, 0.84f * s, 0.38f * s, 0.84f * s, 0.60f * s)
        cubicTo(0.84f * s, 0.78f * s, 0.68f * s, 0.90f * s, 0.5f * s, 0.90f * s)
        cubicTo(0.32f * s, 0.90f * s, 0.16f * s, 0.78f * s, 0.16f * s, 0.60f * s)
        cubicTo(0.16f * s, 0.38f * s, 0.32f * s, 0.10f * s, 0.5f * s, 0.10f * s)
        close()
    }

private fun DrawScope.drawMorph(s: Float, t: Float, body: Color, eye: Color, orbit: List<Color>) {
    val segments = 6
    val x = t.coerceIn(0f, 0.9999f) * segments
    val idx = x.toInt()
    val u = x - idx
    val scale =
        when {
            u < 0.22f -> 0.55f + 0.45f * easeOutBack(u / 0.22f)
            u > 0.9f -> 1f - 0.3f * ((u - 0.9f) / 0.1f)
            else -> 1f
        }
    val bob = sin(twoPi() * u) * 0.01f * s
    withTransform({
        translate(0f, bob)
        scale(scale, scale, Offset(s / 2f, s / 2f))
    }) {
        val open = blink(u * 0.95f + 0.04f)
        when (idx) {
            0 -> {
                bloubCloud(s, body)
                bloubEyes(s, 0.5f, 0.5f, 0.12f, 0.27f, 0.145f, 14f, open, eye)
            }
            1 -> {
                drawPath(eggPath(s), body)
                bloubEyes(s, 0.55f, 0.43f, 0.07f, 0.15f, 0.07f, -25f, open, eye)
            }
            2 -> {
                roundedPoly(polygon(6, 0.34f, -90f, 0.5f, 0.5f, s), body, s)
                bloubEyes(s, 0.55f, 0.44f, 0.07f, 0.17f, 0.09f, -22f, open, eye)
            }
            3 -> {
                roundedPoly(polygon(3, 0.34f, -90f, 0.5f, 0.6f, s), body, s)
                bloubEyes(s, 0.5f, 0.64f, 0.07f, 0.12f, 0.12f, 0f, open, eye)
            }
            4 -> {
                drawCircle(body, 0.38f * s, Offset(s / 2f, s / 2f))
                bloubEyes(s, 0.55f, 0.40f, 0.07f, 0.15f, 0.07f, -25f, open, eye)
            }
            else -> {
                roundedPoly(polygon(3, 0.28f, 0f, 0.46f, 0.5f, s), body, s)
                bloubEyes(s, 0.55f, 0.49f, 0.06f, 0.16f, 0.07f, -10f, open, eye)
            }
        }
    }
    if (idx == 5) {
        val a = min(u / 0.25f, 1f) * (if (u > 0.9f) 1f - (u - 0.9f) / 0.1f else 1f)
        val spin = u * 360f
        for (k in 0 until 3) {
            rotate(spin * (if (k == 1) -1f else 1f) + k * 60f, Offset(s / 2f, s / 2f)) {
                drawArc(
                    color = orbit[(k * 2) % orbit.size].copy(alpha = a),
                    startAngle = k * 40f,
                    sweepAngle = 250f,
                    useCenter = false,
                    topLeft = Offset(0.06f * s, 0.33f * s),
                    size = Size(0.88f * s, 0.34f * s),
                    style = Stroke(width = 0.022f * s, cap = StrokeCap.Round),
                )
            }
        }
    }
}
