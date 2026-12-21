package com.musicverse.shared.domain.player.proxy

import java.util.concurrent.Executor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.suspendCancellableCoroutine

private val ioExecutor: Executor = Dispatchers.IO.asExecutor()

/**
 * Menjalankan [block] (blokir, mis. baca soket) di thread IO. Bila coroutine dibatalkan saat [block] menggantung,
 * [abort] dipanggil dari thread pembatal (mis. `HttpURLConnection.disconnect()`) supaya bacaan segera gagal.
 * `HttpURLConnection` tidak bisa diinterupsi, jadi `withContext`/`runInterruptible` saja tidak cukup **[I]**.
 */
internal suspend fun <T> abortableIo(
    abort: () -> Unit,
    block: () -> T,
): T =
    suspendCancellableCoroutine { cont ->
        cont.invokeOnCancellation {
            try {
                abort()
            } catch (ignored: RuntimeException) {
                // sudah tertutup
            }
        }
        ioExecutor.execute { cont.resumeWith(runCatching(block)) }
    }
