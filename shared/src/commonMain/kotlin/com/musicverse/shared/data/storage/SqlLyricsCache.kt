package com.musicverse.shared.data.storage

import com.musicverse.shared.core.dispatch.AppDispatchers
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.data.dto.parseJsonText
import com.musicverse.shared.data.stored.encodeLyricsResult
import com.musicverse.shared.data.stored.parseStoredLyricsResult
import com.musicverse.shared.db.MusicVerseDb
import com.musicverse.shared.domain.lyrics.LYRICS_CACHE_LIMIT
import com.musicverse.shared.domain.lyrics.LYRICS_CACHE_TTL_MS
import com.musicverse.shared.domain.lyrics.LyricsCacheStore
import com.musicverse.shared.domain.lyrics.LyricsResult
import com.musicverse.shared.domain.lyrics.lacksRequiredCredit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext

/**
 * [LyricsCacheStore] di atas tabel `lyrics_cache` SQLDelight. Semua akses di dispatcher I/O dan best-effort: galat
 * penyimpanan = tidak ada cache (legacy: `try { } catch { return null }`); pembatalan korutin tetap dilempar.
 * Entri yang isinya tak terbaca TIDAK dihapus (sama dengan legacy: dibuang LRU belakangan).
 */
class SqlLyricsCache(
    private val db: MusicVerseDb,
    private val dispatchers: AppDispatchers,
    private val limit: Int = LYRICS_CACHE_LIMIT,
    private val ttlMs: Long = LYRICS_CACHE_TTL_MS,
) : LyricsCacheStore {
    override suspend fun read(
        key: String,
        signature: String,
        nowMs: Long,
    ): LyricsResult? =
        quietly {
            withContext(dispatchers.io) {
                val row =
                    db.lyricsCacheQueries
                        .selectEntry(key) { savedAt, rowSignature, json -> Triple(savedAt, rowSignature, json) }
                        .executeAsOneOrNull() ?: return@withContext null
                if (nowMs - row.first > ttlMs || row.second != signature) return@withContext null
                val element = (parseJsonText(row.third) as? Outcome.Ok)?.value
                val result = parseStoredLyricsResult(element) ?: return@withContext null
                if (result.lacksRequiredCredit()) return@withContext null
                db.lyricsCacheQueries.touch(nowMs, key)
                result
            }
        }

    override suspend fun save(
        key: String,
        signature: String,
        result: LyricsResult,
        nowMs: Long,
    ) {
        val json = encodeLyricsResult(result) ?: return
        quietly {
            withContext(dispatchers.io) {
                db.lyricsCacheQueries.transaction {
                    db.lyricsCacheQueries.upsert(key, nowMs, signature, json)
                    val count = db.lyricsCacheQueries.countAll().executeAsOne()
                    if (count > limit) db.lyricsCacheQueries.trimOldest(count - limit)
                }
            }
        }
    }

    override suspend fun clear() {
        quietly { withContext(dispatchers.io) { db.lyricsCacheQueries.clearAll() } }
    }

    private suspend fun <T> quietly(block: suspend () -> T?): T? =
        try {
            block()
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (failure: Exception) {
            null
        }
}
