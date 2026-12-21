package com.musicverse.app.designsystem

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin

/**
 * Perkakas animasi bersama. Semua helper menghormati kurangi-gerakan ([MvMotion.reduce]): durasi 0 / tanpa transisi.
 * Dipakai supaya setiap perubahan keadaan (item masuk/keluar/pindah, bagian muncul/hilang, warna berganti) bergerak
 * dengan bahasa gerak yang sama (easing standar, sekitar 120–320 ms).
 */

/**
 * Item `LazyColumn`/`LazyRow`: keluar memudar dan bergeser mulus saat urutan berubah. Masuk TANPA memudar (29 Nov 2026):
 * isi halaman yang baru dibuka / baru selesai dimuat langsung tampil, tanpa efek "muncul". [fadeIn] = true hanya untuk
 * pengecualian (banner beranda).
 */
@Composable
fun LazyItemScope.mvItem(fadeIn: Boolean = false): Modifier {
    val m = MvTheme.motion
    return if (m.reduce) Modifier else {
        Modifier.animateItem(
            fadeInSpec = if (fadeIn) tween(m.ms(m.quickMs), easing = m.standard) else null,
            placementSpec = m.placement(),
            fadeOutSpec = tween(m.ms(100), easing = m.standard),
        )
    }
}

/** Seperti [mvItem] tetapi hanya perpindahan posisi (untuk baris yang sudah memakai [mvIn] supaya tidak memudar dua kali). */
@Composable
fun LazyItemScope.mvPlace(): Modifier {
    val m = MvTheme.motion
    return if (m.reduce) Modifier else Modifier.animateItem(
        fadeInSpec = null,
        placementSpec = m.placement(),
        fadeOutSpec = null,
    )
}

/** Masuk: memudar + membuka tinggi. Keluar: memudar + menutup tinggi. */
@Composable
fun mvRevealEnter(): EnterTransition {
    val m = MvTheme.motion
    if (m.reduce) return EnterTransition.None
    // Acuan Mochy: tinggi membuka dengan pegas (bisa diinterupsi), pudar masuk singkat.
    return fadeIn(tween(m.ms(180), easing = m.standard)) +
        expandVertically(spring(dampingRatio = 0.85f, stiffness = 500f))
}

@Composable
fun mvRevealExit(): ExitTransition {
    val m = MvTheme.motion
    if (m.reduce) return ExitTransition.None
    // Match the spring-driven enter path: reversing visibility mid-flight should preserve velocity
    // instead of abruptly switching to a fixed-duration shrink tween.
    return fadeOut(m.effects()) + shrinkVertically(m.spatial())
}

/** Bagian yang muncul/hilang karena kondisi: memudar sambil membuka/menutup tinggi (daftar di bawahnya ikut turun mulus). */
@Composable
fun MvReveal(
    visible: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable AnimatedVisibilityScope.() -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = mvRevealEnter(),
        exit = mvRevealExit(),
        content = content,
    )
}

/** Panel/bilah yang naik dari bawah (bilah pilihan, banner, toast): geser vertikal pendek + memudar. */
@Composable
fun MvSlideUp(
    visible: Boolean,
    modifier: Modifier = Modifier,
    fromTop: Boolean = false,
    content: @Composable AnimatedVisibilityScope.() -> Unit,
) {
    val m = MvTheme.motion
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter =
            if (m.reduce) {
                EnterTransition.None
            } else {
                fadeIn(tween(m.ms(140), easing = m.standard)) +
                    slideInVertically(spring(dampingRatio = 0.75f, stiffness = 600f)) { if (fromTop) -it else it / 2 }
            },
        exit =
            if (m.reduce) {
                ExitTransition.None
            } else {
                fadeOut(tween(m.ms(m.quickMs), easing = m.standard)) +
                    slideOutVertically(m.spatial()) { if (fromTop) -it else it / 2 }
            },
        content = content,
    )
}

/** Muncul/hilang di tempat (tanpa mengubah tata letak): untuk ikon, tombol hapus, penanda kecil. */
@Composable
fun MvFade(
    visible: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable AnimatedVisibilityScope.() -> Unit,
) {
    val m = MvTheme.motion
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = if (m.reduce) EnterTransition.None else fadeIn(tween(m.ms(m.standardMs), easing = m.standard)),
        exit = if (m.reduce) ExitTransition.None else fadeOut(tween(m.ms(m.quickMs), easing = m.standard)),
        content = content,
    )
}

