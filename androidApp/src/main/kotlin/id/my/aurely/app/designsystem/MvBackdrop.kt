package id.my.aurely.app.designsystem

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

@Stable
class MvBackdrop internal constructor(
    internal val layer: GraphicsLayer,
) {
    internal var origin by mutableStateOf(Offset.Zero)
    internal var size by mutableStateOf(IntSize.Zero)
}

val LocalMvBackdrop = staticCompositionLocalOf<MvBackdrop?> { null }

val LocalMvPageBackdrop = staticCompositionLocalOf<MvBackdrop?> { null }

val GLASS_BLUR_RADIUS = 48.dp
const val GLASS_TINT_CARD = 0.78f
const val GLASS_TINT_RAISED = 0.78f

const val LIVE_BACKDROP_BLUR = false

object MvBackdropPause {
    var pageTransitioning by mutableStateOf(false)
}

val supportsBlur: Boolean get() = LIVE_BACKDROP_BLUR && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && MvPerf.blurOn

@Composable
fun rememberMvBackdrop(): MvBackdrop {
    val layer = rememberGraphicsLayer()
    return remember(layer) { MvBackdrop(layer) }
}

fun Modifier.mvBackdropSource(
    backdrop: MvBackdrop,
    active: () -> Boolean = { true },
): Modifier =
    this
        .onGloballyPositioned {
            backdrop.origin = it.positionOnScreen()
            backdrop.size = it.size
        }.drawWithContent {
            if (MvWebHost.active || MvBackdropPause.pageTransitioning || !supportsBlur || !active()) {
                drawContent()
                return@drawWithContent
            }
            backdrop.layer.record(this, layoutDirection, IntSize(size.width.toInt(), size.height.toInt())) {
                this@drawWithContent.drawContent()
            }
            drawLayer(backdrop.layer)
        }

@Composable
fun Modifier.mvBackdropBlur(
    backdrop: MvBackdrop,
    shape: Shape,
    radius: Dp = GLASS_BLUR_RADIUS,
): Modifier {
    val blurLayer = rememberGraphicsLayer()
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
