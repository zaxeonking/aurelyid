package id.my.aurely.app.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import id.my.aurely.app.R
import id.my.aurely.app.designsystem.MvTheme
import id.my.aurely.shared.domain.track.formatDuration
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.random.Random

private const val CARD_RATIO = 906f / 818f

private const val TAB_W = 0.077f
private const val TAB_TOP = 0.095f
private const val TAB_BOTTOM = 0.585f

private const val DISC_D = 0.87f
private const val DISC_CX = 0.4836f
private const val DISC_CY = 0.5f

private val PanelColor = Color(0xFFE6E6E6)
private val PanelInk = Color(0xFF0A0A0A)

private class FolderTabShape : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val w = size.width
        val h = size.height
        val tabW = w * TAB_W
        val bodyR = w - tabW
        val r = w * 0.04f
        val rc = w * 0.03f
        val f = w * 0.025f
        val t0 = h * TAB_TOP
        val t1 = h * TAB_BOTTOM
        val p =
            Path().apply {
                moveTo(r, 0f)
                lineTo(bodyR - r, 0f)
                arcTo(Rect(bodyR - 2 * r, 0f, bodyR, 2 * r), -90f, 90f, false)
                lineTo(bodyR, t0 - f)
                quadraticTo(bodyR, t0, bodyR + f, t0)
                lineTo(w - rc, t0)
                arcTo(Rect(w - 2 * rc, t0, w, t0 + 2 * rc), -90f, 90f, false)
                lineTo(w, t1 - rc)
                arcTo(Rect(w - 2 * rc, t1 - 2 * rc, w, t1), 0f, 90f, false)
                lineTo(bodyR + f, t1)
                quadraticTo(bodyR, t1, bodyR, t1 + f)
                lineTo(bodyR, h - r)
                arcTo(Rect(bodyR - 2 * r, h - 2 * r, bodyR, h), 0f, 90f, false)
                lineTo(r, h)
                arcTo(Rect(0f, h - 2 * r, 2 * r, h), 90f, 90f, false)
                lineTo(0f, r)
                arcTo(Rect(0f, 0f, 2 * r, 2 * r), 180f, 90f, false)
                close()
            }
        return Outline.Generic(p)
    }
}

private fun panelPath(w: Float, h: Float): Path =
    Path().apply {
        moveTo(0f, 0f)
        lineTo(w * 0.39f, 0f)
        lineTo(w * 0.39f, h * 0.38f)
        cubicTo(w * 0.40f, h * 0.72f, w * 0.55f, h * 0.95f, w * 0.69f, h)
        lineTo(0f, h)
        close()
    }

private const val CROSSHAIR_R = 0.105f

private const val CROSSHAIR_T = 0.54f

private const val EDGE_SAMPLES = 160

private class ProgressEdge(w: Float, h: Float) {
    val path: Path =
        Path().apply {
            moveTo(w * 0.39f, 0f)
            lineTo(w * 0.39f, h * 0.38f)
            cubicTo(w * 0.40f, h * 0.72f, w * 0.55f, h * 0.95f, w * 0.69f, h)
        }
    private val measure = PathMeasure().apply { setPath(path, false) }
    val length: Float = measure.length

    val anchor: Offset =
        run {
            val t = CROSSHAIR_T
            val u = 1f - t
            val b0 = u * u * u
            val b1 = 3f * u * u * t
            val b2 = 3f * u * t * t
            val b3 = t * t * t
            Offset(
                (b0 * 0.39f + b1 * 0.40f + b2 * 0.55f + b3 * 0.69f) * w,
                (b0 * 0.38f + b1 * 0.72f + b2 * 0.95f + b3 * 1.00f) * h,
            )
        }
    private val samples = Array(EDGE_SAMPLES + 1) { measure.getPosition(length * it / EDGE_SAMPLES) }

    val start: Float = 0f
    val end: Float = length

    fun position(distance: Float): Offset = measure.getPosition(distance.coerceIn(0f, length))

    fun segment(to: Float): Path = Path().also { measure.getSegment(0f, to.coerceIn(0f, length), it, true) }

    fun distanceAt(fraction: Float): Float = start + (end - start) * fraction.coerceIn(0f, 1f)

