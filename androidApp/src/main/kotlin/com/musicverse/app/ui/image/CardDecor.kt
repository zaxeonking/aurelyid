package com.musicverse.app.ui.image

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import com.musicverse.shared.history.ListenerTitle
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

// Hiasan per gelar; padanan remotion/src/card.js. Digambar di atas isi kartu, bentuk kartu tidak berubah.

internal val Gold = Color(0xFFFFD45A)

internal fun DrawScope.gem(x: Float, y: Float, r: Float, c: Color) {
    val p = Path().apply { moveTo(x, y - r); lineTo(x + r * 0.7f, y); lineTo(x, y + r); lineTo(x - r * 0.7f, y); close() }
    drawPath(p, c)
    drawPath(p, Color.White, style = Stroke(1f))
}

/** Mahkota dengan alas berpusat di (x, y), lebar 72 satuan. */
internal fun DrawScope.crown(x: Float, y: Float, jewel: Color) = translate(x, y) {
    drawPath(svg("M-30 4L-36 -26L-15 -10L0 -36L15 -10L36 -26L30 4Z"), Gold)
    drawRect(Color(0xFFE59A00), Offset(-30f, 5f), Size(60f, 8f))
    gem(0f, -8f, 9f, jewel)
}

/** Sayap kiri berpangkal di (0, 0), menjulur sekitar 38 satuan ke luar. */
internal fun DrawScope.wing(c: Color, t: Float, feathers: Int) = repeat(feathers) { k ->
    rotate(sin(t * 2.5f - k * 0.5f) * 4f, Offset.Zero) {
        val y = k * 12f
        val p = Path().apply {
            moveTo(2f, -18f + y)
            quadraticTo(-22f, -30f + k * 11f, -38f + k * 5f, -48f + k * 17f)
            quadraticTo(-24f, -12f + k * 11f, 2f, -6f + y)
            close()
        }
        drawPath(p, c, alpha = 0.95f - k * 0.13f)
    }
}

@Composable
fun Modifier.titleCardDecor(title: ListenerTitle): Modifier {
    val time = rememberFxTime()
    val c = title.tint()
    return this.drawWithContent {
        drawContent()
        val u = size.width / 340f
        scale(u, u, Offset.Zero) { cardDecor(title.ordinal, c, time.value, 340f, this@drawWithContent.size.height / u) }
    }
}

