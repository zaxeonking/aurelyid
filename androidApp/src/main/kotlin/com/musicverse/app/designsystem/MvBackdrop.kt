package com.musicverse.app.designsystem

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

/**
 * Sumber blur latar untuk permukaan kaca yang MELAYANG di atas konten (dok pemutar, sheet). Halaman (isi + header)
 * direkam sekali ke [layer]; tiap permukaan kaca menggambar salinan terblur dari layer itu di belakang dirinya.
 *
 * Layer digambar lewat referensi (RenderNode), jadi ikut berubah saat halaman digulir tanpa merekam ulang.
 * Hanya jalan di Android 12+ (RenderEffect); di bawahnya permukaan kaca memakai latar nyaris pekat ([supportsBlur]).
 */
@Stable
class MvBackdrop internal constructor(
    internal val layer: GraphicsLayer,
) {
    internal var origin by mutableStateOf(Offset.Zero)
    internal var size by mutableStateOf(IntSize.Zero)
}

/** `null` di dalam sumber itu sendiri (kartu di dalam halaman tidak boleh menggambar layer yang sedang merekam dirinya). */
val LocalMvBackdrop = staticCompositionLocalOf<MvBackdrop?> { null }

/**
 * Backdrop halaman yang TIDAK pernah di-null-kan. Dipakai permukaan kaca yang hidup di jendela terpisah (Popup, Dialog,
 * menu melayang) supaya latarnya tetap diblur seperti navbar. Aman karena posisi blur dihitung dalam koordinat layar.
 */
val LocalMvPageBackdrop = staticCompositionLocalOf<MvBackdrop?> { null }

/** Gaya kaca ala navbar Mochy: tint tebal di atas latar yang diblur kuat (Mochy: 78% + blur besar). */
val GLASS_BLUR_RADIUS = 48.dp
const val GLASS_TINT_CARD = 0.78f
const val GLASS_TINT_RAISED = 0.78f

/**
 * Saklar blur kaca LANGSUNG di belakang kartu mini player DAN bilah navigasi bawah (sekarang NYALA agar bilah berefek kaca
 * seperti rekaman referensi; set false bila gulir terasa berat). Dulu dimatikan karena mahal di semua halaman: tiap frame gulir,
 * seluruh halaman direkam ulang ke [MvBackdrop.layer] lalu digambar lagi ke layer blur (RenderEffect 28 dp) di belakang
 * kartu, jadi GPU menggambar halaman dua kali + blur per frame (patah-patah di GPU menengah). Halaman Akun/Login tidak
 * kena karena di sana pemutar berupa disc (tanpa kartu kaca) / ada WebView yang melewati rekaman. Mati = kartu memakai
 * latar nyaris pekat (alpha 0,93, sama seperti Android < 12) dan halaman digambar langsung tanpa rekaman. Nyalakan
 * kembali (true) bila ingin tampilan kaca dan HP target kuat.
 */
const val LIVE_BACKDROP_BLUR = false

/**
 * Dipasang true oleh [com.musicverse.app.shell.PageTransition] selama animasi pindah halaman (buka playlist/podcast dst).
 * Selama itu halaman TIDAK direkam ulang ke layer backdrop tiap frame (rekam + blur ulang satu halaman penuh yang sedang
 * bergerak adalah beban terbesar saat buka halaman): halaman digambar langsung, kaca mini player/navbar memakai rekaman
 * terakhir, lalu rekaman lanjut begitu transisi selesai. Hanya dibaca di fase gambar, jadi tidak memicu komposisi ulang.
 */
object MvBackdropPause {
    var pageTransitioning by mutableStateOf(false)
}

val supportsBlur: Boolean get() = LIVE_BACKDROP_BLUR && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && MvPerf.blurOn

@Composable
fun rememberMvBackdrop(): MvBackdrop {
    val layer = rememberGraphicsLayer()
    return remember(layer) { MvBackdrop(layer) }
}

/** Tandai konten yang menjadi latar kaca. JANGAN taruh di induk elemen kaca (rekursi); taruh di saudaranya. */
fun Modifier.mvBackdropSource(
    backdrop: MvBackdrop,
    // false = halaman tertutup penuh (pemutar penuh terbuka): berhenti merekam, gambar langsung. Dibaca di fase gambar.
    active: () -> Boolean = { true },
): Modifier =
    this
        .onGloballyPositioned {
            backdrop.origin = it.positionOnScreen()
            backdrop.size = it.size
        }.drawWithContent {
            // Ada WebView di halaman: gambar langsung, jangan direkam ke layer (WebView jadi kosong). Blur kaca memakai
            // rekaman terakhir sampai WebView ditutup.
            // Tanpa blur kaca tidak ada yang membaca rekaman: gambar langsung (hemat satu rekaman layar penuh per frame).
            if (MvWebHost.active || MvBackdropPause.pageTransitioning || !supportsBlur || !active()) {
                drawContent()
                return@drawWithContent
            }
            backdrop.layer.record(this, layoutDirection, IntSize(size.width.toInt(), size.height.toInt())) {
                this@drawWithContent.drawContent()
            }
            drawLayer(backdrop.layer)
        }

/**
 * Menggambar salinan terblur dari [backdrop] di belakang elemen ini, terpotong mengikuti [shape]. Taruh SEBELUM
 * `.background` (tint kaca) supaya tint menutup hasil blur.
 */
@Composable
fun Modifier.mvBackdropBlur(
    backdrop: MvBackdrop,
    shape: Shape,
    radius: Dp = GLASS_BLUR_RADIUS,
): Modifier {
    val blurLayer = rememberGraphicsLayer()
    // High 4x, Light 8x (lihat MvPerf): radius dalam piksel layar tetap sama, GPU memproses 4x lebih sedikit piksel di Light.
    val downscale = MvPerf.glassDownscale
    val radiusPx = with(LocalDensity.current) { radius.toPx() } / downscale
    val effect = remember(radiusPx) { BlurEffect(radiusPx, radiusPx, TileMode.Clamp) }
    var position by remember { mutableStateOf(Offset.Zero) }
    return this
        .clip(shape)
        .onGloballyPositioned { position = it.positionOnScreen() }
        .drawBehind {
            val src = backdrop.size
            if (src.width == 0 || src.height == 0) return@drawBehind
            val delta = position - backdrop.origin
            // Layer blur hanya seukuran elemen kaca ini (mis. mini player), bukan seukuran seluruh halaman: RenderEffect blur
            // dihitung GPU per piksel layer, jadi dulu satu layar penuh diburamkan ulang di SETIAP frame gulir. Sekarang hanya
            // wilayah di belakang elemen. Isi digeser supaya bagian halaman tepat di belakang elemen yang direkam.
            // Diburamkan pada salinan kecil lalu direntangkan: piksel yang diproses GPU tiap frame jauh lebih sedikit.
            val mine = IntSize((size.width / downscale).toInt().coerceAtLeast(1), (size.height / downscale).toInt().coerceAtLeast(1))
            blurLayer.renderEffect = effect
            blurLayer.record(this, layoutDirection, mine) {
                scale(1f / downscale, Offset.Zero) {
                    translate(-delta.x, -delta.y) { drawLayer(backdrop.layer) }
                }
            }
            scale(downscale, Offset.Zero) { drawLayer(blurLayer) }
        }
}
