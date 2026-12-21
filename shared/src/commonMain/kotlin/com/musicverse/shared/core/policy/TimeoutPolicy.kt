package com.musicverse.shared.core.policy

/**
 * Anggaran waktu: batas per permintaan dan batas total untuk satu operasi berlapis (legacy lirik:
 * `REQUEST_TIMEOUT_MS` dan `TOTAL_TIMEOUT_MS`). Hanya nilai; penerapannya (withTimeout/Ktor) di fase 9 dan 17.
 */
data class TimeoutPolicy(
    val perRequestMs: Long,
    val totalMs: Long,
) {
    init {
        require(perRequestMs > 0) { "perRequestMs must be > 0" }
        require(totalMs >= perRequestMs) { "totalMs must be >= perRequestMs" }
    }
}
