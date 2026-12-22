package id.my.aurely.shared.core.policy

import id.my.aurely.shared.core.coroutines.guarded
import id.my.aurely.shared.core.error.MvError
import id.my.aurely.shared.core.result.AppResult
import id.my.aurely.shared.core.result.Outcome
import kotlinx.coroutines.delay

fun MvError.isTransient(): Boolean = this is MvError.Network

suspend fun <T> RetryPolicy.execute(
    isRetryable: (MvError) -> Boolean = { it.isTransient() },
    block: suspend (attempt: Int) -> AppResult<T>,
): AppResult<T> {
    var failures = 0
    while (true) {
        val result = guarded { block(failures + 1) }
        val error =
            when (result) {
                is Outcome.Ok -> return result
                is Outcome.Err -> result.error
            }
        if (error == MvError.Cancelled || !isRetryable(error)) return result
        failures++
        if (!allowsRetryAfter(failures)) return result
        delay(delayAfterFailureMs(failures))
    }
}
