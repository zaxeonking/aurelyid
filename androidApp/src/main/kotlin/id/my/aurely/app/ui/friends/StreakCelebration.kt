package id.my.aurely.app.ui.friends

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import id.my.aurely.app.R
import id.my.aurely.app.designsystem.Bloub
import id.my.aurely.app.designsystem.BloubMood
import id.my.aurely.app.designsystem.Season
import id.my.aurely.app.designsystem.currentSeason
import id.my.aurely.app.designsystem.MvTheme
import id.my.aurely.app.designsystem.StreakTier
import id.my.aurely.app.designsystem.drawStreakFlame
import id.my.aurely.app.designsystem.flamePhase
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private const val PREFS = "mv_streak_seen"
private const val LENGTH_MS = 3000

/**
 * Tampil sekali tiap tingkat (3, 10, 30, 100, 200, lalu tiap kelipatan 100) per rangkaian streak. `replay` memutar ulang lewat ketukan api.
 */
@Composable
internal fun StreakCelebrationGate(fid: String, name: String, count: Long, startDay: Long, replay: Boolean, onReplayDone: () -> Unit) {
    val context = LocalContext.current
    var show by remember(fid) { mutableStateOf(false) }
    LaunchedEffect(fid, count) {
        if (count <= 0) return@LaunchedEffect
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val key = "$fid:$startDay"
        // Sesudah 200, tiap kelipatan 100 (300, 400, ...) dirayakan lagi.
        val tier = if (count >= 200) count / 100 * 100 else StreakTier.of(count).days
        if (prefs.getLong(key, 0L) < tier) {
            prefs.edit().putLong(key, tier).apply()
            show = true
        }
    }
    if (count > 0 && (show || replay)) {
        StreakCelebration(name, count) {
            show = false
            onReplayDone()
        }
    }
}

@Composable
private fun StreakCelebration(name: String, count: Long, onClose: () -> Unit) {
    val tier = StreakTier.of(count)
    val reduce = MvTheme.motion.reduce
    // Gaya ganti tiap perayaan: 3, 10, 30, 100, 200 berurutan; 300 ke atas berputar.
    val style = if (count >= 300) (count / 100 % 5).toInt() else tier.ordinal
    val time = remember { Animatable(if (reduce) 1f else 0f) }
    val phase = flamePhase()
    val measurer = rememberTextMeasurer()
    val number = remember(count) { measurer.measure("$count", TextStyle(fontSize = 56.sp, fontWeight = FontWeight.Black)) }
    LaunchedEffect(Unit) { time.animateTo(1f, tween(LENGTH_MS, easing = LinearEasing)) }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color(0xE6100C1C)).clickable(onClick = onClose)) {
            Canvas(Modifier.fillMaxSize()) {
                val ms = time.value * LENGTH_MS
                scene(tier, ms, phase.value, reduce, style)
                if (ms > 1100f) holidayFall(currentSeason, phase.value)
                ribbon(tier, number, span(ms, 1700f, 2100f))
            }
            Column(
                Modifier.align(Alignment.BottomCenter).systemBarsPadding().padding(start = 32.dp, end = 32.dp, bottom = 96.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.graphicsLayer { translationY = -abs(sin(phase.value * 4f * PI.toFloat())) * 10.dp.toPx() }) {
                    // Hari besar: Bloub pakai topi musiman (mode playful), bukan pakaian tingkat.
                    val holiday = currentSeason != Season.None
                    Bloub(BloubMood.Idle, size = 96.dp, body = tier.top, eye = Color.White, playful = holiday, tappable = false)
                    if (!holiday) Canvas(Modifier.size(96.dp)) { outfit(style, tier) }
                }
                BasicText(
                    stringResource(
                        when (currentSeason) {
                            Season.Santa -> R.string.streak_title_christmas
                            Season.Party -> R.string.streak_title_newyear
                            Season.Heart -> R.string.streak_title_valentine
                            Season.Flag -> R.string.streak_title_independence
                            Season.Imlek -> R.string.streak_title_imlek
                            Season.Lebaran -> R.string.streak_title_lebaran
                            Season.Halloween -> R.string.streak_title_halloween
                            Season.None -> R.string.streak_title
                        },
                    ),
                    style = TextStyle(color = tier.bottom, fontSize = 20.sp, fontWeight = FontWeight.Bold),
                )
                BasicText(
                    stringResource(R.string.streak_message, name, count.toInt()),
                    Modifier.padding(top = 8.dp),
                    style = TextStyle(color = Color.White.copy(alpha = 0.75f), fontSize = 14.sp, textAlign = TextAlign.Center),
                )
            }
        }
    }
}

