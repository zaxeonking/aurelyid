package com.musicverse.shared.core.policy

import com.musicverse.shared.core.coroutines.guarded
import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import kotlinx.coroutines.delay

/** Galat yang masuk akal dicoba ulang secara bawaan: gangguan jaringan. Bug dan pembatalan tidak pernah. */
fun MvError.isTransient(): Boolean = this is MvError.Network

/**
 * Menjalankan [block] dengan kebijakan coba-ulang ini. [block] menerima nomor percobaan (1 = pertama).
 *
 * - Berhenti segera pada sukses, pada [MvError.Cancelled] (bukan galat, tidak dicoba ulang), dan pada galat
 *   yang menurut [isRetryable] tidak layak diulang. Nilai bawaan [isRetryable] = [isTransient].
 * - Exception yang bocor dari [block] diubah jadi `Unexpected` oleh [guarded] dan tidak diulang.
 * - Jeda memakai `delay`, jadi pembatalan korutin menghentikan penantian.
 * - Setelah habis jatah, galat TERAKHIR yang dikembalikan.
 */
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