/** Warna yang berganti halus (terpilih/aktif/error). 0 ms bila kurangi-gerakan. */
@Composable
fun mvAnimatedColor(
    target: Color,
    label: String = "mvColor",
): State<Color> {
    val m = MvTheme.motion
    return animateColorAsState(target, tween(m.ms(220), easing = m.standard), label = label)
}

/** Angka pecahan (alpha/skala/progres) yang berganti halus. */
@Composable
fun mvAnimatedFloat(
    target: Float,
    label: String = "mvFloat",
    durationMs: Int = 220,
): State<Float> {
    val m = MvTheme.motion
    return animateFloatAsState(target, tween(m.ms(durationMs), easing = m.standard), label = label)
}

/** Ukuran/jarak yang berganti halus. */
@Composable
fun mvAnimatedDp(
    target: Dp,
    label: String = "mvDp",
    durationMs: Int = 240,
): State<Dp> {
    val m = MvTheme.motion
    return animateDpAsState(target, tween(m.ms(durationMs), easing = m.standard), label = label)
}

private class LastValue<T> {
    var v: T? = null
}

/**
 * Nilai yang boleh `null` (toast, banner, pesan) ditampilkan dengan geser + pudar. Saat nilai kembali `null`, isi terakhir
 * tetap digambar selama animasi keluar sehingga tidak menghilang mendadak.
 */
@Composable
fun <T : Any> MvPresence(
    value: T?,
    modifier: Modifier = Modifier,
    fromTop: Boolean = false,
    content: @Composable (T) -> Unit,
) {
    val last = remember { LastValue<T>() }
    if (value != null) last.v = value
    val shown = last.v
    MvSlideUp(visible = value != null, modifier = modifier, fromTop = fromTop) {
        if (shown != null) content(shown)
    }
}

/** Pergantian isi di tempat (AnimatedContent): isi lama memudar cepat, isi baru memudar masuk + naik tipis. */
@Composable
fun mvSwap(): ContentTransform {
    val m = MvTheme.motion
    if (m.reduce) return ContentTransform(EnterTransition.None, ExitTransition.None)
    return (fadeIn(m.effects()) + slideInVertically(m.spatial()) { it / 16 }) togetherWith
        (fadeOut(m.effects()) + slideOutVertically(m.spatial()) { -it / 24 })
}

/** Seperti [MvReveal] untuk nilai yang boleh `null` (mis. teks galat): isi terakhir tetap tergambar selama animasi keluar. */
@Composable
fun <T : Any> MvRevealValue(
    value: T?,
    modifier: Modifier = Modifier,
    content: @Composable (T) -> Unit,
) {
    val last = remember { LastValue<T>() }
    if (value != null) last.v = value
    val shown = last.v
    MvReveal(visible = value != null, modifier = modifier) {
        if (shown != null) content(shown)
    }
}

/** Pertukaran ikon (putar <-> jeda, ikon ulang): ikon lama mengecil + pudar, ikon baru membesar + muncul. */
@Composable
fun mvIconSwap(): ContentTransform {
    val m = MvTheme.motion
    if (m.reduce) return ContentTransform(EnterTransition.None, ExitTransition.None)
    return (fadeIn(m.effects()) + scaleIn(m.spatial(), initialScale = 0.86f)) togetherWith
        (fadeOut(m.effects()) + scaleOut(m.effects(), targetScale = 0.86f))
}

/**
 * Memutar elemen terus-menerus selama [spinning] (ikon muat ulang/segarkan). Saat selesai, putaran yang sedang berjalan
 * DITUNTASKAN sampai posisi semula (tidak berhenti miring, tidak melompat). Mode kurangi gerak: tidak berputar sama sekali
 * (durasi 0 akan membuat perulangan tanpa jeda).
 */
