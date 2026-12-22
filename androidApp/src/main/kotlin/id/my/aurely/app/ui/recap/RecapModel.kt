package id.my.aurely.app.ui.recap

import id.my.aurely.shared.domain.history.PlayLogEntry
import id.my.aurely.shared.domain.repository.PlayLogRepository
import kotlinx.coroutines.flow.Flow

class RecapModel(
    private val playLog: PlayLogRepository,
    private val sleepLog: id.my.aurely.shared.domain.player.sleep.SleepLog? = null,
) {
    val entries: Flow<List<PlayLogEntry>> get() = playLog.entries()

    suspend fun sleepStats(
        nowMs: Long,
        offsetMs: (Long) -> Long,
    ): id.my.aurely.shared.domain.player.sleep.SleepStats? =
        sleepLog?.let { id.my.aurely.shared.domain.player.sleep.computeSleepStats(it.records(), nowMs, offsetMs) }
}
