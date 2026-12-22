package id.my.aurely.app.ui.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import id.my.aurely.app.designsystem.MvTheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

@Composable
fun AccountEarthHero(
    modifier: Modifier = Modifier,
    height: Dp = 440.dp,
    horizon: Float = 0.70f,
    atBottom: Boolean = false,
    showSurface: Boolean = true,
) {
    val c = MvTheme.colors
    val reduce = MvTheme.motion.reduce
    val clocks = rememberHeroClocks(running = !reduce)
    val stars = remember { buildStars(110) }
    val cities = remember { buildCities() }
    val land = remember { buildLand() }
    val clouds = remember { buildClouds() }

    val space = lerp(c.accentDeep, Color.Black, 0.90f)
    val bodyTop = lerp(c.accentDeep, Color.Black, 0.62f)
    val bodyBottom = lerp(c.accentDeep, Color.Black, 0.94f)
    val lightColor = lerp(c.accent, Color(0xFFFFE6A8), 0.55f)
    val terrain = lerp(c.accent, Color.Black, 0.78f)

    Box(modifier.fillMaxWidth().height(height).clipToBounds()) {
        Box(
            Modifier
                .matchParentSize()
                .graphicsLayer { }
                .drawWithCache {
                    val w = size.width
                    val h = size.height
                    val dpx = density
                    val limbY = h * horizon
                    val r = w * 1.75f
                    val cx = w / 2f
                    val cy = limbY + r
                    val skyBrush = Brush.verticalGradient(0f to space, 1f to lerp(space, c.accentDeep, 0.25f), startY = 0f, endY = limbY)

                    val n = AURORA_POINTS
                    val px = FloatArray(n + 1)
                    val pu = FloatArray(n + 1)
                    val pBase = FloatArray(n + 1)
                    val pEnv = FloatArray(n + 1)
                    for (i in 0..n) {
                        val x = w * i / n
                        val dx = x - cx
                        px[i] = x
                        pu[i] = x / w
                        pBase[i] = cy - sqrt(max(r * r - dx * dx, 0f)) + 2f * dpx
                        pEnv[i] = sin(pu[i] * PI.toFloat()).coerceAtLeast(0f).pow(0.55f)
                    }
                    val maxH = limbY * 0.80f
                    val curtain =
                        Brush.verticalGradient(
                            0f to c.coral.copy(alpha = 0f),
                            0.5f to c.accent.copy(alpha = 0.22f),
                            1f to lerp(c.accent, c.ink, 0.25f).copy(alpha = 0.78f),
                            startY = limbY - maxH,
                            endY = limbY,
                        )
                    val paths = Array(AURORA_LAYERS) { Path() }
                    val ys = FloatArray(n + 1)

                    onDrawBehind {
                        val t = if (reduce) 1.2f else ((clocks.fast.longValue / 1_000_000L) % AURORA_MS).toFloat() / AURORA_MS * (2f * PI.toFloat())
                        drawRect(skyBrush)
                        for (i in stars.indices) {
                            val s = stars[i]
                            val a = (s.alpha * (if (s.blink && !reduce) 0.55f + 0.45f * sin(t * 2f + s.x * 20f) else 0.85f)).coerceIn(0f, 1f)
                            drawCircle(Color.White.copy(alpha = a * 0.85f), radius = s.r * dpx, center = Offset(s.x * w, s.y * limbY))
                        }
                        for (j in 0 until AURORA_LAYERS) {
                            val sc = 1f - 0.88f * j / (AURORA_LAYERS - 1)
                            val fj = j.toFloat()
                            for (i in 0..n) {
                                val u = pu[i]
                                val wave = 0.5f + 0.5f * sin(u * 9f + t + 0.12f * fj) * sin(u * 5f - t + 1.3f + 0.07f * fj)
                                val ripple = 1f + 0.12f * sin(u * (29f + 7f * fj) + t * 2f + fj * 1.7f)
                                ys[i] = pBase[i] - maxH * (0.22f + 0.78f * wave) * pEnv[i] * sc * ripple
                            }
                            val path = paths[j]
                            path.reset()
                            path.moveTo(px[0], pBase[0])
                            path.lineTo(px[0], ys[0])
                            for (i in 1..n) {
                                val mx = (px[i - 1] + px[i]) * 0.5f
                                val my = (ys[i - 1] + ys[i]) * 0.5f
                                path.quadraticTo(px[i - 1], ys[i - 1], mx, my)
                            }
                            path.lineTo(px[n], ys[n])
                            for (i in n downTo 0) path.lineTo(px[i], pBase[i])
                            path.close()
                            drawPath(path, brush = curtain, alpha = AURORA_LAYER_ALPHA, blendMode = BlendMode.Plus)
                        }
                    }
                },
        )

        Box(
            Modifier
                .matchParentSize()
                .graphicsLayer { }
                .drawWithCache {
                    val w = size.width
                    val h = size.height
                    val limbY = h * horizon
                    val r = w * 1.75f
                    val disc = Path().apply { addOval(Rect(Offset(w / 2f, limbY + r), r)) }
                    val bandH = (h - limbY) * 1.5f
                    val bodyBrush =
                        Brush.verticalGradient(0f to bodyTop, 0.6f to bodyBottom, 1f to Color.Black, startY = limbY, endY = limbY + bandH)
                    onDrawBehind {
                        clipPath(disc) {
                            drawRect(brush = bodyBrush, topLeft = Offset(0f, limbY - 4f), size = Size(w, h))
                        }
                    }
                },
        )

        if (showSurface) {
            Box(
                Modifier
                    .matchParentSize()
                    .graphicsLayer { }
                    .drawWithCache {
                        val w = size.width
                        val h = size.height
                        val dpx = density
                        val limbY = h * horizon
                        val r = w * 1.75f
                        val cx = w / 2f
                        val disc = Path().apply { addOval(Rect(Offset(cx, limbY + r), r)) }
                        val bandH = (h - limbY) * 1.5f
                        val period = w * 3f
                        val left = cx - period / 2f
                        val landColor = terrain.copy(alpha = 0.55f)
                        val cloudColor = c.ink.copy(alpha = 0.045f)
                        for (p in land) p.path(period, bandH)
                        for (p in clouds) p.path(period, bandH)
                        val margin = 6f * dpx

                        onDrawBehind {
                            val ms = clocks.slow.longValue / 1_000_000L
                            val t = if (reduce) 1.2f else (ms % AURORA_MS).toFloat() / AURORA_MS * (2f * PI.toFloat())
                            val spin = if (reduce) 0f else (ms % SPIN_MS).toFloat() / SPIN_MS
                            clipPath(disc) {
                                for (k in -1..1) {
                                    val landX = left + k * period - spin * period + period
                                    val cloudX = left + k * period - ((spin * 1.4f) % 1f) * period + period
                                    translate(left = landX, top = limbY) {
                                        for (p in land) {
                                            val mid = landX + p.cx * period
                                            val ext = p.rx * period * 1.1f
                                            if (mid + ext < 0f || mid - ext > w) continue
                                            drawPath(p.path(period, bandH), color = landColor)
                                        }
                                    }
                                    translate(left = cloudX, top = limbY) {
                                        for (p in clouds) {
                                            val mid = cloudX + p.cx * period
                                            val ext = p.rx * period * 1.1f
                                            if (mid + ext < 0f || mid - ext > w) continue
                                            drawPath(p.path(period, bandH), color = cloudColor)
                                        }
                                    }
                                }
                                for (i in cities.indices) {
                                    val city = cities[i]
                                    val px = left + (((city.u * period - spin * period) % period) + period) % period
                                    if (px < -margin || px > w + margin) continue
                                    val py = limbY + city.v.pow(1.7f) * bandH
                                    val a = (city.alpha * (if (reduce) 0.9f else 0.7f + 0.3f * sin(t * 3f + city.u * 60f))).coerceIn(0f, 1f)
                                    drawCircle(lightColor.copy(alpha = a), radius = city.r * dpx, center = Offset(px, py))
                                    if (city.r > 1.0f) drawCircle(lightColor.copy(alpha = a * 0.18f), radius = city.r * dpx * 3f, center = Offset(px, py))
                                }
                            }
                        }
                    },
            )
        }

        Box(
            Modifier
                .matchParentSize()
                .graphicsLayer { }
                .drawWithCache {
                    val w = size.width
                    val h = size.height
                    val dpx = density
                    val limbY = h * horizon
                    val r = w * 1.75f
                    val cx = w / 2f
                    val cy = limbY + r
                    val disc = Path().apply { addOval(Rect(Offset(cx, cy), r)) }
                    val bandH = (h - limbY) * 1.5f
                    val glowBrush =
                        Brush.verticalGradient(
                            0f to c.accent.copy(alpha = 0.50f),
                            0.06f to c.accent.copy(alpha = 0.16f),
                            0.22f to Color.Transparent,
                            startY = limbY - 2f,
                            endY = limbY + bandH * 0.5f,
                        )

                    fun edge(alphaMid: Float) =
                        Brush.horizontalGradient(
                            0f to c.accent.copy(alpha = alphaMid * 0.18f),
                            0.5f to c.accent.copy(alpha = alphaMid),
                            1f to c.accent.copy(alpha = alphaMid * 0.18f),
                        )
                    val edgeSoft = edge(0.20f)
                    val edgeMid = edge(0.55f)
                    val edgeLine =
                        Brush.horizontalGradient(
                            0f to c.ink.copy(alpha = 0.25f),
                            0.5f to c.ink.copy(alpha = 0.95f),
                            1f to c.ink.copy(alpha = 0.25f),
                        )
                    val fadeBrush =
                        if (atBottom) {
                            Brush.verticalGradient(0f to c.bg, 0.16f to Color.Transparent, startY = 0f, endY = h)
                        } else {
                            Brush.verticalGradient(0.70f to Color.Transparent, 1f to c.bg, startY = 0f, endY = h)
                        }
                    onDrawBehind {
                        clipPath(disc) {
                            drawRect(brush = glowBrush, topLeft = Offset(0f, limbY - 2f), size = Size(w, h))
                        }
                        drawCircle(edgeSoft, radius = r + 6f * dpx, center = Offset(cx, cy), style = Stroke(width = 30f * dpx))
                        drawCircle(edgeMid, radius = r, center = Offset(cx, cy), style = Stroke(width = 9f * dpx))
                        drawCircle(edgeLine, radius = r - 1f * dpx, center = Offset(cx, cy), style = Stroke(width = 1.8f * dpx))
                        drawRect(brush = fadeBrush, size = size)
                    }
                },
        )
    }
}

