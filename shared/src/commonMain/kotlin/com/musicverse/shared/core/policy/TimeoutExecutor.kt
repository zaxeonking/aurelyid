package com.musicverse.shared.core.policy

import com.musicverse.shared.core.coroutines.guarded
import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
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
