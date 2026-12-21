package com.musicverse.app.designsystem

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.RememberObserver
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp

/*
 * Transisi kontainer ala Mochy (`ContainerTransform.kt`): halaman TUMBUH dari kartu yang diketuk, dan menyusut kembali
 * ke kartu itu saat Kembali. Bedanya dengan Mochy: MusicVerse tidak memakai NavHost, jadi "layar tempat kartu berada"
 * dikenali lewat kunci halaman ([LocalMvPageKey]) yang diberikan `PageTransition`, bukan id entri tumpukan.
 *
 * Dua sisi memakai kunci yang sama (mis. `playlist-<id>`):
 *  - [mvContainerSource]: sampul/kartu di halaman asal.
 *  - [mvContainerTarget]: akar halaman yang dibuka.
 */

/** Pegas lembut saat halaman tumbuh dari kartu (~0,6 dtk), bisa diinterupsi. Angka sama dengan Mochy. */
internal const val MvContainerOpenDamping = 0.88f
internal const val MvContainerOpenStiffness = 150f

/** Jalan kembali: tween panjang tetap (bukan pegas) supaya awalnya landai dan geser-kembali mengikuti jari. */
internal const val MvContainerCloseMillis = 560
internal val MvContainerCloseEasing = CubicBezierEasing(0.4f, 0f, 0.1f, 1f)

@OptIn(ExperimentalSharedTransitionApi::class)
internal val LocalMvSharedTransitionScope = compositionLocalOf<SharedTransitionScope?> { null }

/** Lingkup animasi halaman (isi `AnimatedContent`) tempat composable ini berada. */
internal val LocalMvPageScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

/** Kunci halaman tempat composable ini berada. Kartu hanya berpasangan dengan halaman dalam lingkup kuncinya. */
internal val LocalMvPageKey = compositionLocalOf<String?> { null }

/** Kunci halaman yang baru ditinggalkan saat halaman ini dibuka (halaman asal), `null` bila tak ada. */
internal val LocalMvPageFrom = compositionLocalOf<String?> { null }

/** Dipakai `PageTransition` untuk membuka lingkup bagi semua kartu/halaman di dalam satu halaman. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun MvPageScopeProvider(
    shared: SharedTransitionScope,
    page: AnimatedVisibilityScope,
    pageKey: String,
    from: String?,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(
        LocalMvSharedTransitionScope provides shared,
        LocalMvPageScope provides page,
        LocalMvPageKey provides pageKey,
        LocalMvPageFrom provides from,
        content = content,
    )
}

/** Kunci kartu terlingkup halaman: kartu Beranda dan Pustaka untuk playlist yang sama tak pernah saling morph saat ganti tab. */
internal fun mvContainerScope(
    key: String,
    page: String?,
): String = "$key@${page.orEmpty()}"

/** Ukuran dan radius tiap kartu yang pernah ditekan + status kartu yang sedang tampil, hanya disentuh di main thread. */
internal object MvContainerRegistry {
    class Source(val width: Float, val height: Float, val radius: Dp)

    /** Terakhir diketahui, TIDAK dihapus saat kartu hilang: klip jalan-kembali masih butuh ukuran kartu yang belum tersusun ulang. */
    val sizes = HashMap<String, Source>()

    /** Kartu yang sedang tersusun untuk tiap kunci terlingkup, urut kemunculan. */
    val owners = HashMap<String, MutableList<MvTransformOwner>>()

    /** Kartu yang dipilih jari untuk satu kunci (bila ada beberapa kartu untuk playlist yang sama). */
    val claimed = mutableStateMapOf<String, MvTransformOwner>()

    /** Kunci terlingkup yang punya halaman target AKTIF dan sudah berpasangan dengan kartu. */
    val matchedTargets = HashSet<String>()

    /** Ukuran halaman terbuka (area halaman penuh), kedua sisi morph memotong ke garis luar yang sama. */
    var targetWidth = 0f
    var targetHeight = 0f

