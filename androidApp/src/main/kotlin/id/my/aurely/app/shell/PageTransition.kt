// Portions ported from Mochy Music (GPL-3.0).
package id.my.aurely.app.shell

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
import id.my.aurely.app.designsystem.LocalMvEntranceAnimations
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import id.my.aurely.app.designsystem.MvBackdropPause
import id.my.aurely.app.designsystem.MvContainerCloseEasing
import id.my.aurely.app.designsystem.MvContainerCloseMillis
import id.my.aurely.app.designsystem.MvContainerOpenDamping
import id.my.aurely.app.designsystem.MvContainerOpenStiffness
import id.my.aurely.app.designsystem.MvContainerRegistry
import id.my.aurely.app.designsystem.MvPageScopeProvider
import id.my.aurely.app.designsystem.MvTheme
import id.my.aurely.app.designsystem.mvBlockInput
import id.my.aurely.app.designsystem.mvContainerScope
import id.my.aurely.app.designsystem.mvContainerTarget
import id.my.aurely.shared.navigation.AppRoute
import id.my.aurely.shared.navigation.path
import id.my.aurely.shared.navigation.tabOf

internal fun pageKey(route: AppRoute): String = route.path.substringBefore('?')

private fun isMainTab(route: AppRoute): Boolean =
    route == AppRoute.Home || route is AppRoute.Search || route == AppRoute.Library || route == AppRoute.Downloads

internal fun coverKeyOf(route: AppRoute): String? =
    when (route) {
        is AppRoute.MyPlaylist -> "playlist-${route.id}"
        is AppRoute.Settings -> route.section?.let { "settings-${it.key}" }
        else -> null
    }

private const val ANIMATE_TAB_SWITCH = true

private val NavSlide: SpringSpec<IntOffset> =
    spring(dampingRatio = 0.92f, stiffness = 420f, visibilityThreshold = IntOffset.VisibilityThreshold)
private val NavFade: SpringSpec<Float> = spring(dampingRatio = 1f, stiffness = 480f)

private val RecedeSpring: SpringSpec<Float> =
    spring(dampingRatio = MvContainerOpenDamping, stiffness = MvContainerOpenStiffness, visibilityThreshold = 0.001f)
private val ReturnEase: TweenSpec<Float> = tween(MvContainerCloseMillis, easing = MvContainerCloseEasing)

private data class PageEntry(
    val route: AppRoute,
    val depth: Int,
    val from: String?,
)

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
            opensFromCard ->
                EnterTransition.None togetherWith (scaleOut(RecedeSpring, targetScale = 0.92f) + fadeOut(RecedeSpring, targetAlpha = 0.45f))
            closesToCard ->
                (scaleIn(ReturnEase, initialScale = 0.92f) + fadeIn(ReturnEase, initialAlpha = 0.45f)) togetherWith ExitTransition.None
            !ANIMATE_TAB_SWITCH && isMainTab(from.route) && isMainTab(to.route) -> instant()
            // Settings: halaman lama hilang dulu baru yang baru muncul, supaya tidak tumpang tindih.
            from.route is AppRoute.Settings || to.route is AppRoute.Settings ->
                (slideInHorizontally(NavSlide) { if (forward) it / 10 else -it / 10 } + fadeIn(tween(220, delayMillis = 90))) togetherWith
                    fadeOut(tween(90))
            else ->
                (slideInHorizontally(NavSlide) { if (forward) it / 8 else -it / 8 } + fadeIn(NavFade)) togetherWith
                    (slideOutHorizontally(NavSlide) { if (forward) -it / 8 else it / 8 } + fadeOut(NavFade))
        }
    return transition.using(SizeTransform(clip = false) { _, _ -> snap() })
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun PageTransition(
    route: AppRoute,
    depth: Int,
    padding: PaddingValues,
    content: @Composable (AppRoute, PaddingValues) -> Unit,
    modifier: Modifier = Modifier,
    pageModifier: @Composable (AppRoute) -> Modifier = { Modifier },
) {
    val reduce = MvTheme.motion.reduce
    val bg = MvTheme.colors.bg
    val tracker = remember { PageTracker(pageKey(route)) }
    val entry = remember(route, depth) { tracker.next(route, depth) }
    val visited = remember { mutableSetOf<String>() }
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
            val firstVisit = remember { visited.add(page) }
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
                            .drawBehind { if (shared.isTransitionActive && coverKey != null) drawRect(bg) }
                            .then(pageModifier(target.route)),
                    ) { content(target.route, padding) }
                }
            }
        }
    }
}
