package com.musicverse.app.designsystem

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.floor

/**
 * Animasi yang dikendalikan GULIRAN (scroll-linked), 8 gaya dari referensi "Scroll Styles":
 *
 *  1. Fade up      -> [mvFadeUp]        konten naik + memudar masuk saat memasuki layar
 *  2. Parallax     -> [mvParallax]      lapisan bergerak dengan kecepatan berbeda dari isi
 *  3. Sticky       -> [mvStickyBar] (+ `pinOnScroll` yang sudah ada) bagian menempel, latar muncul saat menempel
 *  4. Horizontal   -> [mvDriftX]        gulir ke bawah, isi bergeser ke samping
 *  5. Scale in     -> [mvScaleIn]       gambar membesar sampai penuh saat masuk
 *  6. Text reveal  -> [MvWordReveal]    kata menyala satu per satu mengikuti gulir
 *  7. Stagger      -> [mvStagger]       kartu mendarat satu demi satu
 *  8. Progress bar -> [MvScrollProgressBar] garis tipis menunjukkan sejauh mana halaman terbaca
 *
 * Semuanya dihitung di fase GAMBAR (graphicsLayer / drawBehind), jadi tidak ada komposisi ulang per frame.
 * Posisi item dibaca sekali per frame lewat `onGloballyPositioned`. Item yang SUDAH terlihat saat halaman dibuka
 * langsung tampil penuh (progres = 1), jadi tidak ada efek "muncul" saat halaman dibuka; efek hanya terjadi untuk
 * isi yang baru masuk dari tepi bawah layar karena digulir. Semua mati bila "kurangi gerakan" aktif.
 */

/** Posisi vertikal sebuah elemen di jendela; ditulis dari `onGloballyPositioned`, dibaca di fase gambar. */
@Stable
class MvScrollTrack {
    /** Y tepi atas elemen di jendela (px). NaN = belum diukur -> dianggap sudah tampil. */
    var top by mutableFloatStateOf(Float.NaN)
        internal set

    var height by mutableFloatStateOf(0f)
        internal set
}

private fun Modifier.mvTrack(track: MvScrollTrack): Modifier =
    onGloballyPositioned { c ->
        if (c.isAttached) {
            track.top = c.positionInWindow().y
            track.height = c.size.height.toFloat()
        }
    }

/**
 * Progres masuk 0..1: 0 = baru menyentuh tepi bawah layar, 1 = sudah [zone] (pecahan tinggi layar) di atas tepi itu.
 * [lag] menunda progres (dipakai stagger): makin besar makin lambat mencapai 1.
 */
private fun entryProgress(top: Float, winH: Float, zone: Float, lag: Float): Float {
    if (top.isNaN() || winH <= 0f) return 1f
    val raw = (winH - top) / (winH * zone)
    return (raw - lag).coerceIn(0f, 1f)
}

private fun easeOut(p: Float): Float {
    val q = 1f - p
    return 1f - q * q * q
}

@Composable
private fun windowHeightPx(): Float {
    val cfg = LocalConfiguration.current
    val density = LocalDensity.current
    return with(density) { cfg.screenHeightDp.dp.toPx() }
}

/** 1. FADE UP: naik [distance] sambil memudar masuk saat elemen memasuki layar dari bawah. */
@Composable
fun Modifier.mvFadeUp(
    distance: Dp = 28.dp,
    zone: Float = 0.16f,
    lag: Float = 0f,
): Modifier {
    if (MvTheme.motion.reduce) return this
    val track = remember { MvScrollTrack() }
    val winH = windowHeightPx()
    val distPx = with(LocalDensity.current) { distance.toPx() }
    return this
        .mvTrack(track)
        .graphicsLayer {
            val p = easeOut(entryProgress(track.top, winH, zone, lag))
            alpha = p
            translationY = (1f - p) * distPx
        }
}

/** 7. STAGGER: seperti [mvFadeUp] tetapi tiap saudara tertunda [stepIndex] x [step]; pakai indeks kolom/baris dalam grup. */
@Composable
fun Modifier.mvStagger(
    stepIndex: Int,
    step: Float = 0.22f,
    distance: Dp = 24.dp,
    zone: Float = 0.2f,
): Modifier = mvFadeUp(distance = distance, zone = zone, lag = stepIndex.coerceAtLeast(0) * step)

/** 5. SCALE IN: membesar dari [from] ke 1 (dan memudar sedikit) saat masuk layar. Cocok untuk sampul/gambar. */
@Composable
fun Modifier.mvScaleIn(
    from: Float = 0.86f,
    zone: Float = 0.24f,
): Modifier {
    if (MvTheme.motion.reduce) return this
    val track = remember { MvScrollTrack() }
    val winH = windowHeightPx()
    return this
        .mvTrack(track)
        .graphicsLayer {
            val p = easeOut(entryProgress(track.top, winH, zone, 0f))
            val s = from + (1f - from) * p
            scaleX = s
            scaleY = s
            alpha = 0.35f + 0.65f * p
        }
}

/**
 * 4. HORIZONTAL: elemen meluncur dari samping ke posisinya selagi digulir masuk. [direction] = +1 dari kanan,
 * -1 dari kiri (silih berganti antar baris terasa hidup).
 */
@Composable
fun Modifier.mvDriftX(
    distance: Dp = 48.dp,
    direction: Int = 1,
    zone: Float = 0.3f,
): Modifier {
    if (MvTheme.motion.reduce) return this
    val track = remember { MvScrollTrack() }
    val winH = windowHeightPx()
    val distPx = with(LocalDensity.current) { distance.toPx() }
    val sign = if (direction >= 0) 1f else -1f
    return this
        .mvTrack(track)
        .graphicsLayer {
            val p = easeOut(entryProgress(track.top, winH, zone, 0f))
            translationX = sign * (1f - p) * distPx
            alpha = 0.4f + 0.6f * p
        }
}

