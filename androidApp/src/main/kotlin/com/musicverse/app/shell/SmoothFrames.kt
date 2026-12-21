package com.musicverse.app.shell

import androidx.compose.runtime.MonotonicFrameClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

/** Bingkai yang lebih panjang dari ini dihitung segini panjang (batas yang sama dengan Mochy `SmoothFrames.kt`). */
private const val MaxFrameNanos = 25_000_000L

/**
 * Jam bingkai yang waktunya hanya maju selangkah terbatas tiap bingkai: bingkai panjang memperlambat animasi sesaat,
 * bukan melompatkan sebagian geraknya. Tanpa ini pil navbar "nyangkut" lalu loncat tiap kali halaman tujuan
 * (Beranda/Unduhan yang berat) disusun tepat di bingkai pil bergerak.
 */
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

/** Menjalankan animasi yang harus meluncur mulus melewati bingkai sibuk, mis. pil tab saat halaman baru disusun. */
internal suspend fun <T> smoothFrames(block: suspend CoroutineScope.() -> T): T {
    val real = coroutineContext[MonotonicFrameClock] ?: return coroutineScope(block)
    return withContext(CappedFrameClock(real), block)
}
