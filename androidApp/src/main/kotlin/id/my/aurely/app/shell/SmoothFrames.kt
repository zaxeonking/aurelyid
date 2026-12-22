package id.my.aurely.app.shell

import androidx.compose.runtime.MonotonicFrameClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

private const val MaxFrameNanos = 25_000_000L

private class CappedFrameClock(private val real: MonotonicFrameClock) : MonotonicFrameClock {
    private var lastReal = 0L
    private var shown = 0L

    override suspend fun <R> withFrameNanos(onFrame: (frameTimeNanos: Long) -> R): R =
        real.withFrameNanos { now ->
            shown = if (lastReal == 0L) now else shown + (now - lastReal).coerceIn(0L, MaxFrameNanos)
            lastReal = now
            onFrame(shown)
        }
}

internal suspend fun <T> smoothFrames(block: suspend CoroutineScope.() -> T): T {
    val real = coroutineContext[MonotonicFrameClock] ?: return coroutineScope(block)
    return withContext(CappedFrameClock(real), block)
}