/** Hiasan yang turun di hari besar: salju, kembang api, hati, bendera, lampion, ketupat, kelelawar. */
private fun DrawScope.holidayFall(season: Season, phase: Float) {
    if (season == Season.None) return
    val r = 7.dp.toPx()
    for (i in 0 until 18) {
        val f = (phase + i * 0.618f) % 1f
        val x = size.width * ((i * 0.381f) % 1f) + sin(f * 6.28f + i) * r
        val y = size.height * f
        val alpha = sin(f * PI.toFloat()) * 0.85f
        fun poly(color: Color, vararg xy: Float) {
            val path = Path().apply {
                moveTo(x + xy[0] * r, y + xy[1] * r)
                for (k in 2 until xy.size step 2) lineTo(x + xy[k] * r, y + xy[k + 1] * r)
                close()
            }
            drawPath(path, color.copy(alpha = alpha))
        }
        when (season) {
            Season.Santa -> drawCircle(Color.White.copy(alpha = alpha), r * (0.3f + i % 3 * 0.15f), Offset(x, y))
            // Percikan kembang api.
            Season.Party -> for (k in 0 until 6) {
                val a = k * 1.047f
                val color = if (i % 2 == 0) Color(0xFFFFC93C) else Color(0xFF6FD6FF)
                drawCircle(color.copy(alpha = alpha), r * 0.18f, Offset(x + cos(a) * r * f * 2f, y + sin(a) * r * f * 2f))
            }
            Season.Heart -> poly(Color(0xFFFF6B8A), 0f, 1f, -1f, -0.1f, -0.8f, -0.8f, -0.3f, -0.8f, 0f, -0.4f, 0.3f, -0.8f, 0.8f, -0.8f, 1f, -0.1f)
            Season.Flag -> {
                poly(Color(0xFFE53935), -1f, -0.7f, 1f, -0.7f, 1f, 0f, -1f, 0f)
                poly(Color.White, -1f, 0f, 1f, 0f, 1f, 0.7f, -1f, 0.7f)
            }
            Season.Imlek -> {
                drawOval(Color(0xFFE53935).copy(alpha = alpha), Offset(x - r, y - r * 0.75f), Size(r * 2f, r * 1.5f))
                poly(Color(0xFFFFC93C), -0.4f, -1f, 0.4f, -1f, 0.4f, -0.7f, -0.4f, -0.7f)
                poly(Color(0xFFFFC93C), -0.4f, 0.7f, 0.4f, 0.7f, 0.4f, 1f, -0.4f, 1f)
            }
            // Ketupat.
            Season.Lebaran -> {
                poly(Color(0xFF7BC47F), 0f, -1f, 1f, 0f, 0f, 1f, -1f, 0f)
                poly(Color(0xFFD9E86B), 0f, -0.5f, 0.5f, 0f, 0f, 0.5f, -0.5f, 0f)
            }
            // Kelelawar.
            Season.Halloween -> poly(Color(0xFFFF8A1F), 0f, -0.2f, 0.5f, -0.6f, 1.4f, -0.3f, 0.9f, 0f, 0.8f, 0.5f, 0f, 0.3f, -0.8f, 0.5f, -0.9f, 0f, -1.4f, -0.3f, -0.5f, -0.6f)
            Season.None -> Unit
        }
    }
}

private fun span(ms: Float, from: Float, to: Float) = ((ms - from) / (to - from)).coerceIn(0f, 1f)

