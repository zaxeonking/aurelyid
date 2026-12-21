package com.musicverse.app.ui.recap

import com.musicverse.shared.domain.history.PlayLogEntry
import com.musicverse.shared.domain.repository.PlayLogRepository
import kotlinx.coroutines.flow.Flow

/**
 * Perakit data halaman Rekap dengar (`/history/recap`): hanya membaca log pemutaran lengkap (sama dengan Riwayat).
 * Seluruh hitungan = fungsi murni `computeRecap` di `shared/history`; rentang waktu dipilih di UI.
 */
class RecapModel(
    private val playLog: PlayLogRepository,
    /** Riwayat sleep timer untuk pelacak jam tidur (fitur baru); null = bagian tidur tidak muncul. */
    private val sleepLog: com.musicverse.shared.domain.player.sleep.SleepLog? = null,
) {
    val entries: Flow<List<PlayLogEntry>> get() = playLog.entries()

    suspend fun sleepStats(
        nowMs: Long,
        offsetMs: (Long) -> Long,
    ): com.musicverse.shared.domain.player.sleep.SleepStats? =
        sleepLog?.let { com.musicverse.shared.domain.player.sleep.computeSleepStats(it.records(), nowMs, offsetMs) }
}
