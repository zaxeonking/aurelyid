package id.my.aurely.app.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import id.my.aurely.shared.playerui.SHEET_SPRING_OMEGA
import id.my.aurely.shared.playerui.clamp01
import id.my.aurely.shared.playerui.sheetOffsetY

@Stable
class PlayerSheetState {
    private val animatable = Animatable(0f)
    private var dragValue by mutableFloatStateOf(0f)
    private var dragging by mutableStateOf(false)

    val progress: Float get() = if (dragging) dragValue else animatable.value

    val isIdle: Boolean get() = !dragging && !animatable.isRunning

    val isAnimating: Boolean get() = animatable.isRunning

    var travelPx: Float by mutableFloatStateOf(0f)

    var held: Boolean by mutableStateOf(false)

    var fallbackTravelPx: Float = 0f

    fun layerOffsetY(): Float = sheetOffsetY(progress, if (travelPx > 0f) travelPx else fallbackTravelPx)

    var miniCover: Rect? = null

    var miniFill: androidx.compose.ui.graphics.Color? = null
    var fullCover: Rect? = null

    var miniCard: Rect? = null

    var miniCornerDp: Float? = null

    var miniGhost: (@Composable () -> Unit)? by mutableStateOf(null)

    var closing: Boolean by mutableStateOf(false)

    fun dragTo(value: Float) {
        dragValue = clamp01(value)
        dragging = true
    }

    suspend fun settle(
        target: Float,
        velocity: Float = 0f,
        reduceMotion: Boolean = false,
    ) {
        animatable.snapTo(progress)
        dragging = false
        if (reduceMotion) {
            animatable.snapTo(target)
            return
        }
        animatable.animateTo(
            targetValue = target,
            animationSpec =
                spring(
                    dampingRatio = 0.94f,
                    stiffness = 240f,
                    visibilityThreshold = 0.0015f,
                ),
            initialVelocity = velocity,
        )
    }

    suspend fun jumpTo(value: Float) {
        dragging = false
        animatable.snapTo(clamp01(value))
    }
}

@Composable
fun rememberPlayerSheetState(): PlayerSheetState = remember { PlayerSheetState() }