    /** Apakah ada kartu untuk [scoped] yang sedang tampil sekarang. */
    fun hasSource(scoped: String): Boolean = owners[scoped]?.isNotEmpty() == true

    /** Apakah halaman target untuk [scoped] sedang terbuka dan berpasangan dengan kartu. */
    fun targetMatched(scoped: String): Boolean = scoped in matchedTargets
}

/**
 * Satu kartu per kunci boleh membawa morph, dan harus kartu yang diketuk: tanpa ini halaman tumbuh dari kartu salah.
 * Kartu pertama yang muncul jadi bawaan; sentuhan pada kartu lain memindahkan morph ke sana.
 */
internal class MvTransformOwner(private val scoped: String) : RememberObserver {
    private val owners = MvContainerRegistry.owners.getOrPut(scoped) { mutableListOf() }.also { it += this }

    /** Dibaca saat komposisi, jadi klaim baru memindahkan morph ke kartu ini. */
    val isPrimary: Boolean
        get() {
            val picked = MvContainerRegistry.claimed[scoped]
            return if (picked != null && picked in owners) picked === this else owners.first() === this
        }

    fun claim() {
        if (owners.size > 1 && MvContainerRegistry.claimed[scoped] !== this) MvContainerRegistry.claimed[scoped] = this
    }

    override fun onRemembered() = Unit

    override fun onForgotten() = release()

    override fun onAbandoned() = release()

    private fun release() {
        val wasPrimary = isPrimary
        owners.remove(this)
        when {
            owners.isEmpty() -> {
                MvContainerRegistry.owners.remove(scoped)
                MvContainerRegistry.claimed.remove(scoped)
            }
            // Kartu yang dipakai pergi (mis. tergulir keluar): kartu lain yang masih tampil mengambil alih, bukan tak ada.
            wasPrimary -> MvContainerRegistry.claimed[scoped] = owners.first()
        }
    }
}