    fun nearest(p: Offset): Pair<Float, Float> {
        var best = 0
        var bestD = Float.MAX_VALUE
        for (i in samples.indices) {
            val d = hypot(samples[i].x - p.x, samples[i].y - p.y)
            if (d < bestD) {
                bestD = d
                best = i
            }
        }
        val along = length * best / EDGE_SAMPLES
        return ((along - start) / (end - start)).coerceIn(0f, 1f) to bestD
    }
}

private fun Modifier.rotated90(): Modifier =
    layout { measurable, constraints ->
        val placeable = measurable.measure(Constraints(maxWidth = constraints.maxHeight, maxHeight = constraints.maxWidth))
        layout(placeable.height, placeable.width) {
            placeable.placeWithLayer(
                x = (placeable.height - placeable.width) / 2,
                y = (placeable.width - placeable.height) / 2,
            ) { rotationZ = 90f }
        }
    }

internal fun vividTint(base: Color): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(
        android.graphics.Color.argb(255, (base.red * 255).toInt(), (base.green * 255).toInt(), (base.blue * 255).toInt()),
        hsv,
    )
    hsv[1] = hsv[1].coerceAtLeast(0.55f)
    hsv[2] = hsv[2].coerceAtLeast(0.80f)
    return Color(android.graphics.Color.HSVToColor(hsv))
}

