package id.my.aurely.app.designsystem

import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.composed
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.interaction.PressInteraction
import kotlinx.coroutines.launch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import id.my.aurely.shared.designsystem.SurfaceStyle

enum class MvSurfaceRole { Card, Raised }

@Composable
fun Modifier.mvSurface(
    role: MvSurfaceRole,
    shape: Shape,
    floating: Boolean = false,
    solid: Boolean = false,
    overlay: Boolean = false,
): Modifier {
    val c = MvTheme.colors
    val base = if (role == MvSurfaceRole.Card) c.card else c.raised
    return when (if (solid) SurfaceStyle.Solid else c.surface) {
        SurfaceStyle.Solid -> {
            this.background(base, shape).mvMatteFinish(shape)
        }
        SurfaceStyle.Glass -> {
            val backdrop = if (floating && supportsBlur) (if (overlay) LocalMvPageBackdrop.current else LocalMvBackdrop.current) else null
            val alpha =
                when {
                    backdrop != null -> if (role == MvSurfaceRole.Card) GLASS_TINT_CARD else GLASS_TINT_RAISED
                    floating -> 0.93f
                    else -> if (role == MvSurfaceRole.Card) 0.5f else 0.58f
                }
            val blurred = if (backdrop != null) this.mvBackdropBlur(backdrop, shape) else this
            blurred.background(base.copy(alpha = alpha), shape).mvGlassFinish(shape)
        }
        SurfaceStyle.Outline -> {
            val backdrop = if (floating && supportsBlur) (if (overlay) LocalMvPageBackdrop.current else LocalMvBackdrop.current) else null
            if (backdrop != null) {
                val lineAlpha = if (role == MvSurfaceRole.Card) 0.14f else 0.18f
                this
                    .mvBackdropBlur(backdrop, shape)
                    .background(c.bg.copy(alpha = GLASS_TINT_RAISED), shape)
                    .border(1.dp, c.veil(lineAlpha), shape)
            } else if (role == MvSurfaceRole.Card) {
                this.border(1.dp, c.veil(0.14f), shape)
            } else {
                this.background(c.veil(0.05f), shape).border(1.dp, c.veil(0.18f), shape)
            }
        }
    }
}

@Composable
fun Modifier.mvPressScale(source: InteractionSource, pressedScale: Float = 0.97f): Modifier {
    val motion = MvTheme.motion
    val reduce = motion.reduce
    val scale = remember { Animatable(1f) }
    LaunchedEffect(source, pressedScale, reduce) {
        var pressed = 0
        source.interactions.collect { interaction ->
            when (interaction) {
                is PressInteraction.Press -> {
                    pressed++
                    launch { if (reduce) scale.snapTo(pressedScale) else scale.animateTo(pressedScale, spring(dampingRatio = 1f, stiffness = 1600f)) }
                }
                is PressInteraction.Release, is PressInteraction.Cancel -> {
                    pressed = (pressed - 1).coerceAtLeast(0)
                    if (pressed == 0) {
                        launch {
                            if (reduce) {
                                scale.snapTo(1f)
                            } else {
                                if (scale.value > pressedScale + (1f - pressedScale) * 0.35f) scale.animateTo(pressedScale, tween(70))
                                scale.animateTo(1f, spring(dampingRatio = 0.38f, stiffness = 520f))
                            }
                        }
                    }
                }
            }
        }
    }
    return this.graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }
}

@Composable
fun Modifier.mvFocusRing(source: InteractionSource, shape: Shape, onAccentSurface: Boolean = false): Modifier {
    val focused by source.collectIsFocusedAsState()
    val c = MvTheme.colors
    return if (focused) this.border(2.dp, if (onAccentSurface) c.ink else c.accent, shape) else this
}

@Composable
fun Modifier.mvGlow(alpha: Float): Modifier {
    val accent = MvTheme.colors.accent
    return this.drawBehind {
        val rx = size.width * GLOW_RX
        val ry = size.height * GLOW_RY
        if (rx <= 0f || ry <= 0f) return@drawBehind
        val center = Offset(size.width / 2f, 0f)
        val brush =
            Brush.radialGradient(
                0f to accent.copy(alpha = alpha),
                GLOW_STOP to accent.copy(alpha = 0f),
                center = center,
                radius = rx,
            )
        withTransform({ scale(scaleX = 1f, scaleY = ry / rx, pivot = center) }) {
            drawRect(brush, size = Size(size.width, size.height * rx / ry))
        }
    }
}

private const val GLOW_RX = 1.2f
private const val GLOW_RY = 0.5f
private const val GLOW_STOP = 0.72f

fun Modifier.mvClickable(
    source: MutableInteractionSource,
    enabled: Boolean = true,
    onClick: () -> Unit,
): Modifier =
    this.clickable(
        interactionSource = source,
        indication = null,
        enabled = enabled,
        role = Role.Button,
        onClick = onClick,
    )

@Composable
fun Modifier.mvTap(
    pressedScale: Float = 0.96f,
    enabled: Boolean = true,
    onClickLabel: String? = null,
    onClick: () -> Unit,
): Modifier {
    val source = remember { MutableInteractionSource() }
    return this
        .mvPressScale(source, pressedScale)
        .clickable(interactionSource = source, indication = null, enabled = enabled, onClickLabel = onClickLabel, role = Role.Button, onClick = onClick)
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
fun Modifier.mvCombinedClickable(
    source: MutableInteractionSource,
    enabled: Boolean = true,
    onLongClick: () -> Unit,
    onClick: () -> Unit,
): Modifier =
    this.combinedClickable(
        interactionSource = source,
        indication = null,
        enabled = enabled,
        role = Role.Button,
        onLongClick = onLongClick,
        onClick = onClick,
    )

fun Modifier.mvNowBar(color: Color): Modifier =
    this.drawBehind { drawRect(color, size = Size(3.dp.toPx(), size.height)) }

private const val MV_IN_MAX_INDEX = 8

val LocalMvEntranceAnimations = androidx.compose.runtime.compositionLocalOf { false }

fun Modifier.mvIn(index: Int = 0, enabled: Boolean = true): Modifier = composed {
    val play = enabled && index < MV_IN_MAX_INDEX && LocalMvEntranceAnimations.current && !MvTheme.motion.reduce
    var shown by rememberSaveable { mutableStateOf(!play) }
    val progress = remember { Animatable(if (shown) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!shown) {
            progress.animateTo(1f, tween(520, delayMillis = index.coerceIn(0, 5) * 60, easing = MochyMotion.Reveal))
            shown = true
        }
    }
    graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * 20.dp.toPx()
    }
}

@Composable
fun Modifier.mvPopIn(initialScale: Float = 0.88f): Modifier {
    val motion = MvTheme.motion
    if (motion.reduce) return this
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        awaitFirstDraw()
        progress.animateTo(1f, spring(dampingRatio = 0.7f, stiffness = 650f))
    }
    return this.graphicsLayer {
        val p = progress.value
        alpha = (p * 1.6f).coerceIn(0.01f, 1f)
        val sc = initialScale + (1f - initialScale) * p
        scaleX = sc
        scaleY = sc
    }
}

fun Modifier.mvBlockInput(block: Boolean): Modifier =
    if (!block) {
        this
    } else {
        this.pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    event.changes.forEach { it.consume() }
                }
            }
        }
    }
