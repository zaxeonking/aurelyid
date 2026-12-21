package com.musicverse.shared.core.time

/**
 * Jam dinding (epoch milidetik). Kontrak: docs/migration/05-domain-contracts.md §4.
 * Disuntik agar logika waktu bisa diuji.
 */
interface Clock {
    fun nowMs(): Long
}