private fun DrawScope.scene(tier: StreakTier, ms: Float, phase: Float, reduce: Boolean, style: Int) {
    val center = Offset(size.width / 2f, size.height * 0.4f)
    val flame = size.width * 0.46f

    val ground = Offset(center.x, center.y + flame * 0.6f)

    // 1. Petir sewarna tingkat menyambar dari atas ke lantai.
    if (!reduce && ms < 520f) {
        bolt(Offset(center.x, 0f), ground, (ms / 45f).toInt(), span(ms, 0f, 220f), 1f - span(ms, 320f, 520f), tier.bottom, 1.3f)
    }

    // 2. Dua cincin hentakan di lantai.
    for (delay in listOf(220f, 420f)) {
        val ring = span(ms, delay, delay + 560f)
        if (!reduce && ring > 0f && ring < 1f) {
            val rw = size.width * 1.2f * ring
            drawOval(
                tier.core.copy(alpha = 1f - ring),
                Offset(ground.x - rw / 2f, ground.y - rw * 0.14f),
                Size(rw, rw * 0.28f),
                style = Stroke(6.dp.toPx() * (1f - ring) + 1f),
            )
        }
    }

    // Bola listrik naik dari lantai, membesar, lalu pecah jadi bara.
    if (!reduce && ms > 250f && ms < 1150f) {
        val up = span(ms, 250f, 650f)
        val orb = Offset(center.x, ground.y + (center.y - ground.y) * up)
        val r = flame * (0.08f + 0.12f * span(ms, 650f, 1100f))
        drawCircle(Brush.radialGradient(listOf(tier.bottom, Color.Transparent), orb, r * 3f), r * 3f, orb)
        drawCircle(Color.White, r, orb)
        val seed = (ms / 60f).toInt()
        for (i in 0 until 3) {
            val angle = seed * 1.3f + i * 2.1f
            bolt(orb, Offset(orb.x + cos(angle) * r * 3.2f, orb.y + sin(angle) * r * 3.2f), seed + i, 1f, 0.9f, tier.bottom, 0.3f)
        }
    }
    val burst = span(ms, 1100f, 1600f)
    if (!reduce && burst > 0f && burst < 1f) {
        // Satu kilatan saja, supaya tidak berkedip-kedip.
        drawRect(tier.core.copy(alpha = 0.3f * (1f - burst)))
        for (i in 0 until 30) {
            val d = flame * burst * (0.6f + (i % 5) * 0.2f)
            drawCircle(tier.core.copy(alpha = 1f - burst), (2 + i % 3).dp.toPx(), Offset(center.x + cos(i * 2.4f) * d, center.y + sin(i * 2.4f) * d))
        }
    }

    // 3. Cahaya dan sinar berputar.
    val glow = span(ms, 1100f, 1500f)
    if (glow > 0f) {
        val radius = size.width * 0.62f
        drawCircle(Brush.radialGradient(listOf(tier.bottom.copy(alpha = 0.55f * glow), Color.Transparent), center, radius), radius, center)
        rotate(phase * 30f, center) {
            for (i in 0 until 12) {
                rotate(i * 30f, center) {
                    val ray = Path().apply {
                        moveTo(center.x, center.y)
                        lineTo(center.x - 16.dp.toPx(), center.y - radius)
                        lineTo(center.x + 16.dp.toPx(), center.y - radius)
                        close()
                    }
                    drawPath(ray, Brush.radialGradient(listOf(tier.core.copy(alpha = 0.22f * glow), Color.Transparent), center, radius))
                }
            }
        }
    }

    // 4. Api muncul memantul.
    val pop = span(ms, 1100f, 1700f)
    if (pop > 0f) {
        val p = pop - 1f
        val s = 1f + 2.7f * p * p * p + 1.7f * p * p
        val w = flame * s
        val h = flame * 1.25f * s
        drawStreakFlame(tier, phase, Offset(center.x - w / 2f, center.y + flame * 0.6f - h), w, h, layered = true)
        // Bara berpijar yang naik.
        for (i in 0 until 26) {
            val rise = (phase * (1 + i % 2) + i * 0.137f) % 1f
            val x = center.x + sin(i * 2.4f) * flame * 0.95f + sin(rise * 9f + i) * 8.dp.toPx()
            val y = center.y + flame * 0.5f - rise * flame * 1.9f
            val dot = (2 + i % 3).dp.toPx() * (1f - rise)
            drawCircle(tier.bottom.copy(alpha = 0.3f * (1f - rise) * pop), dot * 2.6f, Offset(x, y))
            drawCircle(tier.core.copy(alpha = (1f - rise) * pop), dot, Offset(x, y))
        }
    }

    if (!reduce && ms > 1600f && style != 4) extras(tier, style, center, flame, phase)

    // 5. Listrik terus hidup: busur yang mengelilingi api dan sambaran dari tepi layar.
    if (!reduce && ms > 1600f && style == 4) {
        val seed = (phase * 18f).toInt()
        for (i in 0 until 3) {
            val start = phase * 2f * PI.toFloat() * (if (i == 1) -1 else 1) + i * 2.1f
            val rx = flame * (0.68f + i * 0.09f)
            val arc = Path()
            for (j in 0..10) {
                val angle = start + j * 0.17f
                val jitter = 1f + 0.13f * sin(j * 5.7f + seed * 3.1f + i)
                val x = center.x + cos(angle) * rx * jitter
                val y = center.y + sin(angle) * rx * 1.1f * jitter
                if (j == 0) arc.moveTo(x, y) else arc.lineTo(x, y)
            }
            electric(arc, tier.bottom, 0.9f, 0.7f)
        }
        val window = (phase * 6f).toInt()
        val local = phase * 6f - window
        if (window % 2 == 0) {
            val left = window % 4 == 0
            val from = Offset(if (left) 0f else size.width, size.height * (0.08f + window * 0.09f))
            val to = Offset(center.x + (if (left) -1f else 1f) * flame * 0.45f, center.y + (window - 2) * 14.dp.toPx())
            bolt(from, to, seed + window * 31, span(local, 0f, 0.4f), 1f - span(local, 0.5f, 1f), tier.bottom, 0.7f)
        }
    }
}

