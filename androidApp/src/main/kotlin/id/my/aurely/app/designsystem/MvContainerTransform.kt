// Portions ported from Mochy Music (GPL-3.0).
package id.my.aurely.app.designsystem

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

internal const val MvContainerOpenDamping = 0.88f
internal const val MvContainerOpenStiffness = 150f

internal const val MvContainerCloseMillis = 560
internal val MvContainerCloseEasing = CubicBezierEasing(0.4f, 0f, 0.1f, 1f)

@OptIn(ExperimentalSharedTransitionApi::class)
internal val LocalMvSharedTransitionScope = compositionLocalOf<SharedTransitionScope?> { null }

internal val LocalMvPageScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

internal val LocalMvPageKey = compositionLocalOf<String?> { null }

internal val LocalMvPageFrom = compositionLocalOf<String?> { null }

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

internal fun mvContainerScope(
    key: String,
    page: String?,
): String = "$key@${page.orEmpty()}"

internal object MvContainerRegistry {
    class Source(val width: Float, val height: Float, val radius: Dp)

    val sizes = HashMap<String, Source>()

    val owners = HashMap<String, MutableList<MvTransformOwner>>()

    val claimed = mutableStateMapOf<String, MvTransformOwner>()

    val matchedTargets = HashSet<String>()

    var targetWidth = 0f
    var targetHeight = 0f

    fun hasSource(scoped: String): Boolean = owners[scoped]?.isNotEmpty() == true

    fun targetMatched(scoped: String): Boolean = scoped in matchedTargets
}

internal class MvTransformOwner(private val scoped: String) : RememberObserver {
    private val owners = MvContainerRegistry.owners.getOrPut(scoped) { mutableListOf() }.also { it += this }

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
            wasPrimary -> MvContainerRegistry.claimed[scoped] = owners.first()
        }
    }
}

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
                enter = fadeIn(tween(220, delayMillis = 100)),
                exit = fadeOut(tween(220, delayMillis = 40)),
                boundsTransform = MvBoundsTransform,
                resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(ContentScale.FillWidth, Alignment.TopCenter),
                clipInOverlayDuringTransition = clip,
            )
        }
    }
}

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
                enter = fadeIn(tween(280)),
                exit = fadeOut(tween(200, delayMillis = 120)),
                boundsTransform = MvBoundsTransform,
                resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(ContentScale.FillWidth, Alignment.TopCenter),
                zIndexInOverlay = 1f,
                clipInOverlayDuringTransition = clip,
            )
    }
}