@Composable
fun Modifier.mvSpin(spinning: Boolean): Modifier {
    val rotation = remember { Animatable(0f) }
    val full = MvTheme.motion.ms(900)
    LaunchedEffect(spinning, full) {
        if (full == 0) {
            rotation.snapTo(0f)
        } else if (spinning) {
            while (true) rotation.animateTo(rotation.value + 360f, tween(full, easing = LinearEasing))
        } else {
            val rest = 360f - (rotation.value % 360f)
            if (rotation.value % 360f != 0f) {
                rotation.animateTo(rotation.value + rest, tween((rest / 360f * full * 0.6f).toInt().coerceAtLeast(120), easing = FastOutSlowInEasing))
            }
            rotation.snapTo(0f)
        }
    }
    return this.graphicsLayer { rotationZ = rotation.value }
}

/**
 * Gerak khas tiap ikon saat disentuh/dipakai (dipicu lewat [mvIconFx] dengan penghitung `tick`).
 * Kurva cubic-bezier Mochy-inspired dipakai untuk akselerasi cepat dan landing lembut; semua transformasi memakai
 * graphicsLayer agar tidak memicu pengukuran ulang. Tidak ada idle loop yang menguras baterai.
 *  - [Pop]: membesar lalu kembali (putar/jeda).
 *  - [Heartbeat]: denyut ganda (suka/favorit).
 *  - [SearchScan]: lensa bergerak dan memperbesar (cari).
 *  - [Mechanical]: putaran roda gigi dengan overshoot kecil (pengaturan).
 *  - [Sequential]: denyut berurutan (menu titik tiga).
 *  - [Dock]: panah turun dan mendarat (unduh).
 *  - [LyricsWave]: gelombang vertikal (mikrofon/lirik).
 *  - [Stack]: lembar bertumpuk bergeser (playlist/antrian).
 *  - [CheckDraw]: tanda selesai mengunci ke posisi akhir.
 *  - [Wiggle]: bergoyang meredam (jam alarm berdering).
 *  - [SkipBack]/[SkipNext]: meluncur keluar ke arah tombol, memudar, lalu masuk dari sisi seberang.
 *  - [Spin]: satu putaran penuh melambat di ujung (ulang).
 *  - [Wrap]: ikon bergeser searah panahnya, keluar dari tepi, lalu masuk lagi dari tepi seberang (acak). Tidak berputar.
 *  - [Rise]/[Drop]: lompat kecil ke atas / ke bawah (chevron).
 *  - [Tilt]: berputar 180 derajat (pengaturan suara, menu).
 */
enum class MvIconFx(val ms: Int) {
    None(0), Pop(420), Wiggle(650), SkipBack(420), SkipNext(420), Spin(620), Wrap(560),
    Rise(380), Drop(380), Tilt(520), Back(340),
    Heartbeat(620), SearchScan(520), Mechanical(680), Sequential(560), Dock(620),
    LyricsWave(620), Stack(560), CheckDraw(420),
    SpreadVertical(480), SpreadHorizontal(480),
}

/**
 * Menjalankan [fx] satu kali setiap [tick] berubah (naikkan `tick` di klik). Ditulis sebagai `graphicsLayer`, jadi tidak
 * memicu tata letak ulang. Kurangi-gerakan: tidak bergerak. `tick == 0` (komposisi awal) tidak memicu apa pun.
 */