/** Hiasan sekitar api: 0 bara saja, 1 not musik naik, 2 bola mengorbit, 3 kembang api. */
private fun DrawScope.extras(tier: StreakTier, style: Int, center: Offset, flame: Float, phase: Float) {
    when (style) {
        1 -> for (i in 0 until 8) {
            val rise = (phase + i * 0.125f) % 1f
            val at = Offset(center.x + (if (i % 2 == 0) -1f else 1f) * flame * (0.6f + (i % 3) * 0.12f), center.y + flame * (0.6f - rise * 1.5f))
            val color = tier.core.copy(alpha = 1f - rise)
            val r = 5.dp.toPx()
            drawCircle(color, r, at)
            drawLine(color, Offset(at.x + r * 0.8f, at.y), Offset(at.x + r * 0.8f, at.y - r * 4f), 2.dp.toPx())
            drawLine(color, Offset(at.x + r * 0.8f, at.y - r * 4f), Offset(at.x + r * 2.4f, at.y - r * 3f), 2.dp.toPx())
        }
        2 -> for (i in 0 until 9) {
            val angle = phase * 2f * PI.toFloat() + i * 2f * PI.toFloat() / 9f
            val at = Offset(center.x + cos(angle) * flame * 0.9f, center.y + sin(angle) * flame * 0.3f)
            drawCircle(tier.bottom.copy(alpha = 0.35f), 12.dp.toPx(), at)
            drawCircle(tier.core, 4.dp.toPx(), at)
        }
        3 -> for (burst in 0 until 3) {
            val life = (phase + burst / 3f) % 1f
            val at = Offset(center.x + (burst - 1) * flame * 0.75f, center.y - flame * (if (burst == 1) 1f else 0.55f))
            for (i in 0 until 14) {
                val angle = i * 2f * PI.toFloat() / 14f
                val far = flame * 0.35f * life
                drawLine(
                    tier.core.copy(alpha = 1f - life),
                    Offset(at.x + cos(angle) * far * 0.7f, at.y + sin(angle) * far * 0.7f),
                    Offset(at.x + cos(angle) * far, at.y + sin(angle) * far),
                    3.dp.toPx(), StrokeCap.Round,
                )
            }
        }
    }
}