@Composable
fun MvAmbientCover(
    title: String,
    artist: String,
    dateText: String,
    tint: Color,
    playing: Boolean,
    cover: (@Composable BoxScope.() -> Unit)?,
    contentDescription: String,
    modifier: Modifier = Modifier,
    positionMs: Long = 0L,
    durationMs: Long = 0L,
    onSeek: ((Long) -> Unit)? = null,
) {
    val shape = remember { FolderTabShape() }
    val reduce = MvTheme.motion.reduce
    val spin = remember { Animatable(0f) }
    LaunchedEffect(playing, reduce) {
        if (!playing || reduce) return@LaunchedEffect
        while (true) {
            val start = spin.value % 360f
            spin.snapTo(start)
            spin.animateTo(start + 360f, tween(durationMillis = 24_000, easing = LinearEasing))
        }
    }

    val seekable = onSeek != null && durationMs > 0
    val rawFraction = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    var drag by remember { mutableStateOf<Float?>(null) }
    var held by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(held) {
        if (held != null) {
            delay(900)
            held = null
        }
    }
    LaunchedEffect(rawFraction) {
        val h = held
        if (h != null && abs(rawFraction - h) < 0.02f) held = null
    }
    val dragging = drag != null
    val smooth by animateFloatAsState(
        targetValue = rawFraction,
        animationSpec = if (dragging || reduce) tween(0) else tween(durationMillis = 260, easing = LinearEasing),
        label = "ambientSeekFraction",
    )
    val shown = drag ?: held ?: smooth
    val seekLabel = stringResource(R.string.player_seek)
    val seekState =
        stringResource(
            R.string.player_seek_state,
            formatDuration((shown * durationMs) / 1000.0),
            formatDuration(durationMs / 1000.0),
        )
    val seekNow by rememberUpdatedState(onSeek)

    BoxWithConstraints(
        modifier
            .aspectRatio(CARD_RATIO)
            .shadow(24.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
            .clip(shape)
            .background(tint)
            .semantics { this.contentDescription = contentDescription },
    ) {
        val w = maxWidth
        val h = maxHeight
        val density = androidx.compose.ui.platform.LocalDensity.current

        Box(
            Modifier
                .fillMaxSize()
                .drawWithCache {
                    val gap = size.width * 0.014f
                    val points = ArrayList<Offset>()
                    var row = 0
                    var y = gap / 2f
                    while (y < size.height) {
                        var x = if (row % 2 == 0) gap / 2f else gap
                        while (x < size.width) {
                            points.add(Offset(x, y))
                            x += gap
                        }
                        y += gap / 2f
                        row++
                    }
                    onDrawBehind {
                        drawPoints(points, PointMode.Points, Color.Black.copy(alpha = 0.16f), gap * 0.42f, StrokeCap.Round)
                    }
                },
        )

        val disc = w * DISC_D
        Box(
            Modifier
                .offset(x = w * DISC_CX - disc / 2, y = h * DISC_CY - disc / 2)
                .size(disc)
                .graphicsLayer { rotationZ = spin.value }
                .clip(CircleShape)
                .background(Color.Black)
                .border(w * 0.006f, Color.White.copy(alpha = 0.92f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (cover != null) cover()
            Box(
                Modifier
                    .size(disc * 0.16f)
                    .background(Color.Black, CircleShape)
                    .border(w * 0.004f, Color.White.copy(alpha = 0.85f), CircleShape),
            )
        }

        val measurer = rememberTextMeasurer()
        val bandStyle =
            TextStyle(
                color = PanelInk,
                fontSize = with(density) { (w * 0.03f).toSp() },
                fontWeight = FontWeight.Black,
                letterSpacing = 0.08.em,
            )
        val splatterSeed = title.hashCode()
        val edge = remember(w, h, density) { ProgressEdge(with(density) { w.toPx() }, with(density) { h.toPx() }) }
        Canvas(
            Modifier
                .fillMaxSize()
                .then(
                    if (onSeek != null) {
                        Modifier.semantics {
                            this.contentDescription = seekLabel
                            stateDescription = seekState
                            progressBarRangeInfo = ProgressBarRangeInfo(shown, 0f..1f)
                            if (seekable) {
                                setProgress { target ->
                                    seekNow?.invoke((target.coerceIn(0f, 1f) * durationMs).toLong())
                                    true
                                }
                            }
                        }
                    } else {
                        Modifier
                    },
                )
                .pointerInput(edge, seekable, durationMs) {
                    if (!seekable) return@pointerInput
                    val lineGrab = size.width * 0.05f
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val (startFraction, startDist) = edge.nearest(down.position)
                        if (startDist > lineGrab) return@awaitEachGesture
                        down.consume()
                        var last = startFraction
                        drag = last
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            change.consume()
                            if (!change.pressed) break
                            last = edge.nearest(change.position).first
                            drag = last
                        }
                        held = last
                        drag = null
                        seekNow?.invoke((last * durationMs).toLong())
                    }
                },
        ) {
            val cw = size.width
            val ch = size.height
            val panel = panelPath(cw, ch)
            drawPath(panel, PanelColor)
            clipPath(panel) {
                drawBand(measurer, bandStyle, cw, ch, center = Offset(cw * 0.17f, ch * 0.19f), degrees = -38f)
                drawBand(measurer, bandStyle, cw, ch, center = Offset(cw * 0.17f, ch * 0.19f), degrees = 38f)
                drawSplatter(tint, cw, ch, splatterSeed)
            }
            drawProgressEdge(edge, shown, cw)
        }

        val panelLen = h * 0.56f
        val titleSize = remember(title, w) { fitTitle(title, panelLen.value, w.value) }
        Row(
            Modifier
                .offset(x = w * 0.045f, y = h * 0.405f)
                .height(panelLen)
                .width(w * 0.23f),
            horizontalArrangement = Arrangement.spacedBy(w * 0.03f),
            verticalAlignment = Alignment.Top,
        ) {
            BasicText(
                artist,
                modifier = Modifier.rotated90(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style =
                    MvTheme.type.rowTitle.copy(
                        color = PanelInk,
                        fontSize = with(density) { (w * 0.042f).toSp() },
                        fontWeight = FontWeight.SemiBold,
                    ),
            )
            Box(Modifier.width(w * 0.004f).height(panelLen).background(PanelInk))
            BasicText(
                title.uppercase(),
                modifier = Modifier.rotated90(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style =
                    MvTheme.type.pageTitle.copy(
                        color = PanelInk,
                        fontSize = with(density) { titleSize.dp.toSp() },
                        lineHeight = with(density) { titleSize.dp.toSp() },
                        fontWeight = FontWeight.Black,
                        letterSpacing = (-0.01).em,
                    ),
            )
        }

        Box(
            Modifier
                .offset(x = w * (1f - TAB_W), y = h * TAB_TOP)
                .width(w * TAB_W)
                .height(h * (TAB_BOTTOM - TAB_TOP)),
            contentAlignment = Alignment.Center,
        ) {
            BasicText(
                "NAME: ${artist.uppercase()}   |   DATE: $dateText",
                modifier = Modifier.rotated90(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style =
                    MvTheme.type.caption.copy(
                        color = Color.White,
                        fontSize = with(density) { (w * 0.024f).toSp() },
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.06.em,
                    ),
            )
        }
    }
}

private fun fitTitle(title: String, lengthDp: Float, cardWidthDp: Float): Float {
    val est = lengthDp / (title.length.coerceAtLeast(1) * 0.62f)
    return est.coerceIn(cardWidthDp * 0.045f, cardWidthDp * 0.105f)
}

private fun DrawScope.drawBand(
    measurer: androidx.compose.ui.text.TextMeasurer,
    style: TextStyle,
    cw: Float,
    ch: Float,
    center: Offset,
    degrees: Float,
) {
    val len = cw * 0.9f
    val bandH = cw * 0.07f
    rotate(degrees, pivot = center) {
        val topLeft = Offset(center.x - len / 2f, center.y - bandH / 2f)
        drawRect(Color.White, topLeft, Size(len, bandH))
        drawRect(PanelInk, topLeft, Size(len, bandH), style = Stroke(width = cw * 0.003f))
        drawText(
            measurer,
            "AURELY  \u2715  NOW PLAYING  \u2715  AURELY  \u2715  NOW PLAYING  \u2715  AURELY  \u2715  ",
            topLeft = Offset(topLeft.x + cw * 0.02f, center.y - bandH * 0.30f),
            style = style,
            overflow = TextOverflow.Clip,
            softWrap = false,
            size = Size(len - cw * 0.04f, bandH),
        )
    }
}

private fun DrawScope.drawSplatter(color: Color, cw: Float, ch: Float, seed: Int) {
    val rnd = Random(seed)
    repeat(34) {
        val fx = rnd.nextFloat().let { it * it }
        val fy = rnd.nextFloat().let { it * it }
        val x = cw * 0.72f * fx
        val y = ch - ch * 0.22f * fy
        val r = cw * (0.004f + 0.02f * rnd.nextFloat() * (1f - fx * 0.6f))
        drawCircle(color, r, Offset(x, y))
    }
}

private fun DrawScope.drawProgressEdge(
    edge: ProgressEdge,
    fraction: Float,
    cw: Float,
) {
    val at = edge.distanceAt(fraction)
    drawPath(edge.path, PanelInk.copy(alpha = 0.28f), style = Stroke(cw * 0.012f, cap = StrokeCap.Round))
    drawPath(edge.path, Color.White.copy(alpha = 0.50f), style = Stroke(cw * 0.006f, cap = StrokeCap.Round))
    val played = edge.segment(at)
    drawPath(played, PanelInk.copy(alpha = 0.90f), style = Stroke(cw * 0.020f, cap = StrokeCap.Round))
    drawPath(played, Color.White, style = Stroke(cw * 0.010f, cap = StrokeCap.Round))
    drawCrosshair(edge.anchor, cw * CROSSHAIR_R)
}

private fun DrawScope.drawCrosshair(center: Offset, radius: Float) {
    val sw = radius * 0.2f
    drawCircle(PanelInk, radius, center, style = Stroke(sw))
    drawCircle(Color.White, radius * 0.72f, center, style = Stroke(sw * 0.7f))
    drawCircle(PanelInk, radius * 0.5f, center, style = Stroke(sw * 0.9f))
    drawCircle(PanelInk, radius * 0.2f, center)
    val reach = radius * 1.18f
    val cut = radius * 0.5f
    val line = sw * 0.45f
    drawLine(PanelInk, Offset(center.x - reach, center.y), Offset(center.x - cut, center.y), line)
    drawLine(PanelInk, Offset(center.x + cut, center.y), Offset(center.x + reach, center.y), line)
    drawLine(PanelInk, Offset(center.x, center.y - reach), Offset(center.x, center.y - cut), line)
    drawLine(PanelInk, Offset(center.x, center.y + cut), Offset(center.x, center.y + reach), line)
}