private const val AURORA_MS = 18_000L
private const val SPIN_MS = 260_000L
private const val AURORA_LAYERS = 10
private const val AURORA_POINTS = 96
private const val AURORA_LAYER_ALPHA = 0.06f

private const val CLOCK_STEP_NS = 30_000_000L

private class HeroClocks {
    val fast: MutableLongState = mutableLongStateOf(0L)
    val slow: MutableLongState = mutableLongStateOf(0L)
}

@Composable
private fun rememberHeroClocks(running: Boolean): HeroClocks {
    val clocks = remember { HeroClocks() }
    LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        var start = -1L
        var lastSlow = 0L
        while (true) {
            withFrameNanos { now ->
                if (start < 0L) {
                    start = now
                    lastSlow = now
                } else {
                    val elapsed = now - start
                    clocks.fast.longValue = elapsed
                    if (now - lastSlow >= CLOCK_STEP_NS) {
                        lastSlow = now
                        clocks.slow.longValue = elapsed
                    }
                }
            }
        }
    }
    return clocks
}

private class Star(val x: Float, val y: Float, val r: Float, val alpha: Float, val blink: Boolean)

private fun buildStars(n: Int): List<Star> {
    val rnd = Random(7)
    return List(n) {
        Star(
            x = rnd.nextFloat(),
            y = rnd.nextFloat(),
            r = 0.5f + rnd.nextFloat() * 0.9f,
            alpha = 0.25f + rnd.nextFloat() * 0.6f,
            blink = rnd.nextFloat() < 0.35f,
        )
    }
}