/** Pakaian Bloub: 0 polos, 1 headphone, 2 topi pesta, 3 mahkota, 4 helm ksatria. */
private fun DrawScope.outfit(style: Int, tier: StreakTier) {
    val s = size.minDimension
    val gold = Color(0xFFFFC93C)
    fun shape(color: Color, vararg xy: Float) {
        val path = Path().apply {
            moveTo(xy[0] * s, xy[1] * s)
            for (i in 2 until xy.size step 2) lineTo(xy[i] * s, xy[i + 1] * s)
            close()
        }
        drawPath(path, color)
    }
    when (style) {
        1 -> {
            val dark = Color(0xFF2A2438)
            drawArc(dark, 180f, 180f, false, Offset(0.1f * s, 0.1f * s), Size(0.8f * s, 0.7f * s), style = Stroke(0.06f * s))
            for (x in listOf(0.04f, 0.82f)) drawRoundRect(dark, Offset(x * s, 0.4f * s), Size(0.14f * s, 0.24f * s), CornerRadius(0.06f * s))
        }
        2 -> {
            shape(tier.core, 0.34f, 0.24f, 0.52f, -0.14f, 0.68f, 0.24f)
            drawCircle(gold, 0.06f * s, Offset(0.52f * s, -0.14f * s))
        }
        3 -> shape(gold, 0.28f, 0.26f, 0.24f, -0.02f, 0.39f, 0.11f, 0.5f, -0.08f, 0.61f, 0.11f, 0.76f, -0.02f, 0.72f, 0.26f)
        4 -> {
            drawArc(gold, 180f, 180f, true, Offset(0.2f * s, 0.06f * s), Size(0.6f * s, 0.52f * s))
            shape(Color.White, 0.5f, 0.08f, 0.62f, -0.16f, 0.8f, -0.08f, 0.64f, 0f)
            drawCircle(tier.top, 0.045f * s, Offset(0.5f * s, 0.2f * s))
        }
    }
}

/** Pita bertingkat berisi jumlah hari, menempel di bawah api. */
private fun DrawScope.ribbon(tier: StreakTier, number: TextLayoutResult, show: Float) {
    if (show <= 0f) return
    val mid = Offset(size.width / 2f, size.height * 0.4f + size.width * 0.46f * 0.6f)
    val half = (number.size.width / 2f + 28.dp.toPx()) * show
    val high = 22.dp.toPx()
    for (side in listOf(-1f, 1f)) {
        val tail = Path().apply {
            moveTo(mid.x + side * half * 0.8f, mid.y - high * 0.5f)
            lineTo(mid.x + side * (half + 34.dp.toPx() * show), mid.y - high * 0.5f)
            lineTo(mid.x + side * (half + 18.dp.toPx() * show), mid.y + high * 0.4f)
            lineTo(mid.x + side * (half + 34.dp.toPx() * show), mid.y + high * 1.3f)
            lineTo(mid.x + side * half * 0.8f, mid.y + high * 1.3f)
            close()
        }
        drawPath(tail, tier.top.copy(alpha = 0.65f * show))
    }
    drawRoundRect(tier.top, Offset(mid.x - half, mid.y - high), Size(half * 2f, high * 2f), CornerRadius(10.dp.toPx()), alpha = show)
    val at = Offset(mid.x - number.size.width / 2f, mid.y - number.size.height / 2f)
    drawText(number, Color.White.copy(alpha = show), at)
}

private fun DrawScope.electric(path: Path, color: Color, alpha: Float, scale: Float) {
    drawPath(path, color.copy(alpha = 0.3f * alpha), style = Stroke(16.dp.toPx() * scale, cap = StrokeCap.Round))
    drawPath(path, color.copy(alpha = 0.7f * alpha), style = Stroke(7.dp.toPx() * scale, cap = StrokeCap.Round))
    drawPath(path, Color.White.copy(alpha = alpha), style = Stroke(2.5.dp.toPx() * scale, cap = StrokeCap.Round))
}

/** Petir zigzag dari `from` ke `to` dengan satu cabang. */
private fun DrawScope.bolt(from: Offset, to: Offset, seed: Int, grow: Float, alpha: Float, color: Color, scale: Float) {
    if (alpha <= 0f) return
    val steps = 11
    val dx = to.x - from.x
    val dy = to.y - from.y
    val length = kotlin.math.sqrt(dx * dx + dy * dy).coerceAtLeast(1f)
    val path = Path().apply { moveTo(from.x, from.y) }
    for (i in 1..(steps * grow).toInt()) {
        val k = i / steps.toFloat()
        val jitter = if (i == steps) 0f else sin(i * 7.3f + seed * 2.1f) * 30.dp.toPx() * scale
        val x = from.x + dx * k - dy / length * jitter
        val y = from.y + dy * k + dx / length * jitter
        path.lineTo(x, y)
        if (i == 5) {
            val side = if (seed % 2 == 0) 1f else -1f
            path.lineTo(x + side * 34.dp.toPx() * scale, y + 26.dp.toPx() * scale)
            path.lineTo(x + side * 40.dp.toPx() * scale, y + 62.dp.toPx() * scale)
            path.moveTo(x, y)
        }
    }
    electric(path, color, alpha, scale)
}
