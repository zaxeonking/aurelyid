package id.my.aurely.app.designsystem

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

@Composable
fun LazyItemScope.mvPlace(): Modifier {
    val m = MvTheme.motion
    return if (m.reduce) Modifier else Modifier.animateItem(
        fadeInSpec = null,
        placementSpec = m.placement(),
        fadeOutSpec = null,
    )
}

@Composable
fun mvRevealEnter(): EnterTransition {
    val m = MvTheme.motion
    if (m.reduce) return EnterTransition.None
    return fadeIn(tween(m.ms(180), easing = m.standard)) +
        expandVertically(spring(dampingRatio = 0.85f, stiffness = 500f))
}

@Composable
fun mvRevealExit(): ExitTransition {
    val m = MvTheme.motion
    if (m.reduce) return ExitTransition.None
    return fadeOut(m.effects()) + shrinkVertically(m.spatial())
}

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

@Composable
fun mvAnimatedColor(
    target: Color,
    label: String = "mvColor",
): State<Color> {
    val m = MvTheme.motion
    return animateColorAsState(target, tween(m.ms(220), easing = m.standard), label = label)
}

@Composable
fun mvAnimatedFloat(
    target: Float,
    label: String = "mvFloat",
    durationMs: Int = 220,
): State<Float> {
    val m = MvTheme.motion
    return animateFloatAsState(target, tween(m.ms(durationMs), easing = m.standard), label = label)
}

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

@Composable
fun mvSwap(): ContentTransform {
    val m = MvTheme.motion
    if (m.reduce) return ContentTransform(EnterTransition.None, ExitTransition.None)
    return (fadeIn(m.effects()) + slideInVertically(m.spatial()) { it / 16 }) togetherWith
        (fadeOut(m.effects()) + slideOutVertically(m.spatial()) { -it / 24 })
}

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

@Composable
fun mvIconSwap(): ContentTransform {
    val m = MvTheme.motion
    if (m.reduce) return ContentTransform(EnterTransition.None, ExitTransition.None)
    return (fadeIn(m.effects()) + scaleIn(m.spatial(), initialScale = 0.86f)) togetherWith
        (fadeOut(m.effects()) + scaleOut(m.effects(), targetScale = 0.86f))
}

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

enum class MvIconFx(val ms: Int) {
    None(0), Pop(420), Wiggle(650), SkipBack(420), SkipNext(420), Spin(620), Wrap(560),
    Rise(380), Drop(380), Tilt(520), Back(340),
    Heartbeat(620), SearchScan(520), Mechanical(680), Sequential(560), Dock(620),
    LyricsWave(620), Stack(560), CheckDraw(420),
    SpreadVertical(480), SpreadHorizontal(480),
}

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
        p.animateTo(1f, tween(full, easing = CubicBezierEasing(0.22f, 0.68f, 0.18f, 1f)))
        p.snapTo(0f)
    }
    if (fx == MvIconFx.None) return this
    if (fx == MvIconFx.Wrap) {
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
                val angle = 110f * easeOut + 9f * sin(5f * pi * t) * (1f - t)
                rotationZ = angle
                scaleX = 1f + 0.035f * settle
                scaleY = 1f + 0.035f * settle
            }
            MvIconFx.Sequential -> {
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
