package com.musicverse.app.designsystem

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/**
 * Keluarga huruf. K2: dua keluarga dipertahankan (Bricolage Grotesque = judul, DM Sans = isi), diunduh saat jalan.
 * Pengunduhan BELUM dipasang di irisan 19.1-19.3 (butuh dependensi + keputusan cadangan offline); sampai itu
 * [System] dipakai, sama dengan perilaku legacy tanpa jaringan (03 §13.7). Ganti lewat parameter `fonts` di [MvTheme].
 */
@Immutable
class MvFontFamilies(val display: FontFamily, val body: FontFamily) {
    companion object {
        val System = MvFontFamilies(display = FontFamily.SansSerif, body = FontFamily.SansSerif)
    }
}

/** Bentuk menurut pedoman legacy (03 §4): kontrol = penuh, kartu = lg, thumbnail/baris = md, sheet = 2xl atas. */
@Immutable
class MvShapes(factor: Float) {
    /** `full` tidak ikut pengali radius. */
    val control: Shape = CircleShape
    val surface: Shape = RoundedCornerShape((8 * factor).dp)
    val thumb: Shape = RoundedCornerShape((6 * factor).dp)
    val row: Shape = thumb
    val rowLarge: Shape = RoundedCornerShape((12 * factor).dp)
    val card: Shape = RoundedCornerShape((24 * factor).dp)
    val sheet: Shape = RoundedCornerShape(topStart = (16 * factor).dp, topEnd = (16 * factor).dp)
    val sheetRadius: Dp = (16 * factor).dp

    /** Bentuk "daun" legacy (mis. `1.5rem 0.6rem 1.5rem 0.6rem`): nilai tetap, tidak ikut pengali [**D19-4**]. */
    fun leaf(large: Dp, small: Dp): Shape =
        RoundedCornerShape(topStart = large, topEnd = small, bottomEnd = large, bottomStart = small)
}

/** Ukuran tetap. [touch] sudah memperhitungkan skala UI (D19-2). */
@Immutable
class MvDims(val touch: Dp) {
    val gutter: Dp = 16.dp
    val chipHeight: Dp = 40.dp
    val buttonHeightLarge: Dp = 48.dp
    val coverRow: Dp = 48.dp
    val iconSmall: Dp = 16.dp
    val icon: Dp = 20.dp
    val iconLarge: Dp = 24.dp
    val roundActionPrimary: Dp = 56.dp
}

/** Easing dan durasi (03 §6.1). [ms] = 0 bila kurangi-gerakan aktif. */
@Immutable
class MvMotion(val reduce: Boolean) {
    // Motion language: quick feedback, standard UI state, and larger surface transitions.
    // Keep easing monotonic: no overshoot on ordinary navigation or layout changes.
    val standard = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val hero = CubicBezierEasing(0.22f, 0.68f, 0f, 1f)
    val spring = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val sheet = CubicBezierEasing(0.18f, 0.72f, 0f, 1f)

    val quickMs = 120
    val standardMs = 190
    val emphasizedMs = 250
    val surfaceMs = 320

    fun ms(base: Int): Int = if (reduce) 0 else base

    /**
     * Pegas ala Material 3 Expressive (dipakai Metrolist). Beda dengan tween: bisa diinterupsi di tengah jalan dan
     * melanjutkan dari kecepatan terakhir, jadi tidak patah saat ketukan/back datang bertubi-tubi.
     * [spatial] = gerak/ukuran/posisi (hampir tanpa pantulan); [effects] = alfa/warna (kaku, tanpa pantulan).
     * Pemanggil tetap menangani mode kurangi-gerakan ([reduce]).
     */
    // Calibrated closer to Mochy's Morph spring: less abrupt than the old 0.8/550 profile,
    // with a longer, controlled settle that remains interruptible when the target changes mid-flight.
    fun <T> spatial(): SpringSpec<T> = spring(dampingRatio = 0.88f, stiffness = 300f)

    // Opacity/colour should settle without bounce, but 1600 stiffness made short transitions feel
    // almost instantaneous and visually disconnected from the spatial movement.
    fun <T> effects(): SpringSpec<T> = spring(dampingRatio = 1f, stiffness = 480f)

