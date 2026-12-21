package com.musicverse.app.welcome

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvStrokeIcon
import kotlinx.coroutines.launch

internal val ShieldIcon = mvStrokeIcon("Shield", "M12 3 L20 6 V11 C20 16 17 19 12 21 C7 19 4 16 4 11 V6 Z M9 12 L11 14 L15 10")
internal val HeadphonesIcon = mvStrokeIcon("Headphones", "M4 14 V12 A8 8 0 0 1 20 12 V14 M4 14 H8 V20 H4 Z M16 14 H20 V20 H16 Z")
internal val CloudIcon = mvStrokeIcon("Cloud", "M7 18 H17 C20 18 21 16 21 14 C21 12 19 10 17 10 C16 7 14 6 12 6 C9 6 7 8 7 11 C4 11 3 13 3 15 C3 17 5 18 7 18 Z")
internal val DiscIcon = mvStrokeIcon("Disc", "M3 12 A9 9 0 1 0 21 12 A9 9 0 1 0 3 12 Z M9 12 A3 3 0 1 0 15 12 A3 3 0 1 0 9 12 Z")
internal val UserIcon = mvStrokeIcon("User", "M8 8 A4 4 0 1 0 16 8 A4 4 0 1 0 8 8 Z M4 21 C4 13 20 13 20 21")
internal val SparkIcon = mvStrokeIcon("Spark", "M12 3 L14 10 L21 12 L14 14 L12 21 L10 14 L3 12 L10 10 Z")
internal val HandIcon = mvStrokeIcon("Tap", "M9 13 V5 C9 3 12 3 12 5 V11 L17 12 C19 13 19 14 18 20 H10 L6 15 C5 13 7 12 9 14")

/** Mengecil saat ditekan lalu memantul. Hanya mengamati sentuhan, jadi klik milik anaknya tetap jalan. */
internal fun Modifier.pressBounce(): Modifier =
    composed {
        if (MvTheme.motion.reduce) return@composed Modifier
        val scale = remember { Animatable(1f) }
        val scope = rememberCoroutineScope()
        Modifier
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }.pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    scope.launch { scale.animateTo(0.95f, tween(90)) }
                    waitForUpOrCancellation()
                    scope.launch { scale.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium)) }
                }
            }
    }

/** Riak lingkaran dari titik sentuh, di mana pun di halaman. Tidak memakan sentuhan. */
internal fun Modifier.touchRipple(color: Color): Modifier =
    composed {
        if (MvTheme.motion.reduce) return@composed Modifier
        var at by remember { mutableStateOf(Offset.Zero) }
        val grow = remember { Animatable(1f) }
        val scope = rememberCoroutineScope()
        Modifier
            .pointerInput(Unit) {
                awaitEachGesture {
                    at = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial).position
                    scope.launch {
                        grow.snapTo(0f)
                        grow.animateTo(1f, tween(600))
                    }
                }
            }.drawWithContent {
                drawContent()
                val p = grow.value
                if (p < 1f) drawCircle(color.copy(alpha = 0.16f * (1f - p)), 12.dp.toPx() + 110.dp.toPx() * p, at)
            }
    }
