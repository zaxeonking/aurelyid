package com.musicverse.app.splash

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.center
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.shared.theme.SplashColors
import kotlin.math.hypot

/**
 * Gaya splash. [Legacy] = splash lama (logo 4 batang -> nama -> zoom). Dua lainnya = kombo dari video "App Launch":
 * pembuka SAMA (gaya 1 Scale + fade + gaya 2 Logo draw), penutup berbeda:
 *  - [Combo123]: gaya 3 Circular reveal (lingkaran aksen membesar dari logo, lalu lingkaran terbuka dari pojok kiri atas).
 *  - [Combo125]: gaya 5 Shared element (nama memudar, logo mengecil dan terbang ke pojok kiri atas, splash memudar).
 */
enum class SplashStyle { Legacy, Combo123, Combo125 }

/** Angka waktu (ms). Semua tebakan dari video; sesuaikan di perangkat. */
internal object ComboSpec {
    // Pembuka (jam `clock`, 0..INTRO_MS)
    const val OUTLINE_MS = 700f // gaya 2: garis kotak logo digambar
    const val BARS_START_MS = 450f // gaya 2: garis batang digambar
    const val BARS_MS = 650f
    const val BARS_STAGGER_MS = 90f
    const val FILL_START_MS = 1050f // gaya 2: isi mengalir penuh
    const val FILL_MS = 420f
    const val POP_START_MS = 1050f // gaya 1: logo membesar + overshoot
    const val POP_MS = 700f
    const val LETTER_START_MS = 1250f // gaya 1: nama naik + memudar masuk, huruf per huruf
    const val LETTER_MS = 640f
    const val LETTER_STAGGER_MS = 55f
    // Prelude Bloub (lompat -> bingung -> meluncur ke atas), lihat SplashBloub.kt. Logo mulai saat Bloub sudah hampir hilang;
    // Bloub jatuh ke atas logo di BloubIntro.FALL_START_MS.
    const val LOGO_START_MS = 1900f
    const val LOGO_INTRO_MS = 2400f
    const val INTRO_MS = LOGO_START_MS + LOGO_INTRO_MS

    // Penutup 123 (jam `exit`)
    const val FLOOD_MS = 440f
    const val FADE_OUT_START_MS = 520f
    const val FADE_OUT_MS = 80f
    const val HOLE_START_MS = 600f
    const val HOLE_MS = 520f
    const val EXIT_123_MS = 1120f

    // Penutup 125
    const val WORD_FADE_MS = 240f
    const val FLY_START_MS = 180f
    const val FLY_MS = 560f
    const val BG_FADE_START_MS = 260f
    const val BG_FADE_MS = 520f
    const val TILE_FADE_START_MS = 720f
    const val TILE_FADE_MS = 180f
    const val EXIT_125_MS = 900f

    fun exitMs(style: SplashStyle): Float = if (style == SplashStyle.Combo125) EXIT_125_MS else EXIT_123_MS
}

private val TILE_SIZE = 138.dp
private const val TILE_CORNER = 0.27f
private val FLY_TARGET_SIZE = 36.dp
private val CORNER_GUTTER = 20.dp

