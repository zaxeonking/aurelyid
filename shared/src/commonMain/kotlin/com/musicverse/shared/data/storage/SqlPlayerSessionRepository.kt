package com.musicverse.shared.data.storage

import com.musicverse.shared.core.coroutines.guarded
import com.musicverse.shared.core.dispatch.AppDispatchers
import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.error.StorageError
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.db.MusicVerseDb
import com.musicverse.shared.domain.player.CROSSFADE_OPTIONS_S
import com.musicverse.shared.domain.player.DEFAULT_CROSSFADE_S
import com.musicverse.shared.domain.player.PlayerPrefs
import com.musicverse.shared.domain.player.RepeatMode
import com.musicverse.shared.domain.player.SavedSession
import com.musicverse.shared.domain.player.windowForSave
import com.musicverse.shared.domain.repository.PlayerSessionRepository
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.toStoredTrack
import kotlinx.coroutines.withContext
import kotlin.math.floor

/** [PlayerSessionRepository] di atas SQLDelight. Antrean + sesi ditulis dalam satu transaksi. */
class SqlPlayerSessionRepository(
    private val db: MusicVerseDb,
    private val dispatchers: AppDispatchers,
    private val clock: Clock,
) : PlayerSessionRepository {
    private val q get() = db.sessionQueries

    override suspend fun save(
        queue: List<Track>,
        index: Int,
        shuffleOrder: List<Int>?,
    ): AppResult<Unit> {
        if (queue.isEmpty() || index !in queue.indices) return Outcome.Err(MvError.Storage(StorageError.Invalid))
        val window = windowForSave(queue, index, shuffleOrder)
        return guarded {
            withContext(dispatchers.io) {
                db.transaction {
                    q.deleteQueue()
                    q.deleteSession()
                    q.upsertSession(window.index.toLong(), window.shuffleOrder?.joinToString(","))
                    for ((pos, track) in window.queue.withIndex()) {
                        val t = toStoredTrack(track)
                        q.insertQueueTrack(
                            pos.toLong(), t.id.value, t.title, t.artistText, t.album,
                            t.durationSeconds?.toLong(), t.coverUrl, t.externalUrl, t.isrc,
                        )
                    }
                }
            }
            Outcome.Ok(Unit)
        }
    }

    override suspend fun savePosition(
        trackId: String,
        seconds: Double,
    ): AppResult<Unit> =
        guarded {
            val whole = if (seconds.isFinite()) maxOf(0.0, floor(seconds)) else 0.0
            withContext(dispatchers.io) { q.upsertPosition(trackId, whole, clock.nowMs()) }
            Outcome.Ok(Unit)
        }

    override suspend fun load(): SavedSession? =
        withContext(dispatchers.io) {
            val row = q.selectSession { index, order -> index to order }.executeAsOneOrNull()
                ?: return@withContext null
            val queue = q.selectQueueTracks(::trackOf).executeAsList()
            val index = row.first.toInt()
            // Antrean kosong atau indeks di luar antrean menolak seluruh sesi (playerSession.ts). ID ganda BOLEH
            // (D15-1): playlist yang memuat lagu sama dua kali adalah dua entri terpisah; tabel berkunci posisi.
            if (queue.isEmpty() || index !in queue.indices) return@withContext null

            val order = row.second?.let { parseShuffleOrder(it, queue.size) }
            val saved = q.selectPosition { trackId, seconds, _ -> trackId to seconds }.executeAsOneOrNull()
            val matches = saved != null && saved.first == queue[index].id.value
            val position = if (matches && saved!!.second.isFinite() && saved.second > 0.0) saved.second else 0.0
            SavedSession(queue, index, order, position)
        }

    override suspend fun savedPositionAt(): Long =
        withContext(dispatchers.io) { q.selectSavedPositionAt().executeAsOneOrNull() ?: 0L }

    override suspend fun clear(): AppResult<Unit> =
        guarded {
            withContext(dispatchers.io) {
                db.transaction {
                    q.deleteQueue()
                    q.deleteSession()
                    q.deletePosition()
                }
            }
            Outcome.Ok(Unit)
        }

    override suspend fun prefs(): PlayerPrefs =
        withContext(dispatchers.io) {
            val row =
                q.selectPrefs { shuffle, repeat, crossfade -> Triple(shuffle, repeat, crossfade) }.executeAsOneOrNull()
                    ?: return@withContext PlayerPrefs()
            val crossfade = row.third.toInt()
            PlayerPrefs(
                shuffle = row.first,
                repeat = RepeatMode.entries.firstOrNull { it.storedName == row.second } ?: RepeatMode.Off,
                crossfadeSeconds = if (crossfade in CROSSFADE_OPTIONS_S) crossfade else DEFAULT_CROSSFADE_S,
            )
        }

    override suspend fun setPrefs(prefs: PlayerPrefs): AppResult<Unit> =
        guarded {
            withContext(dispatchers.io) {
                q.upsertPrefs(prefs.shuffle, prefs.repeat.storedName, prefs.crossfadeSeconds.toLong())
            }
            Outcome.Ok(Unit)
        }
}

/** Urutan acak tersimpan: permutasi sah dari 0 until [size], selain itu null (`loadPlayerSession`). */
private fun parseShuffleOrder(
    text: String,
    size: Int,
): List<Int>? {
    val order = text.split(',').map { it.trim().toIntOrNull() ?: return null }
    if (order.size != size) return null
    if (order.any { it < 0 || it >= size }) return null
    return if (order.toSet().size == size) order else null
}
