package com.musicverse.app.welcome

import androidx.compose.ui.text.style.TextAlign
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.*
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.ui.image.IdentityCard
import com.musicverse.app.ui.image.rememberDisplayProfile
import kotlinx.coroutines.delay
import kotlin.math.*
import kotlin.random.Random

private val Glow = Color(0xFF7A68A8)
private val Pieces = listOf(Color(0xFFC9C3DA), Color(0xFF7A68A8), Color(0xFFC9C3DA), Color.White)

/** "Hello!": piringan berputar, gelombang suara meledak, lalu kartu jatuh berpegas. Lanjut sendiri. */
@Composable
internal fun CardRevealPage(fallbackName: String, viewportHeight: Dp, onDone: () -> Unit) {
    val me = rememberDisplayProfile()
    val name = me?.name ?: fallbackName
    val reduce = MvTheme.motion.reduce
    val drop = remember { Animatable(if (reduce) 1f else 0f) }
    val burst = remember { Animatable(if (reduce) 1f else 0f) }
    val spin = rememberInfiniteTransition(label = "spin")
    val angle by spin.animateFloat(0f, 360f, infiniteRepeatable(tween(9000, easing = LinearEasing)), label = "angle")
    val done by rememberUpdatedState(onDone)
    val bits = remember { List(46) { Triple(Random.nextFloat() * 2f * PI.toFloat(), 0.45f + Random.nextFloat() * 0.6f, Random.nextInt(4)) } }
    LaunchedEffect(Unit) {
        delay(150)
        drop.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = 180f))
    }
    LaunchedEffect(Unit) {
        delay(380)
        burst.animateTo(1f, tween(1400, easing = LinearOutSlowInEasing))
    }
    LaunchedEffect(Unit) {
        delay(3600)
        done()
    }

    Box(Modifier.fillMaxWidth().height(maxOf(viewportHeight - 100.dp, 480.dp))) {
        Canvas(Modifier.fillMaxSize()) {
            val mid = Offset(size.width / 2, size.height * 0.56f)
            val r = size.width * 0.52f * drop.value
            drawCircle(Brush.radialGradient(listOf(Glow.copy(alpha = 0.28f), Color.Transparent), mid, size.width), size.width, mid)
            if (r > 0f) {
                for (i in 0..8) drawCircle(Glow.copy(alpha = 0.22f), r * (0.4f + i * 0.075f), mid, style = Stroke(1.dp.toPx()))
                if (!reduce) rotate(angle, mid) {
                    drawArc(Color.White.copy(alpha = 0.14f), 0f, 40f, false, Offset(mid.x - r, mid.y - r), Size(r * 2, r * 2), style = Stroke(5.dp.toPx()))
                }
            }
            // Konfeti berbentuk batang equalizer, menyebar dari tengah lalu jatuh.
            val t = burst.value
            if (t > 0f && t < 1f) bits.forEach { (a, far, color) ->
                val d = size.width * far * t
                val p = Offset(mid.x + cos(a) * d, mid.y + sin(a) * d + size.height * 0.16f * t * t)
                rotate(a * 57f + t * 220f, p) {
                    drawRoundRect(Pieces[color].copy(alpha = 1f - t), p, Size(4.dp.toPx(), (7 + color * 3).dp.toPx()), CornerRadius(2.dp.toPx()))
                }
            }
        }
        IdentityCard(
            name, me?.photoUrl, me?.localAvatar, onEdit = null,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 170.dp).graphicsLayer {
                val v = drop.value
                translationY = (1f - v) * -520.dp.toPx()
                rotationZ = -7f + (1f - v) * 24f
                alpha = v.coerceIn(0f, 1f)
            },
        )
        Column(
            Modifier.align(Alignment.TopCenter).fillMaxWidth().graphicsLayer {
                alpha = burst.value.coerceIn(0f, 1f)
                translationY = (burst.value - 1f) * 24.dp.toPx()
            },
        ) {
            BasicText(stringResource(R.string.ob_reveal_title), style = MvTheme.type.pageTitle.copy(color = MvTheme.colors.ink, textAlign = TextAlign.Center), modifier = Modifier.fillMaxWidth())
            BasicText(stringResource(R.string.ob_reveal_body), style = MvTheme.type.body.copy(color = MvTheme.colors.inkMuted, textAlign = TextAlign.Center), modifier = Modifier.fillMaxWidth())
        }
    }
}