@Composable
fun Modifier.mvIconFx(
    fx: MvIconFx,
    tick: Int,
): Modifier {
    val p = remember { Animatable(0f) }
    val full = MvTheme.motion.ms(fx.ms)
    LaunchedEffect(tick, fx, full) {
        if (tick == 0 || fx == MvIconFx.None || full == 0) {
            p.snapTo(0f)
            return@LaunchedEffect
        }
        p.snapTo(0f)
        // Mochy memakai kurva bezier yang punya akselerasi dan landing lembut; hindari gerak linear yang terasa mekanis.
        p.animateTo(1f, tween(full, easing = CubicBezierEasing(0.22f, 0.68f, 0.18f, 1f)))
        p.snapTo(0f)
    }
    if (fx == MvIconFx.None) return this
    if (fx == MvIconFx.Wrap) {
        // Tanpa putaran: isi ikon digambar dua kali (satu bergeser keluar, satu menyusul dari sisi seberang) dan dipotong
        // di batas ikon, jadi panah tampak keluar di kanan lalu muncul lagi dari kiri. Hanya menggambar ulang, tanpa tata letak.
        return this.drawWithContent {
            val t = p.value
            if (t <= 0f || t >= 1f) {
                drawContent()
                return@drawWithContent
            }
            val w = size.width
            val dx = w * FastOutSlowInEasing.transform(t)
            val scope = this
            clipRect {
                translate(left = dx) { scope.drawContent() }
                translate(left = dx - w) { scope.drawContent() }
            }
        }
    }
    if (fx == MvIconFx.SpreadVertical || fx == MvIconFx.SpreadHorizontal) {
        // Titik/garis tiga: membesar sedikit sambil merenggang lalu rapat lagi. Ikon digambar per sepertiga (satu titik
        // atau garis tiap bagian), bagian pinggir digeser menjauhi tengah.
        return this.drawWithContent {
            val s = sin(PI.toFloat() * p.value.coerceIn(0f, 1f))
            val scope = this
            val vertical = fx == MvIconFx.SpreadVertical
            val gap = (if (vertical) size.height else size.width) * 0.16f * s
            scale(1f + 0.14f * s) {
                for (i in 0..2) {
                    val shift = (i - 1) * gap
                    translate(left = if (vertical) 0f else shift, top = if (vertical) shift else 0f) {
                        clipRect(
                            left = if (vertical) 0f else size.width * i / 3f,
                            top = if (vertical) size.height * i / 3f else 0f,
                            right = if (vertical) size.width else size.width * (i + 1) / 3f,
                            bottom = if (vertical) size.height * (i + 1) / 3f else size.height,
                        ) { scope.drawContent() }
                    }
                }
            }
        }
    }
    return this.graphicsLayer {
        val t = p.value
        if (t <= 0f || t >= 1f) return@graphicsLayer
        val pi = PI.toFloat()
        val easeOut = 1f - (1f - t).pow(3)
        val settle = sin(pi * t)
        when (fx) {
            MvIconFx.Pop -> {
                val s = 1f + 0.32f * sin(pi * t)
                scaleX = s
                scaleY = s
            }
            MvIconFx.Wiggle -> {
                rotationZ = 16f * sin(t * 4f * pi) * (1f - t)
                val s = 1f + 0.1f * sin(pi * t)
                scaleX = s
                scaleY = s
            }
            MvIconFx.SkipBack, MvIconFx.SkipNext -> {
                val dir = if (fx == MvIconFx.SkipNext) 1f else -1f
                val reach = 12f * density
                if (t < 0.5f) {
                    val u = t * 2f
                    translationX = dir * reach * u * u
                    alpha = 1f - u
                } else {
                    val u = (t - 0.5f) * 2f
                    translationX = -dir * reach * (1f - u).pow(2)
                    alpha = u
                }
            }
            MvIconFx.Spin -> {
                rotationZ = 360f * easeOut
                val s = 1f + 0.12f * sin(pi * t)
                scaleX = s
                scaleY = s
            }
            MvIconFx.Wrap -> Unit
            MvIconFx.Rise -> translationY = -6f * density * sin(pi * t)
            MvIconFx.Drop -> translationY = 6f * density * sin(pi * t)
            MvIconFx.Tilt -> rotationZ = 180f * easeOut
            MvIconFx.Back -> {
                translationX = -8f * density * settle
                scaleX = 1f - 0.035f * settle
            }
            MvIconFx.Heartbeat -> {
                // Dua denyut pendek, jeda, lalu kembali stabil.
                val pulse = when {
                    t < 0.28f -> sin((t / 0.28f) * pi)
                    t in 0.28f..0.48f -> 0f
                    t < 0.72f -> sin(((t - 0.48f) / 0.24f) * pi) * 0.62f
                    else -> 0f
                }
                scaleX = 1f + 0.22f * pulse
                scaleY = 1f + 0.22f * pulse
                rotationZ = -4f * pulse
            }
            MvIconFx.SearchScan -> {
                val scan = sin(pi * t)
                translationX = 5f * density * scan
                scaleX = 1f + 0.12f * scan
                scaleY = 1f + 0.12f * scan
            }
            MvIconFx.Mechanical -> {
                // Putaran berangkat cepat, overshoot kecil, lalu mengunci seperti roda gigi.
                val angle = 110f * easeOut + 9f * sin(5f * pi * t) * (1f - t)
                rotationZ = angle
                scaleX = 1f + 0.035f * settle
                scaleY = 1f + 0.035f * settle
            }
            MvIconFx.Sequential -> {
                // Efek bertahap pada satu glyph: tiga ketukan skala dengan jeda yang terasa berurutan.
                val local = (t * 3f) % 1f
                val pulse = if (t >= 1f) 0f else sin(pi * local).coerceAtLeast(0f) * 0.9f
                scaleX = 1f + 0.12f * pulse
                scaleY = 1f + 0.12f * pulse
                translationY = -2f * density * pulse
            }
            MvIconFx.Dock -> {
                val drop = if (t < 0.62f) t / 0.62f else (1f - t) / 0.38f
                translationY = 7f * density * drop.coerceIn(0f, 1f)
                scaleY = 1f - 0.08f * sin(pi * t)
                scaleX = 1f + 0.045f * sin(pi * t)
            }
            MvIconFx.LyricsWave -> {
                val wave = sin(3f * pi * t) * (1f - t)
                scaleY = 1f + 0.22f * wave
                scaleX = 1f - 0.06f * wave
                translationY = -3f * density * wave
            }
            MvIconFx.Stack -> {
                translationX = 4f * density * settle
                translationY = -3f * density * settle
                rotationZ = 5f * settle
                scaleX = 1f + 0.08f * settle
                scaleY = 1f + 0.08f * settle
            }
            MvIconFx.CheckDraw -> {
                val draw = (t / 0.72f).coerceIn(0f, 1f)
                scaleX = 0.88f + 0.12f * draw
                scaleY = 0.88f + 0.12f * draw
                rotationZ = -7f * (1f - draw) * (1f - t)
            }
            MvIconFx.SpreadVertical, MvIconFx.SpreadHorizontal -> Unit
            MvIconFx.None -> Unit
        }
    }
}