@Composable
internal fun MvSplashCombo(
    clock: () -> Float,
    exit: () -> Float,
    style: SplashStyle,
    colors: SplashColors,
) {
    val bg = Color(0xFF000000.toInt() or colors.bg.removePrefix("#").toInt(16))
    val ink = Color(0xFF000000.toInt() or colors.ink.removePrefix("#").toInt(16))
    val accent = Color(0xFF000000.toInt() or colors.accent.removePrefix("#").toInt(16))
    val circular = style == SplashStyle.Combo123
    val density = LocalDensity.current
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    var tileCenter by remember { mutableStateOf(Offset.Unspecified) }
    // Jam logo: berjalan setelah prelude Bloub (nilai negatif = belum mulai; splashPhase menjepitnya ke 0).
    val logoClock: () -> Float = { clock() - ComboSpec.LOGO_START_MS }

    // 0..1: seberapa jauh lingkaran aksen sudah membanjir (logo + nama berbalik warna mengikutinya).
    val flood: () -> Float = { if (circular) splashPhase(exit(), 0f, ComboSpec.FLOOD_MS, SplashSpec.Standard) else 0f }
    // Isi (logo + nama) memudar tepat sebelum lingkaran terbuka (123).
    val contentFade: () -> Float = {
        if (circular) 1f - splashPhase(exit(), ComboSpec.FADE_OUT_START_MS, ComboSpec.FADE_OUT_MS, SplashSpec.Standard) else 1f
    }

    Box(
        Modifier
            .fillMaxSize()
            // Offscreen: lubang lingkaran (BlendMode.Clear) hanya menghapus lapisan splash, bukan aplikasi di baliknya.
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent().changes.forEach { it.consume() }
                }
            }
            .clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) {
        // Latar + banjir aksen.
        Canvas(Modifier.fillMaxSize()) {
            val bgAlpha = if (circular) 1f else 1f - splashPhase(exit(), ComboSpec.BG_FADE_START_MS, ComboSpec.BG_FADE_MS, SplashSpec.Standard)
            drawRect(bg, alpha = bgAlpha)
            val f = flood()
            if (f > 0f) {
                val center = if (tileCenter.isSpecified) tileCenter else size.center
                drawCircle(accent, radius = hypot(size.width, size.height) * f, center = center)
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            ComboTile(
                clock = logoClock,
                exit = exit,
                style = style,
                accent = accent,
                bg = bg,
                flood = flood,
                contentFade = contentFade,
                tileCenter = tileCenter,
                flyTarget =
                    Offset(
                        with(density) { (CORNER_GUTTER + FLY_TARGET_SIZE / 2).toPx() },
                        with(density) { (topInset + 16.dp + FLY_TARGET_SIZE / 2).toPx() },
                    ),
                onCenter = { tileCenter = it },
            )
            ComboWordmark(logoClock, exit, style, ink, bg, flood, contentFade)
        }

        // Bloub: melompat masuk, bingung, meluncur ke atas; setelah logo terbentuk jatuh dan duduk di atas logo.
        // Warna berbalik mengikuti banjir aksen (seperti nama), memudar bersama isi di penutup.
        Canvas(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = contentFade() },
        ) {
            val f = flood()
            val body = 96.dp.toPx()
            BloubIntro.draw(
                scope = this,
                t = clock(),
                ink = lerpColor(ink, bg, f),
                bg = lerpColor(bg, ink, f),
                bodyPx = body,
                restX = if (tileCenter.isSpecified) tileCenter.x else Float.NaN,
                restGround = if (tileCenter.isSpecified) tileCenter.y - TILE_SIZE.toPx() / 2f else Float.NaN,
            )
        }

        // Lubang lingkaran (123): membuka dari dekat pojok kiri atas, memperlihatkan aplikasi di baliknya.
        if (circular) {
            Canvas(Modifier.fillMaxSize()) {
                val h = splashPhase(exit(), ComboSpec.HOLE_START_MS, ComboSpec.HOLE_MS, SplashSpec.Zoom)
                if (h > 0f) {
                    val origin = Offset((CORNER_GUTTER + FLY_TARGET_SIZE / 2).toPx(), (topInset + 16.dp + FLY_TARGET_SIZE / 2).toPx())
                    // Jari-jari akhir = jarak terjauh dari titik asal ke sudut layar.
                    val far = hypot(maxOf(origin.x, size.width - origin.x), maxOf(origin.y, size.height - origin.y))
                    drawCircle(Color.Black, radius = far * h, center = origin, blendMode = BlendMode.Clear)
                }
            }
        }
    }
}