private class Blob(val cx: Float, val cy: Float, val rx: Float, val ry: Float, val seed: Int) {
    private var cached: Path? = null
    private var cachedW = -1f
    private var cachedH = -1f

    fun path(w: Float, h: Float): Path {
        val hit = cached
        if (hit != null && cachedW == w && cachedH == h) return hit
        val rnd = Random(seed)
        val n = 14
        val pts =
            List(n) { i ->
                val a = (i.toFloat() / n) * 2f * PI.toFloat()
                val jitter = 0.55f + rnd.nextFloat() * 0.50f
                Offset((cx + cos(a) * rx * jitter) * w, (cy + sin(a) * ry * jitter) * h)
            }
        val p = Path()
        fun mid(a: Offset, b: Offset) = Offset((a.x + b.x) / 2f, (a.y + b.y) / 2f)
        val start = mid(pts[n - 1], pts[0])
        p.moveTo(start.x, start.y)
        for (i in 0 until n) {
            val ctrl = pts[i]
            val end = mid(pts[i], pts[(i + 1) % n])
            p.quadraticTo(ctrl.x, ctrl.y, end.x, end.y)
        }
        p.close()
        cached = p
        cachedW = w
        cachedH = h
        return p
    }
}

private fun buildLand(): List<Blob> =
    listOf(
        Blob(0.10f, 0.36f, 0.050f, 0.20f, 11),
        Blob(0.13f, 0.62f, 0.028f, 0.12f, 12),
        Blob(0.31f, 0.30f, 0.060f, 0.14f, 13),
        Blob(0.33f, 0.52f, 0.040f, 0.19f, 14),
        Blob(0.43f, 0.28f, 0.055f, 0.11f, 15),
        Blob(0.55f, 0.40f, 0.042f, 0.08f, 16),
        Blob(0.68f, 0.46f, 0.050f, 0.13f, 17),
        Blob(0.80f, 0.70f, 0.030f, 0.07f, 18),
        Blob(0.90f, 0.25f, 0.045f, 0.10f, 19),
        Blob(0.50f, 0.88f, 0.150f, 0.05f, 20),
        Blob(0.50f, 0.10f, 0.150f, 0.045f, 21),
    )

