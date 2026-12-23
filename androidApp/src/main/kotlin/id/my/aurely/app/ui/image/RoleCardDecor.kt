package id.my.aurely.app.ui.image

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.dp
import id.my.aurely.app.roles.AccountRole
import kotlin.math.PI
import kotlin.math.sin

private val CardBase = Color(0xFF0D0713)

@Composable
internal fun Modifier.roleCardDecor(role: AccountRole): Modifier {
    val time = rememberFxTime()
    val shape = RoundedCornerShape(26.dp)
    return this
        .drawBehind {
            val pulse = 0.65f + sin(time.value * 3f) * 0.3f
            for (i in 1..5) {
                val grow = (i * 2).dp.toPx()
                drawRoundRect(
                    role.main.copy(alpha = 0.16f * pulse * (1f - i / 6f)),
                    Offset(-grow / 2, -grow / 2),
                    Size(size.width + grow, size.height + grow),
                    CornerRadius(26.dp.toPx() + grow / 2),
                    style = Stroke(grow),
                )
            }
        }
        .clip(shape)
        .drawWithContent {
            cardBackground(role, time.value)
            drawContent()
            val outline = Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, size.height, CornerRadius(26.dp.toPx()))) }
            drawPath(outline, role.main, style = Stroke(3.dp.toPx()))
            movingDash(outline, role.light, 4.dp.toPx(), 110f, 390f, -(time.value * 180f) % 1000f)
        }
}

/** Sayap di kiri label dan cincin orbit yang mengelilinginya, sesuai desain kartu. */
@Composable
internal fun Modifier.rolePillFlair(role: AccountRole): Modifier {
    val time = rememberFxTime()
    return drawWithContent {
        val t = time.value
        val u = size.height / 54f
        // Kepakan dua kali selama 1,2 detik, diulang tiap 4 detik.
        val phase = t % 4f
        val flap = if (phase < 1.2f) sin(phase / 1.2f * 4f * PI.toFloat()) * 16f else sin(t * 2f) * 2f
        listOf(false, true).forEach { right ->
            scale(if (right) -1f else 1f, 1f, center) {
                rotate(flap, Offset(20f * u, size.height / 2)) {
                    repeat(3) { k ->
                        val wing = Path().apply {
                            moveTo(20f * u, (14f + k * 13f) * u)
                            lineTo((-28f + k * 12f) * u, (-16f + k * 20f) * u)
                            lineTo((-22f + k * 15f) * u, (14f + k * 17f) * u)
                            lineTo(20f * u, (29f + k * 9f) * u)
                            close()
                        }
                        drawPath(wing, role.main, alpha = 0.95f - k * 0.2f)
                    }
                }
            }
        }
        wingFeathers(role, phase, u)
        drawContent()
        rotate(-7f + sin(t * 1.2f) * 2f, center) {
            val rx = size.width * 0.6f
            val ry = 36f * u
            val ring = Path().apply {
                addOval(androidx.compose.ui.geometry.Rect(center.x - rx, center.y - ry, center.x + rx, center.y + ry))
            }
            movingDash(ring, role.main.copy(alpha = 0.55f), 2f * u, 390f, 90f, -(t * 200f) % 480f)
        }
    }
}

/** Bulu rontok dari samping sayap, hanya sesudah kepakan. */
private fun DrawScope.wingFeathers(role: AccountRole, phase: Float, u: Float) {
    repeat(6) { k ->
        val p = (phase - 0.2f - k * 0.13f) / 1.7f
        if (p <= 0f || p >= 1f) return@repeat
        val side = if (k % 2 == 0) -1f else 1f
        val edge = if (k % 2 == 0) 0f else size.width
        val x = edge + side * (8f + (k / 2) * 8f) * u + sin(p * 3f * PI.toFloat() + k) * 6f * u
        val y = size.height * 0.35f + p * 70f * u
        val alpha = sin(p * PI.toFloat()).coerceIn(0f, 1f) * 0.85f
        translate(x, y) {
            rotate(sin(p * 4f * PI.toFloat() + k) * 45f, Offset.Zero) {
                scale(0.8f * u, Offset.Zero) {
                    val feather = Path().apply {
                        moveTo(0f, -10f)
                        quadraticTo(7f, -3f, 0f, 9f)
                        quadraticTo(-7f, -3f, 0f, -10f)
                        close()
                    }
                    drawPath(feather, role.light, alpha = alpha)
                    drawLine(role.main, Offset(0f, -8f), Offset(0f, 13f), strokeWidth = 1f, alpha = alpha)
                }
            }
        }
    }
}

private fun DrawScope.cardBackground(role: AccountRole, t: Float) {
    val w = size.width
    val h = size.height
    val u = w / 560f
    val v = h / 380f
    drawRect(CardBase)
    drawRect(
        Brush.linearGradient(
            0f to role.deep.copy(alpha = 0.35f),
            0.5f to CardBase,
            1f to role.deep.copy(alpha = 0.5f),
            start = Offset.Zero,
            end = Offset(w, h),
        ),
    )
    translate(w * 0.84f, h * 0.43f + sin(t * 1.5f) * 5f * v) {
        if (role == AccountRole.Admin) {
            rotate(12f, Offset.Zero) { scale(2.2f * u, Offset.Zero) { roleCrown(role.main, 0.16f) } }
        } else {
            scale(2.6f * u, Offset.Zero) { rolePeople(role.main, 0.16f) }
        }
    }
    repeat(2) { k ->
        val wave = Path().apply {
            moveTo(0f, (280f + k * 50f) * v)
            cubicTo(160f * u, (220f + sin(t * 1.4f + k) * 30f) * v, 360f * u, (400f + sin(t * 1.1f + k * 2f) * 30f) * v, w, (180f + k * 60f) * v)
        }
        drawPath(wave, role.main, alpha = if (k == 0) 0.4f else 0.1f, style = Stroke((2f + k * 7f) * u))
    }
    repeat(22) { k ->
        val p = (t * 0.18f + k * 0.137f) % 1f
        roleSpark((20f + (k * 97) % 520) * u, (380f - p * 370f) * v, (2f + k % 3) * u, role.light, sin(p * PI.toFloat()) * 0.8f)
    }
    val sweep = ((t * 0.45f) % 1.6f) * 900f - 270f
    val beam = Path().apply {
        moveTo(sweep * u, 0f)
        lineTo((sweep + 70f) * u, 0f)
        lineTo((sweep - 70f) * u, h)
        lineTo((sweep - 140f) * u, h)
        close()
    }
    drawPath(beam, Color.White, alpha = 0.07f)
}

