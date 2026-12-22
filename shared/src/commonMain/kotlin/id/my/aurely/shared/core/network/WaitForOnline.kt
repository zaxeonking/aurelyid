package id.my.aurely.shared.core.network

import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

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
