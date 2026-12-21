package com.musicverse.shared.core.network

import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Menunggu sampai [NetworkStatus.isOnline] bernilai `true`, paling lama [timeoutMs] (legacy: maks 10 menit,
 * angkanya dimiliki fase pemakai). Mengembalikan `false` bila waktu habis. Memeriksa tiap [pollIntervalMs].
 *
 * Versi berbasis polling: cukup untuk antarmuka sinkron yang ada. Versi reaktif (`Flow`) menunggu
 * implementasi Android di Fase 9.
 */
suspend fun NetworkStatus.waitForOnline(
    timeoutMs: Long,
    pollIntervalMs: Long,
): Boolean {
    require(timeoutMs >= 0) { "timeoutMs must be >= 0" }
    require(pollIntervalMs > 0) { "pollIntervalMs must be > 0" }
    if (isOnline()) return true
    return withTimeoutOrNull(timeoutMs) {
        while (!isOnline()) delay(pollIntervalMs)
        true
    } ?: false
}
