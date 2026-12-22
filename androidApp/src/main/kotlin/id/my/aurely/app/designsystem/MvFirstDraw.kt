package id.my.aurely.app.designsystem

import androidx.compose.runtime.withFrameNanos

suspend fun awaitFirstDraw() {
    withFrameNanos { }
    withFrameNanos { }
}