@Composable
private fun ComboTile(
    clock: () -> Float,
    exit: () -> Float,
    style: SplashStyle,
    accent: Color,
    bg: Color,
    flood: () -> Float,
    contentFade: () -> Float,
    tileCenter: Offset,
    flyTarget: Offset,
    onCenter: (Offset) -> Unit,
) {
    Canvas(
        Modifier
            .size(TILE_SIZE)
            // Diukur SEBELUM graphicsLayer di bawah, jadi pusatnya = posisi diam (tanpa skala/terbang).
            .onGloballyPositioned { c -> onCenter(c.positionInRoot() + Offset(c.size.width / 2f, c.size.height / 2f)) }
            .graphicsLayer {
                // Gaya 1: logo membesar dengan overshoot saat isi mengalir.
                val pop = lerp(0.88f, 1f, splashPhase(clock(), ComboSpec.POP_START_MS, ComboSpec.POP_MS, SplashSpec.Letter))
                var s = pop
                if (style == SplashStyle.Combo125 && tileCenter.isSpecified) {
                    // Gaya 5: terbang ke pojok kiri atas sambil mengecil.
                    val p = splashPhase(exit(), ComboSpec.FLY_START_MS, ComboSpec.FLY_MS, SplashSpec.Zoom)
                    translationX = (flyTarget.x - tileCenter.x) * p
                    translationY = (flyTarget.y - tileCenter.y) * p
                    s = lerp(pop, FLY_TARGET_SIZE.toPx() / TILE_SIZE.toPx(), p)
                    alpha = 1f - splashPhase(exit(), ComboSpec.TILE_FADE_START_MS, ComboSpec.TILE_FADE_MS, SplashSpec.Standard)
                } else {
                    alpha = contentFade()
                }
                scaleX = s
                scaleY = s
            }
            .drawWithCache {
                val side = size.minDimension
                val stroke = 4.dp.toPx()
                val barStroke = 2.dp.toPx()
                val inset = stroke / 2f
                val tilePath =
                    Path().apply {
                        addRoundRect(
                            RoundRect(inset, inset, side - inset, side - inset, CornerRadius(side * TILE_CORNER)),
                        )
                    }
                val tileMeasure = PathMeasure().also { it.setPath(tilePath, false) }
                val barPaths =
                    SplashSpec.Bars.map { b ->
                        val w = side * b.width
                        val r = w / 2f
                        Path().apply {
                            addRoundRect(RoundRect(side * b.left, side * b.top, side * b.left + w, side * b.top + side * b.height, CornerRadius(r)))
                        }
                    }
                val barMeasures = barPaths.map { p -> PathMeasure().also { it.setPath(p, false) } }
                val segment = Path()
                val letter = SplashSpec.letterA(side)
                val letterMeasure = PathMeasure().also { it.setPath(letter, false) }
                val letterStyle = SplashSpec.AStyle(side)
                onDrawBehind {
                    val t = clock()
                    val inv = flood()
                    // Isi mengalir: kotak jadi aksen, batang jadi warna latar (seperti ikon aplikasi). Saat banjir, berbalik.
                    val fill = splashPhase(t, ComboSpec.FILL_START_MS, ComboSpec.FILL_MS, SplashSpec.Standard)
                    val tileColor = lerpColor(accent, bg, inv)
                    val barColor = lerpColor(bg, accent, inv)

                    // Gaya 2: garis kotak digambar.
                    val outline = splashPhase(t, 0f, ComboSpec.OUTLINE_MS, SplashSpec.Standard)
                    if (fill < 1f && outline > 0f) {
                        segment.reset()
                        tileMeasure.getSegment(0f, tileMeasure.length * outline, segment, true)
                        drawPath(segment, accent, style = Stroke(width = stroke, cap = StrokeCap.Round))
                    }
                    if (fill > 0f) drawPath(tilePath, tileColor, alpha = fill)

                    // Huruf A ditarik seperti pena; warnanya ikut berbalik saat kotak terisi.
                    val drawn = splashPhase(t, ComboSpec.BARS_START_MS, ComboSpec.BARS_MS, SplashSpec.Bar)
                    if (drawn > 0f) {
                        segment.reset()
                        letterMeasure.getSegment(0f, letterMeasure.length * drawn, segment, true)
                        drawPath(segment, lerpColor(accent, barColor, fill), style = letterStyle)
                    }

                    // Gaya 2: garis batang digambar satu per satu, lalu terisi.
                    barPaths.forEachIndexed { i, path ->
                        val p = splashPhase(t, ComboSpec.BARS_START_MS + i * ComboSpec.BARS_STAGGER_MS, ComboSpec.BARS_MS, SplashSpec.Bar)
                        if (fill < 1f && p > 0f) {
                            segment.reset()
                            barMeasures[i].getSegment(0f, barMeasures[i].length * p, segment, true)
                            drawPath(segment, accent, style = Stroke(width = barStroke, cap = StrokeCap.Round))
                        }
                        if (fill > 0f) drawPath(path, barColor, alpha = fill)
                    }
                }
            },
    ) {}
}

@Composable
private fun ComboWordmark(
    clock: () -> Float,
    exit: () -> Float,
    style: SplashStyle,
    ink: Color,
    bg: Color,
    flood: () -> Float,
    contentFade: () -> Float,
) {
    val nameStyle =
        MvTheme.type.pageTitle.copy(
            fontSize = 45.sp,
            lineHeight = 45.sp,
            letterSpacing = (-0.02).em,
        )
    Row(
        Modifier.graphicsLayer {
            alpha =
                if (style == SplashStyle.Combo125) {
                    1f - splashPhase(exit(), 0f, ComboSpec.WORD_FADE_MS, SplashSpec.Standard)
                } else {
                    contentFade()
                }
        },
    ) {
        "Aurely".forEachIndexed { i, ch ->
            // Warna berbalik (ink -> latar) mengikuti banjir aksen: dua lapis teks, ink memudar keluar dan latar memudar masuk.
            Box {
                BasicText(
                    text = ch.toString(),
                    style = nameStyle.copy(color = ink),
                    modifier =
                        Modifier.graphicsLayer {
                            val delay = ComboSpec.LETTER_START_MS + i * ComboSpec.LETTER_STAGGER_MS
                            val p = splashPhase(clock(), delay, ComboSpec.LETTER_MS, SplashSpec.Letter)
                            alpha = p.coerceIn(0f, 1f) * (1f - flood())
                            translationY = 18.dp.toPx() * (1f - p)
                            val s = lerp(0.8f, 1f, p)
                            scaleX = s
                            scaleY = s
                        },
                )
                BasicText(
                    text = ch.toString(),
                    style = nameStyle.copy(color = bg),
                    modifier =
                        Modifier.graphicsLayer {
                            alpha = flood()
                        },
                )
            }
        }
    }
}
