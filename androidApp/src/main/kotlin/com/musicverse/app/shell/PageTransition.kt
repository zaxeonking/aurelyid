package com.musicverse.app.shell

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.unit.IntOffset
import com.musicverse.app.designsystem.LocalMvEntranceAnimations
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import com.musicverse.app.designsystem.MvBackdropPause
import com.musicverse.app.designsystem.MvContainerCloseEasing
import com.musicverse.app.designsystem.MvContainerCloseMillis
import com.musicverse.app.designsystem.MvContainerOpenDamping
import com.musicverse.app.designsystem.MvContainerOpenStiffness
import com.musicverse.app.designsystem.MvContainerRegistry
import com.musicverse.app.designsystem.MvPageScopeProvider
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvBlockInput
import com.musicverse.app.designsystem.mvContainerScope
import com.musicverse.app.designsystem.mvContainerTarget
import com.musicverse.shared.navigation.AppRoute
import com.musicverse.shared.navigation.path
import com.musicverse.shared.navigation.tabOf

/** Hanya jalur (tanpa `?view=`) yang menentukan pergantian halaman, seperti legacy (`pathname`). */
internal fun pageKey(route: AppRoute): String = route.path.substringBefore('?')

/** Empat tab utama (Beranda, Jelajah, Pustaka, Unduhan). Halaman dalam (Pengaturan, detail playlist, dst.) bukan. */
private fun isMainTab(route: AppRoute): Boolean =
    route == AppRoute.Home || route is AppRoute.Search || route == AppRoute.Library || route == AppRoute.Downloads

/**
 * Kunci sampul yang dipakai halaman ini untuk tumbuh dari kartu (cocok dengan `mvContainerSource` di kartu asal),
 * atau `null` bila halaman ini bukan halaman yang dibuka dari sampul. Sama dengan `coverTransitionKey` di Mochy.
 */
internal fun coverKeyOf(route: AppRoute): String? =
    when (route) {
        is AppRoute.MyPlaylist -> "playlist-${route.id}"
        // Baris menu Pengaturan tumbuh menjadi halamannya.
        is AppRoute.Settings -> route.section?.let { "settings-${it.key}" }
        else -> null
    }

/**
 * `false` = pindah antar empat tab utama LANGSUNG seperti sebelumnya (halaman lama + baru tak tersusun bersamaan,
 * lebih ringan). `true` = geser + pudar ala Mochy. Halaman dalam dan transisi kartu tidak terpengaruh.
 */
private const val ANIMATE_TAB_SWITCH = true

// Satu bahasa gerak untuk SEMUA halaman, disalin dari Mochy (`MochyMotion.NavSlide` / `NavFade`): geser 1/8 lebar layar +
// pudar, tanpa skala. Pegas geser (0,92 / 420) dan pegas pudar (1 / 480) dibuat serasi supaya geser dan buram tak pernah
// berselisih. Arah mengikuti urutan tab (kanan = maju), dan Kembali kebalikannya, sama seperti NavHost Mochy.
private val NavSlide: SpringSpec<IntOffset> =
    spring(dampingRatio = 0.92f, stiffness = 420f, visibilityThreshold = IntOffset.VisibilityThreshold)
private val NavFade: SpringSpec<Float> = spring(dampingRatio = 1f, stiffness = 480f)

// Halaman asal mundur dan meredup selagi kartu tumbuh (jam yang sama dengan pegas buka), dan maju kembali dengan jam tutup.
private val RecedeSpring: SpringSpec<Float> =
    spring(dampingRatio = MvContainerOpenDamping, stiffness = MvContainerOpenStiffness, visibilityThreshold = 0.001f)
private val ReturnEase: TweenSpec<Float> = tween(MvContainerCloseMillis, easing = MvContainerCloseEasing)

/** Satu halaman yang tampil: rute, kedalaman tumpukan (untuk tahu maju/mundur), dan halaman asal ([from]). */
private data class PageEntry(
    val route: AppRoute,
    val depth: Int,
    val from: String?,
)

/** Mengingat halaman sebelumnya supaya halaman baru tahu dari mana ia dibuka. Tetap sama selama kunci halaman tak berubah. */
private class PageTracker(initial: String) {
    private var cur = initial
    private var curFrom: String? = null

    fun next(route: AppRoute, depth: Int): PageEntry {
        val key = pageKey(route)
        if (key != cur) {
            curFrom = cur
            cur = key
        }
        return PageEntry(route, depth, curFrom)
    }
}

/** Tab utama dibandingkan lewat urutan tab; selain itu tumpukan yang lebih dangkal berarti Kembali. */
private fun isForward(from: PageEntry, to: PageEntry): Boolean {
    val ft = tabOf(from.route)
    val tt = tabOf(to.route)
    if (isMainTab(from.route) && isMainTab(to.route) && ft != null && tt != null) return tt.ordinal >= ft.ordinal
    return to.depth >= from.depth
}

private fun instant(): ContentTransform = EnterTransition.None togetherWith ExitTransition.None

