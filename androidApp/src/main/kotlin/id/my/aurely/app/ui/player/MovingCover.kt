package id.my.aurely.app.ui.player

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import id.my.aurely.app.designsystem.MvTheme
import id.my.aurely.app.ui.image.AnimatedCoverStage
import id.my.aurely.app.ui.image.CANVAS_SETTLE_MS
import id.my.aurely.app.ui.image.VideoCoverSurface

val LocalMiniCanvasActive = compositionLocalOf { true }

val LocalFlightMotion = compositionLocalOf { false }

@Composable
fun BoxScope.MovingCoverLayer(
    video: VideoModeState?,
    canvasUrl: String?,
    isPlaying: () -> Boolean,
    canvasActive: Boolean = true,
    canvasSettleMs: Long = CANVAS_SETTLE_MS,
) {
    val coverPlayer = video?.coverPlayer
    if (video != null && video.wantVideo && coverPlayer != null && !video.fullscreen) {
        VideoCoverSurface(coverPlayer, Modifier.fillMaxSize())
    } else if (canvasUrl != null && canvasActive && !MvTheme.motion.reduce) {
        AnimatedCoverStage(canvasUrl, Modifier.fillMaxSize(), isPlaying = isPlaying, settleMs = canvasSettleMs)
    }
}