/**
 * Gerak bawaan menurut nama ikon, supaya SEMUA tombol ikon di aplikasi hidup tanpa diatur satu per satu. Tombol yang ingin
 * gerak lain cukup mengisi parameter `fx` sendiri. Ikon tak dikenal = [MvIconFx.Pop].
 */
fun mvAutoFx(icon: androidx.compose.ui.graphics.vector.ImageVector): MvIconFx {
    val n = icon.name.lowercase()
    return when {
        "shuffle" in n || "arrowrightleft" in n -> MvIconFx.Wrap
        "repeat" in n || "refresh" in n || "rotate" in n -> MvIconFx.Spin
        "heart" in n || "favorite" in n || "like" in n -> MvIconFx.Heartbeat
        "search" in n || "zoom" in n -> MvIconFx.SearchScan
        "settings" in n || "sliders" in n || "equalizer" in n || "gear" in n -> MvIconFx.Mechanical
        "morevertical" in n || n == "menu" -> MvIconFx.SpreadVertical
        "morehorizontal" in n || "ellipsis" in n -> MvIconFx.SpreadHorizontal
        "download" in n || "save" in n || "arrowdown" in n -> MvIconFx.Dock
        "mic" in n || "lyrics" in n || "wave" in n -> MvIconFx.LyricsWave
        "playlist" in n || "listmusic" in n || "queue" in n || "layers" in n -> MvIconFx.Stack
        "check" in n || "done" in n || "success" in n -> MvIconFx.CheckDraw
        "skipback" in n -> MvIconFx.SkipBack
        "skipnext" in n -> MvIconFx.SkipNext
        "arrowleft" in n || "chevronleft" in n -> MvIconFx.Back
        "chevrondown" in n -> MvIconFx.Drop
        "arrowup" in n || "chevronup" in n || "grip" in n -> MvIconFx.Rise
        "trash" in n || "alarm" in n || "timer" in n || "ban" in n || "pencil" in n -> MvIconFx.Wiggle
        "plus" in n || n == "close" || n == "x" -> MvIconFx.Tilt
        else -> MvIconFx.Pop
    }
}