private fun AnimatedContentTransitionScope<PageEntry>.pageSpec(): ContentTransform {
    val from = initialState
    val to = targetState
    val forward = isForward(from, to)
    val opensFromCard =
        forward && coverKeyOf(to.route)?.let { MvContainerRegistry.hasSource(mvContainerScope(it, pageKey(from.route))) } == true
    val closesToCard =
        !forward && coverKeyOf(from.route)?.let { MvContainerRegistry.targetMatched(mvContainerScope(it, pageKey(to.route))) } == true
    val transition: ContentTransform =
        when {
            // Halaman tumbuh dari kartu: halamannya sendiri digambar oleh morph, halaman asal mundur dan meredup.
            opensFromCard ->
                EnterTransition.None togetherWith (scaleOut(RecedeSpring, targetScale = 0.92f) + fadeOut(RecedeSpring, targetAlpha = 0.45f))
            // Kembali: halaman menyusut ke kartunya, halaman asal maju kembali dengan jam yang sama.
            closesToCard ->
                (scaleIn(ReturnEase, initialScale = 0.92f) + fadeIn(ReturnEase, initialAlpha = 0.45f)) togetherWith ExitTransition.None
            !ANIMATE_TAB_SWITCH && isMainTab(from.route) && isMainTab(to.route) -> instant()
            // Tab maupun halaman dalam: geser 1/8 layar + pudar, persis NavHost Mochy.
            else ->
                (slideInHorizontally(NavSlide) { if (forward) it / 8 else -it / 8 } + fadeIn(NavFade)) togetherWith
                    (slideOutHorizontally(NavSlide) { if (forward) -it / 8 else it / 8 } + fadeOut(NavFade))
        }
    return transition.using(SizeTransform(clip = false) { _, _ -> snap() })
}

/**
 * Konten halaman. Transisi ala Mochy:
 *  - Halaman yang dibuka dari sampul kartu (detail playlist): TUMBUH dari kartu itu, lalu menyusut kembali saat Kembali
 *    (`mvContainerSource` di kartu + `mvContainerTarget` di sini). Halaman asal mundur ke 0,92 dan meredup.
 *  - Semua perpindahan lain (tab, halaman detail, pencarian, pustaka, pengaturan, dll.): geser pendek + skala halus + pudar,
 *    dengan arah maju/mundur yang konsisten. Efek ini juga dipakai saat menutup halaman.
 *  - Mode kurangi-gerakan: langsung, tanpa animasi.
 *
 * Animasi masuk per item (`mvIn`) tetap dimatikan (lihat `docs/catatan/CATATAN-hapus-animasi-muncul-halaman.md`).
 * Kunci halaman ([pageKey]) menentukan kapan konten diganti (`/search?view=` tetap halaman yang sama).
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun PageTransition(
    route: AppRoute,
    depth: Int,
    padding: PaddingValues,
    content: @Composable (AppRoute, PaddingValues) -> Unit,
    modifier: Modifier = Modifier,
    /** Modifier per halaman (jarak bilah status), ikut halamannya selama transisi. */
    pageModifier: @Composable (AppRoute) -> Modifier = { Modifier },
) {
    val reduce = MvTheme.motion.reduce
    val bg = MvTheme.colors.bg
    val tracker = remember { PageTracker(pageKey(route)) }
    val entry = remember(route, depth) { tracker.next(route, depth) }
    val visited = remember { mutableSetOf<String>() }
    // Lapisan overlay morph dipotong di batas area halaman (modifier dari pemanggil), tumbuh sampai penuh area halaman.
    SharedTransitionLayout(modifier) {
        val shared = this
        AnimatedContent(
            targetState = entry,
            modifier = Modifier.fillMaxSize(),
            contentKey = { pageKey(it.route) },
            transitionSpec = { if (reduce) instant().using(SizeTransform(clip = false) { _, _ -> snap() }) else pageSpec() },
            label = "page",
        ) { target ->
            val page = pageKey(target.route)
            val coverKey = coverKeyOf(target.route)
            // Animasi muncul hanya pada kunjungan pertama, supaya kembali / pindah tab tidak mengulang.
            val firstVisit = remember { visited.add(page) }
            // Jeda rekaman backdrop kaca selama transisi halaman berjalan (lihat MvBackdropPause).
            val transitionRunning = transition.isRunning
            LaunchedEffect(transitionRunning) { MvBackdropPause.pageTransitioning = transitionRunning }
            DisposableEffect(Unit) { onDispose { MvBackdropPause.pageTransitioning = false } }
            MvPageScopeProvider(shared = shared, page = this, pageKey = page, from = target.from) {
                CompositionLocalProvider(
                    LocalMvEntranceAnimations provides firstVisit,
                ) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .mvBlockInput(page != pageKey(route))
                            .mvContainerTarget(coverKey)
                            // Selama morph halaman harus pekat (kartu tumbuh jadi halaman); di luar morph biarkan transparan
                            // supaya latar shell (cahaya tema) tetap terlihat.
                            .drawBehind { if (shared.isTransitionActive && coverKey != null) drawRect(bg) }
                            .then(pageModifier(target.route)),
                    ) { content(target.route, padding) }
                }
            }
        }
    }
}