/**
 * Sudut dihitung dari batas hidup (bukan jam animasi sendiri) supaya tak pernah menyimpang dari pegas ukuran.
 * Ujung akhirnya 0: area halaman persegi (di bawah header, di atas bilah nav), bukan layar penuh bersudut.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
private class MvMorphClip(
    private val scoped: String,
    private val startRadius: Dp,
) : SharedTransitionScope.OverlayClip {
    private val path = Path()

    override fun getClipPath(
        sharedContentState: SharedTransitionScope.SharedContentState,
        bounds: Rect,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Path {
        val src = MvContainerRegistry.sizes[scoped]
        val fromW = src?.width
        val fromH = src?.height
        val dw = if (fromW != null) MvContainerRegistry.targetWidth - fromW else 0f
        val dh = if (fromH != null) MvContainerRegistry.targetHeight - fromH else 0f
        // Sumbu yang menempuh jarak lebih jauh: kartu selebar layar (selisih lebar kecil, tinggi besar) tetap membulat mulus.
        val t =
            when {
                dh > dw && dh > 1f && fromH != null -> ((bounds.height - fromH) / dh).coerceIn(0f, 1f)
                dw > 1f && fromW != null -> ((bounds.width - fromW) / dw).coerceIn(0f, 1f)
                else -> 1f
            }
        val start = with(density) { (src?.radius ?: startRadius).toPx() }
        path.rewind()
        path.addRoundRect(RoundRect(bounds, CornerRadius(lerp(start, 0f, t))))
        return path
    }
}

// Kedua sisi menganimasikan batasnya sendiri, jadi harus memilih spesifikasi yang sama: mengecil berarti menutup.
@OptIn(ExperimentalSharedTransitionApi::class)
private val MvBoundsTransform =
    BoundsTransform { initial, target ->
        if (target.width < initial.width || target.height < initial.height) {
            tween(MvContainerCloseMillis, easing = MvContainerCloseEasing)
        } else {
            spring(
                dampingRatio = MvContainerOpenDamping,
                stiffness = MvContainerOpenStiffness,
                visibilityThreshold = Rect.VisibilityThreshold,
            )
        }
    }

/**
 * Sisi yang diketuk: sampul/kartu yang dibuka jadi halaman. [key] sama dengan yang dipakai [mvContainerTarget]
 * (mis. `playlist-<id>`). `null` atau di luar `PageTransition` = tanpa efek.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.mvContainerSource(
    key: String?,
    cornerRadius: Dp = 6.dp,
): Modifier {
    if (key == null) return this
    val sharedScope = LocalMvSharedTransitionScope.current ?: return this
    val visibilityScope = LocalMvPageScope.current ?: return this
    val scoped = mvContainerScope(key, LocalMvPageKey.current)
    val owner = remember(scoped) { MvTransformOwner(scoped) }
    val clip = remember(scoped, cornerRadius) { MvMorphClip(scoped, cornerRadius) }

    return with(sharedScope) {
        val placed =
            this@mvContainerSource
                .onPlaced {
                    MvContainerRegistry.sizes[scoped] =
                        MvContainerRegistry.Source(it.size.width.toFloat(), it.size.height.toFloat(), cornerRadius)
                }
                // Jari turun di kartu ini = kartu inilah asal halaman (penting bila playlist sama tampil di beberapa tempat).
                .pointerInput(owner) {
                    awaitPointerEventScope {
                        while (true) {
                            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                            owner.claim()
                        }
                    }
                }
        if (!owner.isPrimary) {
            placed
        } else {
            placed.sharedBounds(
                sharedContentState = rememberSharedContentState(scoped),
                animatedVisibilityScope = visibilityScope,
                // Halaman terbuka digambar di atas kartu, jadi kartu cukup hilang di bawahnya saat keluar dan masuk lagi di bawahnya.
                enter = fadeIn(tween(220, delayMillis = 100)),
                exit = fadeOut(tween(220, delayMillis = 40)),
                boundsTransform = MvBoundsTransform,
                resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(ContentScale.FillWidth, Alignment.TopCenter),
                clipInOverlayDuringTransition = clip,
            )
        }
    }
}

/**
 * Sisi yang dibuka: akar halaman yang tumbuh dari kartu. Hanya berpasangan bila saat halaman ini muncul ada kartu
 * dengan [key] yang sama di halaman asalnya; bila tidak, modifier ini tak melakukan apa-apa dan `PageTransition`
 * memakai geser + pudar biasa.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.mvContainerTarget(
    key: String?,
    sourceCornerRadius: Dp = 6.dp,
): Modifier {
    if (key == null) return this
    val sharedScope = LocalMvSharedTransitionScope.current ?: return this
    val visibilityScope = LocalMvPageScope.current ?: return this
    val scoped = mvContainerScope(key, LocalMvPageFrom.current)
    // Diputuskan sekali saat halaman muncul: kartu asal masih tersusun karena halaman lama baru keluar.
    val paired = remember(scoped) { MvContainerRegistry.hasSource(scoped) }
    if (!paired) return this
    DisposableEffect(scoped) {
        MvContainerRegistry.matchedTargets += scoped
        onDispose { MvContainerRegistry.matchedTargets -= scoped }
    }
    val clip = remember(scoped, sourceCornerRadius) { MvMorphClip(scoped, sourceCornerRadius) }

    return with(sharedScope) {
        this@mvContainerTarget
            .onSizeChanged {
                MvContainerRegistry.targetWidth = it.width.toFloat()
                MvContainerRegistry.targetHeight = it.height.toFloat()
            }.sharedBounds(
                sharedContentState = rememberSharedContentState(scoped),
                animatedVisibilityScope = visibilityScope,
                // Jalan kembali: tetap pekat di awal penyusutan supaya tak menghantui di atas halaman asal, hilang ~320 ms
                // saat kartu hampir sampai dan sampulnya sendiri mengambil alih.
                enter = fadeIn(tween(280)),
                exit = fadeOut(tween(200, delayMillis = 120)),
                boundsTransform = MvBoundsTransform,
                resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(ContentScale.FillWidth, Alignment.TopCenter),
                zIndexInOverlay = 1f,
                clipInOverlayDuringTransition = clip,
            )
    }
}
