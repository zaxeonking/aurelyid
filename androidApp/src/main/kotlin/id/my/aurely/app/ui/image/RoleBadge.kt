package id.my.aurely.app.ui.image

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.my.aurely.app.R
import id.my.aurely.app.roles.AccountRole
import kotlin.math.max
import kotlin.math.sin

internal val AccountRole.main: Color get() = if (this == AccountRole.Admin) Color(0xFFFF4D6D) else Color(0xFFA66BFF)
internal val AccountRole.deep: Color get() = if (this == AccountRole.Admin) Color(0xFFB80F3A) else Color(0xFF4C14C9)
internal val AccountRole.light: Color get() = if (this == AccountRole.Admin) Color(0xFFFFC2B0) else Color(0xFFE3D0FF)
private val AccountRole.ring: Color get() = if (this == AccountRole.Admin) Color(0xFFFFB49A) else light

internal fun AccountRole.labelRes(): Int = when (this) {
    AccountRole.Admin -> R.string.role_admin
    AccountRole.Collaborator -> R.string.role_collaborator
}

private fun svg(data: String): Path = PathParser().parsePathString(data).toPath()

private val NotePath = svg("M-13 17V-25L0 -10L27 -30V11H20V-14L0 1L-6 -7V17Z")
private val PeoplePath = svg("M-42 22Q-42 7 -27 7T-13 22ZM13 22Q13 7 27 7T42 22ZM-21 25Q-21 2 0 2T21 25Z")
private val CrownPath = svg("M-38 6L-46 -28L-20 -12L0 -42L20 -12L46 -28L38 6Z")
private val GemPath = svg("M0 -20L9 -9L0 3L-9 -9Z")
private val ShieldPath = svg("M-18 -16H18V4Q14 16 0 22Q-14 16 -18 4Z")
private val StarPath = svg("M0 -10L3 -3H10L4 1.5L6.5 9L0 4.5L-6.5 9L-4 1.5L-10 -3H-3Z")
private val WingPaths = List(3) { k ->
    svg("M-48 ${-22 + k * 24}L${-108 + k * 14} ${-46 + k * 30}L${-88 + k * 16} ${-14 + k * 27}L-48 ${k * 24}Z")
}
private val OrbitBack = svg("M-112 0A112 30 0 0 1 112 0")
private val OrbitFront = svg("M-112 0A112 30 0 0 0 112 0")

internal fun DrawScope.movingDash(path: Path, color: Color, width: Float, on: Float, off: Float, offset: Float) {
    val k = PathMeasure().apply { setPath(path, false) }.length / 1000f
    if (k <= 0f) return
    drawPath(
        path,
        color,
        style = Stroke(width, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(on * k, off * k), offset * k)),
    )
}

internal fun DrawScope.roleSpark(x: Float, y: Float, r: Float, color: Color, alpha: Float = 1f) {
    val p = Path().apply {
        moveTo(x, y - r)
        quadraticTo(x, y, x + r, y)
        quadraticTo(x, y, x, y + r)
        quadraticTo(x, y, x - r, y)
        quadraticTo(x, y, x, y - r)
        close()
    }
    drawPath(p, color, alpha = alpha.coerceIn(0f, 1f))
}

internal fun DrawScope.roleCrown(gem: Color, alpha: Float = 1f) {
    drawPath(CrownPath, Color(0xFFFFD9A0), alpha = alpha)
    drawPath(CrownPath, Color(0xFFFFF1D6), alpha = alpha, style = Stroke(2f, join = StrokeJoin.Round))
    drawRoundRect(Color(0xFFF0A878), Offset(-38f, 7f), Size(76f, 10f), CornerRadius(4f), alpha = alpha)
    drawPath(GemPath, gem, alpha = alpha)
    drawPath(GemPath, Color.White, alpha = alpha, style = Stroke(1f))
}

internal fun DrawScope.rolePeople(color: Color, alpha: Float = 1f) {
    drawCircle(color, 9f, Offset(-27f, -6f), alpha)
    drawCircle(color, 9f, Offset(27f, -6f), alpha)
    drawCircle(color, 13f, Offset(0f, -15f), alpha)
    drawPath(PeoplePath, color, alpha = alpha)
}

private fun DrawScope.roleNote(color: Color) {
    drawOval(color, Offset(-27f, 9f), Size(20f, 16f))
    drawOval(color, Offset(7f, 3f), Size(20f, 16f))
    drawPath(NotePath, color)
}

internal fun DrawScope.roleIcon(role: AccountRole) {
    if (role == AccountRole.Admin) {
        translate(0f, 12f) { roleCrown(role.main) }
    } else {
        translate(0f, -3f) { rolePeople(Color.White) }
    }
}

