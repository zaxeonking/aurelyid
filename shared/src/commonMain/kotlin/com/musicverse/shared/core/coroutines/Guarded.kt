package com.musicverse.shared.core.coroutines

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.log.Logger
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/**
 * Memetakan exception ke [MvError] tanpa membawa pesan exception (D7-2).
 *
 * - [TimeoutCancellationException] = batas waktu habis, jadi `Network(timedOut = true)` (legacy: kode `timeout`).
 * - [CancellationException] lain = [MvError.Cancelled].
 * - Selain itu = [MvError.Unexpected] dengan NAMA KELAS saja.
 */
fun Throwable.toMvError(): MvError =
    when (this) {
        is TimeoutCancellationException -> MvError.Network(timedOut = true)
        is CancellationException -> MvError.Cancelled
        else -> MvError.Unexpected(kind = this::class.simpleName ?: "Unknown")
    }

/**
 * Menjalankan [block] dan mengubah exception tak terduga menjadi `Err(Unexpected)` alih-alih melempar.
 *
 * Aturan korutin yang dijaga:
 * - Pembatalan korutin pemanggil SELALU dilempar ulang (structured concurrency tetap utuh).
 * - [TimeoutCancellationException] dari `withTimeout` bagian dalam dipetakan jadi `Network(timedOut = true)`,
 *   kecuali korutin pemanggil sendiri sudah dibatalkan.
 * - `Error` (mis. OutOfMemoryError) tidak ditangkap: itu urusan penangan crash.
 */
suspend fun <T> guarded(block: suspend () -> AppResult<T>): AppResult<T> =
    try {
        block()
    } catch (timeout: TimeoutCancellationException) {
        currentCoroutineContext().ensureActive()
        Outcome.Err(timeout.toMvError())
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (failure: Exception) {
        Outcome.Err(failure.toMvError())
    }

/**
 * `launch` yang tidak menjatuhkan aplikasi karena exception di [block]: galat dicatat lewat [logger]
 * (stack trace diredaksi oleh `Logger`) dan diteruskan ke [onError] sebagai [MvError], mis. untuk state galat UI.
 * Pembatalan murni tidak dilaporkan sebagai galat.
 */
fun CoroutineScope.launchGuarded(
    logger: Logger,
    context: CoroutineContext = EmptyCoroutineContext,
    onError: (MvError) -> Unit = {},
    block: suspend CoroutineScope.() -> Unit,
): Job =
    launch(context) {
        try {
            block()
        } catch (timeout: TimeoutCancellationException) {
            ensureActive()
            report(logger, onError, timeout)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (failure: Exception) {
            report(logger, onError, failure)
        }
    }

private fun report(
    logger: Logger,
    onError: (MvError) -> Unit,
    failure: Throwable,
) {
    val error = failure.toMvError()
    logger.error("Guarded coroutine failed: $error", failure)
    try {
        onError(error)
    } catch (ignored: Exception) {
        // Penangan galat tidak boleh menjatuhkan aplikasi lagi.
    }
}