private fun DrawScope.cardDecor(i: Int, c: Color, t: Float, w: Float, h: Float) {
    val o = Offset.Zero
    val perimeter = 2 * (w + h) - 8 * 36f + 2 * PI.toFloat() * 36f
    fun runner(color: Color, width: Float, on: Float, off: Float, speed: Float) {
        val k = perimeter / 1000f
        drawRoundRect(color, o, Size(w, h), CornerRadius(36f), style = Stroke(width, pathEffect = dash(on * k, off * k, t * speed * k)))
    }
    fun corners(draw: DrawScope.() -> Unit) {
        listOf(Triple(0f, 0f, 1f to 1f), Triple(w, 0f, -1f to 1f), Triple(0f, h, 1f to -1f), Triple(w, h, -1f to -1f))
            .forEach { (x, y, s) -> translate(x, y) { scale(s.first, s.second, o) { draw() } } }
    }
    // diperkecil supaya muat di tepi layar
    fun sides(draw: DrawScope.() -> Unit) {
        translate(0f, h / 2) { scale(0.6f, 0.6f, o) { draw() } }
        translate(w, h / 2) { scale(-0.6f, 0.6f, o) { draw() } }
    }
    when (i) {
        0 -> runner(Color.White, 2f, 60f, 940f, 120f)
        1 -> repeat(4) { k ->
            val p = (t * 0.35f + k * 0.25f) % 1f
            val x = 24f + k * 95f
            val y = 6f - p * 30f
            val a = sin(p * PI.toFloat())
            drawCircle(c, 4f, Offset(x, y), alpha = a)
            drawLine(c, Offset(x + 3f, y), Offset(x + 3f, y - 14f), 2f, alpha = a)
        }
        2 -> repeat(22) { k -> drawRoundRect(c, Offset(38f + k * 12f, h + 2f), Size(7f, 6f + abs(sin(t * 5f + k * 0.8f)) * 12f), CornerRadius(3f), alpha = 0.85f) }
        3 -> corners {
            drawPath(svg("M-8 40V16Q-8 -8 16 -8H40"), c, style = Stroke(3f + sin(t * 4f)))
            drawCircle(c, 4f, Offset(4f, 4f))
        }
        4 -> listOf(-6f, h + 6f).forEachIndexed { row, y ->
            val p = Path()
            repeat(29) { j ->
                val py = y + sin(t * 6f + j * 0.9f + row * 3) * (if (j % 7 < 3) 8f else 3f)
                if (j == 0) p.moveTo(30f, py) else p.lineTo(30f + j * 10f, py)
            }
            drawPath(p, c, style = Stroke(3f))
        }
        5 -> {
            listOf(5f, 10f).forEachIndexed { k, g ->
                drawRoundRect(c, Offset(-g, -g), Size(w + g * 2, h + g * 2), CornerRadius(36f + g), alpha = 0.5f + 0.5f * sin(t * 3f - k * 1.5f), style = Stroke(3f - k))
            }
            corners { gem(2f, 2f, 11f, c) }
        }
        6 -> {
            repeat(24) { k -> drawLine(c, Offset(30f + k * 12.2f, -4f), Offset(30f + k * 12.2f, if (k % 4 == 0) -16f else -10f), 3f, alpha = if ((t * 8f).toInt() % 24 == k) 1f else 0.35f) }
            sides {
                drawPath(svg("M-10 26L-2 -30H6L14 26Z"), c, style = Stroke(3f))
                rotate(sin(t * 5f) * 22f, Offset(2f, 20f)) { drawLine(Color.White, Offset(2f, 20f), Offset(2f, -22f), 2f) }
            }
        }
        7 -> {
            corners {
                drawPath(svg("M-10 56Q-14 -14 56 -10Q22 2 12 12Q2 22 -10 56Z"), c)
                gem(10f, 10f, 9f, Color(0xFFE59A00))
            }
            gem(w / 2, 0f, 16f, c)
            runner(Color.White, 4f, 40f, 460f, 200f)
        }
        8 -> {
            runner(c, 5f, 120f, 380f, 260f)
            corners {
                rotate(t * 120f, Offset(2f, 2f)) {
                    drawCircle(Color(0xFF17070B), 20f, Offset(2f, 2f))
                    drawCircle(c, 20f, Offset(2f, 2f), style = Stroke(3f))
                    drawPath(svg("M-12 2A14 14 0 0 1 2 -12M16 2A14 14 0 0 1 2 16"), c, style = Stroke(2f))
                    drawCircle(c, 6f, Offset(2f, 2f))
                }
            }
        }
        9 -> {
            sides { listOf(-22f, 0f, 22f).forEachIndexed { k, y -> drawCircle(c, 17f, Offset(-6f - (k % 2) * 10f + sin(t * 2f + k) * 3f, y), style = Stroke(3f)) } }
            corners { gem(2f, 2f, 12f, c) }
            runner(Color.White, 2f, 30f, 220f, 100f)
        }
        10 -> {
            sides {
                wing(c, t, 3)
                repeat(3) { k ->
                    val p = (t * 0.8f + k / 3f) % 1f
                    val x = -8f - p * 24f
                    drawPath(Path().apply { moveTo(x, -26f); quadraticTo(x - 14f, 0f, x, 26f) }, Color.White, alpha = 1f - p, style = Stroke(2f))
                }
            }
            runner(c, 5f, 90f, 410f, 300f)
        }
        11 -> {
            sides { wing(c, t, 4) }
            corners { gem(0f, 0f, 16f, c) }
            gem(w / 2, -2f, 20f, c)
            runner(Color.White, 4f, 14f, 111f, 160f)
        }
        12, 13 -> {
            sides { wing(c, t, 4) }
            crown(w / 2, -6f + sin(t * 2f) * 2f, c)
            if (i == 12) {
                corners { gem(0f, 0f, 13f, Gold) }
                repeat(26) { k ->
                    val p = (t * 0.3f + k * 0.137f) % 1f
                    drawCircle(c, 1.8f, Offset(10f + (k * 83) % 320, -4f + p * h), alpha = sin(p * PI.toFloat()))
                }
                runner(c, 5f, 200f, 300f, 180f)
            } else {
                listOf(-13f, 11f).forEachIndexed { k, angle ->
                    translate(w / 2, h / 2) {
                        rotate(angle, o) {
                            val ry = 52f + k * 14f
                            drawOval(c, Offset(-190f, -ry), Size(380f, ry * 2), alpha = 0.55f, style = Stroke(2f, pathEffect = dash(380f, 120f, t * (120f + k * 70f))))
                            val a = t * (1.4f + k * 0.5f)
                            drawCircle(Color.White, 6f, Offset(190f * cos(a), ry * sin(a)))
                        }
                    }
                }
            }
        }
        else -> {
            sides {
                wing(Gold, t, 5)
                wing(Color(0xFFFFFBE6), t + 0.7f, 3)
            }
            crown(w / 2, -6f, Color(0xFFE879F9))
            corners { gem(0f, 0f, 16f, Gold) }
            listOf(Color(0xFF22D3EE), Color(0xFFE879F9), Color(0xFFFDE68A)).forEachIndexed { k, color ->
                val f = perimeter / 1000f
                drawRoundRect(color, o, Size(w, h), CornerRadius(36f), style = Stroke(6f, pathEffect = dash(180f * f, 820f * f, (t + k * 1.515f) * 220f * f)))
            }
            translate(w / 2, h + 4f) { scale(0.6f, 0.6f, o) { drawPath(svg("M0 0C-12 -20 -40 -22 -40 0S-12 20 0 0S40 -22 40 0S12 20 0 0Z"), Gold, style = Stroke(9f)) } }
        }
    }
    if (i > 2) listOf(Offset(-8f, 50f), Offset(w + 8f, 70f), Offset(80f, h + 14f), Offset(290f, -16f)).forEachIndexed { k, p ->
        star(p.x, p.y, 9f, c.copy(alpha = sin(t * 3f + k * 1.8f).coerceAtLeast(0f)))
    }
}