private fun DrawScope.orbit(role: AccountRole, t: Float, path: Path) {
    rotate(-14f + sin(t * 1.2f) * 3f, Offset.Zero) {
        drawPath(path, role.main, style = Stroke(5f, cap = StrokeCap.Round))
        movingDash(path, Color.White, 3f, 90f, 1100f, -(t * 420f) % 1190f)
    }
}

private fun DrawScope.emblem(role: AccountRole, t: Float) {
    val admin = role == AccountRole.Admin
    val halo = 82f + sin(t * 3f) * 5f
    drawCircle(
        Brush.radialGradient(0.5f to role.deep.copy(alpha = 0.65f), 1f to Color.Transparent, center = Offset.Zero, radius = halo),
        halo,
        Offset.Zero,
    )
    listOf(1f, -1f).forEach { side ->
        scale(side, 1f, Offset.Zero) {
            WingPaths.forEachIndexed { k, wing ->
                rotate(sin(t * 2.4f - k * 0.6f) * 4f, Offset(-48f, 0f)) { drawPath(wing, role.main, alpha = 0.95f - k * 0.17f) }
            }
        }
    }
    orbit(role, t, OrbitBack)
    drawCircle(Color(0xFF120A1C), 60f, Offset.Zero)
    drawCircle(role.deep, 60f, Offset.Zero, alpha = 0.22f)
    drawCircle(role.ring, 62f, Offset.Zero, style = Stroke(7f))
    drawCircle(role.main, 52f, Offset.Zero, style = Stroke(2f))
    rotate(t * 93.6f % 360f, Offset.Zero) { drawArc(Color.White, 0f, 40f, false, Offset(-62f, -62f), Size(124f, 124f), style = Stroke(3f)) }
    translate(0f, sin(t * 3f) * 2f) { if (admin) roleNote(Color(0xFFFFF0F3)) else rolePeople(Color(0xFFEFE6FF)) }
    orbit(role, t, OrbitFront)
    translate(0f, -68f + sin(t * 2f) * 2.5f) {
        if (admin) roleCrown(role.main) else roleSpark(0f, 0f, 22f + sin(t * 4f) * 3f, role.light)
    }
    translate(0f, 62f) {
        if (admin) {
            drawPath(ShieldPath, Color(0xFF2A0712))
            drawPath(ShieldPath, role.ring, style = Stroke(3f))
        } else {
            drawCircle(Color(0xFF1A0B38), 19f, Offset.Zero)
            drawCircle(role.light, 19f, Offset.Zero, style = Stroke(3f))
        }
        scale(1f + sin(t * 5f) * 0.08f, Offset.Zero) { drawPath(StarPath, Color.White) }
    }
    listOf(Offset(-104f, -56f), Offset(108f, -48f), Offset(-96f, 48f), Offset(102f, 52f)).forEachIndexed { k, p ->
        roleSpark(p.x, p.y, 8f, role.main, max(0f, sin(t * 3.5f + k * 1.7f)))
    }
}

@Composable
internal fun RoleEmblem(role: AccountRole, size: Dp, modifier: Modifier = Modifier) {
    val time = rememberFxTime()
    Canvas(modifier.size(size)) {
        val u = this.size.width / 240f
        translate(this.size.width / 2, this.size.height / 2 + 12f * u) {
            scale(u, Offset.Zero) { emblem(role, time.value) }
        }
    }
}

@Composable
internal fun RoleIcon(role: AccountRole, size: Dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val u = this.size.width / 100f
        translate(this.size.width / 2, this.size.height / 2) { scale(u, Offset.Zero) { roleIcon(role) } }
    }
}

@Composable
internal fun RolePill(role: AccountRole, modifier: Modifier = Modifier, large: Boolean = false) {
    val time = rememberFxTime()
    Row(
        modifier
            .drawBehind {
                val corner = CornerRadius(size.height / 2)
                drawRoundRect(Color(0xFF1A0A22), cornerRadius = corner)
                drawRoundRect(role.main, cornerRadius = corner, style = Stroke(1.8.dp.toPx()))
                val outline = Path().apply {
                    addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, 0f, size.width, size.height, corner))
                }
                movingDash(outline, Color.White, 1.5.dp.toPx(), 120f, 880f, -(time.value * 300f) % 1000f)
                roleSpark(size.width - 2.dp.toPx(), size.height / 2, 5.dp.toPx(), role.light, 0.6f + sin(time.value * 4f) * 0.4f)
            }
            .padding(start = 8.dp, end = if (large) 16.dp else 12.dp, top = if (large) 5.dp else 2.dp, bottom = if (large) 5.dp else 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoleIcon(role, if (large) 22.dp else 16.dp)
        BasicText(
            stringResource(role.labelRes()),
            style = TextStyle(color = Color.White, fontSize = if (large) 13.sp else 11.sp, fontWeight = FontWeight.Bold),
            maxLines = 1,
        )
    }
}
