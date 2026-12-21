package com.musicverse.shared.core.result

import com.musicverse.shared.core.error.MvError

/**
 * Hasil operasi yang bisa gagal tanpa melempar exception (kontrak: docs/migration/05-domain-contracts.md §5).
 *
 * Aturan: exception hanya untuk bug/pembatalan; kegagalan yang diharapkan (jaringan, respons buruk, izin)
 * dikembalikan sebagai [Err].
 */
sealed interface Outcome<out T, out E> {
    data class Ok<out T>(
        val value: T,
    ) : Outcome<T, Nothing>

    data class Err<out E>(
        val error: E,
    ) : Outcome<Nothing, E>
}

/** Bentuk yang dipakai hampir semua use case: galat selalu [MvError]. */
typealias AppResult<T> = Outcome<T, MvError>

inline fun <T, E, R> Outcome<T, E>.fold(
    onOk: (T) -> R,
    onErr: (E) -> R,
): R =
    when (this) {
        is Outcome.Ok -> onOk(value)
        is Outcome.Err -> onErr(error)
    }

inline fun <T, E, R> Outcome<T, E>.map(transform: (T) -> R): Outcome<R, E> =
    when (this) {
        is Outcome.Ok -> Outcome.Ok(transform(value))
        is Outcome.Err -> Outcome.Err(error)
    }

inline fun <T, E, F> Outcome<T, E>.mapError(transform: (E) -> F): Outcome<T, F> =
    when (this) {
        is Outcome.Ok -> Outcome.Ok(value)
        is Outcome.Err -> Outcome.Err(transform(error))
    }

inline fun <T, E, R> Outcome<T, E>.flatMap(transform: (T) -> Outcome<R, E>): Outcome<R, E> =
    when (this) {
        is Outcome.Ok -> transform(value)
        is Outcome.Err -> Outcome.Err(error)
    }

fun <T, E> Outcome<T, E>.getOrNull(): T? =
    when (this) {
        is Outcome.Ok -> value
        is Outcome.Err -> null
    }