/**
 * 2. PARALLAX: elemen (mis. sampul/hero) bergerak turun sebesar [factor] x gulir, jadi tampak lebih lambat dari isi.
 * [scrollPx] = jarak gulir halaman dalam px (mis. `listState.mvScrollPx()`). Pergeseran dibatasi [maxShift]; hero
 * memudar sepanjang [fadeOver] gulir (0.dp = tanpa pudar). Pasang pada elemen yang digambar DI BAWAH teks di bawahnya,
 * karena elemen ini mendekati teks itu saat digulir.
 */
@Composable
fun Modifier.mvParallax(
    scrollPx: () -> Float,
    factor: Float = 0.3f,
    maxShift: Dp = 90.dp,
    fadeOver: Dp = 240.dp,
): Modifier {
    if (MvTheme.motion.reduce) return this
    val density = LocalDensity.current
    val maxPx = with(density) { maxShift.toPx() }
    val fadePx = with(density) { fadeOver.toPx() }
    return this.graphicsLayer {
        val s = scrollPx().coerceAtLeast(0f)
        translationY = (s * factor).coerceAtMost(maxPx)
        if (fadePx > 0f) alpha = (1f - s / fadePx).coerceIn(0f, 1f)
    }
}

/**
 * 3. STICKY: latar + garis tipis untuk bilah yang menempel; muncul bertahap saat isi mulai tergulir di bawahnya.
 * [progress] 0..1 (mis. `{ (scrollPx() / 80f).coerceIn(0f, 1f) }`). Tombol kembali menempel yang sudah ada
 * (`pinOnScroll`) tetap dipakai untuk halaman non-lazy.
 */
fun Modifier.mvStickyBar(
    progress: () -> Float,
    background: Color,
    line: Color,
): Modifier =
    this.drawBehind {
        val p = progress().coerceIn(0f, 1f)
        if (p > 0f) {
            drawRect(background.copy(alpha = background.alpha * p))
            drawRect(line.copy(alpha = line.alpha * p), topLeft = Offset(0f, size.height - 1f), size = Size(size.width, 1f))
        }
    }

/**
 * 8. PROGRESS BAR: garis [height] di atas halaman; lebarnya = [progress] (0..1). Dibaca di fase gambar.
 * Pasang di dalam `Box` yang sama dengan daftar (alignment atas).
 */
@Composable
fun MvScrollProgressBar(
    progress: () -> Float,
    color: Color,
    modifier: Modifier = Modifier,
    height: Dp = 2.dp,
    track: Color = Color.Transparent,
) {
    if (MvTheme.motion.reduce) return
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .drawBehind {
                if (track.alpha > 0f) drawRect(track)
                val p = progress().coerceIn(0f, 1f)
                if (p > 0f) drawRect(color, size = Size(size.width * p, size.height))
            },
    )
}

/**
 * 6. TEXT REVEAL: kata menyala satu per satu seiring teks naik melewati layar. Menyala penuh saat teks berada di
 * [zone] teratas dari tepi bawah. Hanya komposisi ulang saat jumlah kata menyala berubah (bukan tiap frame).
 */
@Composable
fun MvWordReveal(
    text: String,
    style: TextStyle,
    litColor: Color,
    dimColor: Color,
    modifier: Modifier = Modifier,
    zone: Float = 0.45f,
    maxLines: Int = Int.MAX_VALUE,
) {
    val words = remember(text) { text.split(' ').filter { it.isNotEmpty() } }
    if (MvTheme.motion.reduce || words.isEmpty()) {
        BasicText(text, style = style.copy(color = litColor), modifier = modifier, maxLines = maxLines)
        return
    }
    val track = remember { MvScrollTrack() }
    val winH = windowHeightPx()
    val lit by remember(words.size, winH, zone) {
        derivedStateOf {
            val p = entryProgress(track.top, winH, zone, 0f)
            floor(p * words.size).toInt().coerceIn(0, words.size)
        }
    }
    val annotated: AnnotatedString =
        remember(words, lit, litColor, dimColor) {
            buildAnnotatedString {
                words.forEachIndexed { i, w ->
                    withStyle(SpanStyle(color = if (i < lit) litColor else dimColor)) { append(w) }
                    if (i != words.lastIndex) append(' ')
                }
            }
        }
    BasicText(annotated, style = style, modifier = modifier.mvTrack(track), maxLines = maxLines)
}

// ---- Pembaca posisi gulir -------------------------------------------------------------------------------------

/** Jarak gulir (px) dari atas untuk parallax hero: offset item pertama; jika item pertama sudah lewat, nilai besar. */
fun LazyListState.mvScrollPx(): Float =
    if (firstVisibleItemIndex == 0) firstVisibleItemScrollOffset.toFloat() else 100_000f

/** Progres baca 0..1 untuk daftar lazy (perkiraan dari indeks + pecahan item pertama). */
fun LazyListState.mvProgress(): Float {
    val info = layoutInfo
    val total = info.totalItemsCount
    val visible = info.visibleItemsInfo
    if (total == 0 || visible.isEmpty()) return 0f
    val first = visible.first()
    val frac = if (first.size > 0) (-first.offset).coerceAtLeast(0).toFloat() / first.size else 0f
    val scrollable = (total - visible.size).coerceAtLeast(1)
    return ((first.index + frac) / scrollable).coerceIn(0f, 1f)
}

/** Progres baca 0..1 untuk `Column(verticalScroll)`. */
fun ScrollState.mvProgress(): Float = if (maxValue <= 0) 0f else (value.toFloat() / maxValue).coerceIn(0f, 1f)