    /**
     * Varian CEPAT untuk transisi navigasi halaman (padanan `fastSpatialSpec` / `fastEffectsSpec` yang dipakai
     * `NavigationMotion` Metrolist). Nilai M3 standard ditulis dari ingatan (0.9 / 1400 dan 1.0 / 3800), belum
     * dicocokkan dengan sumber; sesuaikan di perangkat. Dipakai [PageTransition] saja; gerak lain tetap
     * [spatial] / [effects].
     */
    fun <T> spatialFast(): SpringSpec<T> = spring(dampingRatio = 0.9f, stiffness = 1400f)

    fun <T> effectsFast(): SpringSpec<T> = spring(dampingRatio = 1f, stiffness = 3800f)

    /**
     * Perpindahan posisi item `LazyColumn`/`LazyRow` (`animateItem`), padanan `defaultSpatialSpec` yang dipakai
     * Metrolist di `animateItem`. Pegas (bisa diinterupsi, kecepatan terbawa), bukan tween. Ambang tampak 1 px
     * supaya pegas berhenti tepat waktu.
     */
    fun placement(): SpringSpec<IntOffset> =
        spring(dampingRatio = 0.9f, stiffness = 700f, visibilityThreshold = IntOffset.VisibilityThreshold)
}

/** Gaya teks bernama (03 §3, §9). Ukuran dari katalog legacy; `rem` dibaca 16 sp. */
@Immutable
class MvType(fonts: MvFontFamilies) {
    private val d = fonts.display
    private val b = fonts.body

    val pageTitle =
        TextStyle(fontFamily = d, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.025).em, lineHeight = 36.sp)
    /** Judul halaman Pengaturan (legacy `text-3xl font-extrabold` tanpa `font-display`): DM Sans, bobot 800 jatuh ke 600. */
    val settingsTitle = TextStyle(fontFamily = b, fontSize = 30.sp, fontWeight = FontWeight.SemiBold, lineHeight = 36.sp)
    val homeSection =
        TextStyle(
            fontFamily = d,
            fontSize = 25.6.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = (-0.03).em,
            lineHeight = 1.05.em,
        )
    val sectionTitle =
        TextStyle(fontFamily = d, fontSize = 20.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.025).em, lineHeight = 28.sp)
    val emptyTitle = TextStyle(fontFamily = d, fontSize = 18.sp, fontWeight = FontWeight.Bold, lineHeight = 28.sp)
    val cardTitle = TextStyle(fontFamily = d, fontSize = 15.2.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.025).em)
    val rank = TextStyle(fontFamily = d, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
    val rowTitleHome = TextStyle(fontFamily = d, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.025).em, lineHeight = 24.sp)
    val rowTitle = TextStyle(fontFamily = b, fontSize = 16.sp, fontWeight = FontWeight.Medium, lineHeight = 24.sp)
    val body = TextStyle(fontFamily = b, fontSize = 14.sp, fontWeight = FontWeight.Normal, lineHeight = 20.sp)
    /** `text-base` normal (16/24): ringkasan di bawah judul halaman Unduhan. */
    val bodyLarge = TextStyle(fontFamily = b, fontSize = 16.sp, fontWeight = FontWeight.Normal, lineHeight = 24.sp)
    val bodyMedium = TextStyle(fontFamily = b, fontSize = 14.sp, fontWeight = FontWeight.Medium, lineHeight = 20.sp)
    val button = TextStyle(fontFamily = b, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, lineHeight = 20.sp)
    val buttonLarge = TextStyle(fontFamily = b, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, lineHeight = 24.sp)
    val caption = TextStyle(fontFamily = b, fontSize = 12.sp, fontWeight = FontWeight.Normal, lineHeight = 16.sp)
    /** `text-[11px]` normal, `leading-snug` (catatan/kredit lirik). */
    val micro = TextStyle(fontFamily = b, fontSize = 11.sp, fontWeight = FontWeight.Normal, lineHeight = 15.sp)
    val label = TextStyle(fontFamily = b, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    val tabular = TextStyle(fontFamily = b, fontSize = 14.sp, fontFeatureSettings = "tnum", lineHeight = 20.sp)
}