private fun buildClouds(): List<Blob> =
    listOf(
        Blob(0.05f, 0.30f, 0.060f, 0.030f, 31),
        Blob(0.20f, 0.55f, 0.075f, 0.026f, 32),
        Blob(0.38f, 0.38f, 0.070f, 0.030f, 33),
        Blob(0.52f, 0.62f, 0.080f, 0.026f, 34),
        Blob(0.66f, 0.30f, 0.065f, 0.028f, 35),
        Blob(0.82f, 0.50f, 0.075f, 0.030f, 36),
        Blob(0.94f, 0.68f, 0.060f, 0.025f, 37),
    )

private class City(val u: Float, val v: Float, val r: Float, val alpha: Float)

private fun buildCities(): List<City> {
    val rnd = Random(99)
    val out = ArrayList<City>()
    repeat(36) {
        val cu = rnd.nextFloat()
        val cv = rnd.nextFloat()
        val spreadU = 0.012f + rnd.nextFloat() * 0.03f
        val spreadV = 0.05f + rnd.nextFloat() * 0.10f
        repeat(26) {
            val gu = (rnd.nextFloat() + rnd.nextFloat() + rnd.nextFloat() - 1.5f)
            val gv = (rnd.nextFloat() + rnd.nextFloat() + rnd.nextFloat() - 1.5f)
            out += City(
                u = ((cu + gu * spreadU) % 1f + 1f) % 1f,
                v = (cv + gv * spreadV).coerceIn(0.01f, 1f),
                r = 0.5f + rnd.nextFloat() * 0.8f,
                alpha = 0.45f + rnd.nextFloat() * 0.55f,
            )
        }
    }
    return out
}
