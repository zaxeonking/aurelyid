package id.my.aurely.shared.core.policy

import id.my.aurely.shared.core.coroutines.guarded
import id.my.aurely.shared.core.error.MvError
import id.my.aurely.shared.core.result.AppResult
import id.my.aurely.shared.core.result.Outcome
import kotlinx.coroutines.withTimeoutOrNull

suspend fun <T> TimeoutPolicy.withRequestTimeout(block: suspend () -> AppResult<T>): AppResult<T> =
    runWithin(perRequestMs, block)

suspend fun <T> TimeoutPolicy.withTotalBudget(block: suspend () -> AppResult<T>): AppResult<T> =
    runWithin(totalMs, block)

private suspend fun <T> runWithin(
    limitMs: Long,
    block: suspend () -> AppResult<T>,
): AppResult<T> = withTimeoutOrNull(limitMs) { guarded(block) } ?: Outcome.Err(MvError.Network(timedOut = true))
