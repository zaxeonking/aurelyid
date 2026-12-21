package com.musicverse.app.ui.player

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.ui.image.AnimatedCoverStage
import com.musicverse.app.ui.image.CANVAS_SETTLE_MS
import com.musicverse.app.ui.image.VideoCoverSurface

/**
 * Mini player: canvas (Canvas Spotify / klip) hanya digambar saat pemutar penuh TIDAK sedang terbuka/ditarik, supaya tidak ada
 * tiga dekoder sekaligus. Diisi shell dari progres sheet.
 */
val LocalMiniCanvasActive = compositionLocalOf { true }

/**
 * Pemutar penuh: true selama sampul "terbang" (mini <-> penuh) dan panggung video/canvas lebar belum mengambil alih. Sampul
 * terbang lalu ikut bergerak, jadi tidak ada loncatan dari gambar bergerak (mini) ke gambar diam (terbang) ke gerak lagi.
 */
val LocalFlightMotion = compositionLocalOf { false }

/**
 * Lapisan gerak di atas sampul diam, dipangkas persegi (tengah): video mode Video (pemutar yang SAMA dengan panggung video
 * pemutar penuh, jadi bingkainya menyambung tanpa mulai ulang) atau Canvas bila tidak ada video.
 * [canvasSettleMs] = 0 untuk sampul terbang (ada hanya selama pemutar penuh terbuka, jadi dekoder boleh langsung jalan).
 */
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
