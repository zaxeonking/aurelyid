package id.my.aurely.shared.core.policy

import id.my.aurely.shared.core.coroutines.guarded
import id.my.aurely.shared.core.error.MvError
import id.my.aurely.shared.core.result.AppResult
import id.my.aurely.shared.core.result.Outcome
import kotlinx.coroutines.withTimeoutOrNull

/** Menjalankan [block] dengan batas waktu satu permintaan ([TimeoutPolicy.perRequestMs]). */
suspend fun <T> TimeoutPolicy.withRequestTimeout(block: suspend () -> AppResult<T>): AppResult<T> =
    runWithin(perRequestMs, block)

/** Menjalankan [block] dengan anggaran total operasi berlapis ([TimeoutPolicy.totalMs]). */
suspend fun <T> TimeoutPolicy.withTotalBudget(block: suspend () -> AppResult<T>): AppResult<T> =
    runWithin(totalMs, block)

// Waktu habis = Err(Network(timedOut = true)), bukan exception (legacy: kode `timeout`).
private suspend fun <T> runWithin(
    limitMs: Long,
    block: suspend () -> AppResult<T>,
): AppResult<T> = withTimeoutOrNull(limitMs) { guarded(block) } ?: Outcome.Err(MvError.Network(timedOut = true))
