package com.musicverse.shared.domain.lyrics

/** Jumlah entri cache lirik persisten (`LIMIT`); yang terlama dibuang bila lebih. */
const val LYRICS_CACHE_LIMIT = 500

/** Umur entri cache lirik persisten (`TTL_MS`): 30 hari. */
const val LYRICS_CACHE_TTL_MS = 30L * 24 * 60 * 60 * 1000

/**
 * Cache lirik persisten untuk SEMUA lagu (`native/lyricsCache.ts`), agar lagu streaming tidak dicari ulang tiap sesi.
 * Aturan: "tidak ditemukan" tidak disimpan; entri menyimpan tanda pengaturan ([LyricProviderPrefs.signature]) dan yang
 * tandanya beda dianggap basi; kedaluwarsa [LYRICS_CACHE_TTL_MS]; pembuangan LRU di atas [LYRICS_CACHE_LIMIT].
 * SEMUA operasi best-effort: kegagalan penyimpanan = dianggap tidak ada cache, tidak melempar (kecuali pembatalan).
 */
interface LyricsCacheStore {
    /** Hasil tersimpan yang masih segar dan bertanda sama, atau `null`. Membaca menyegarkan umur entri (LRU). */
    suspend fun read(
        key: String,
        signature: String,
        nowMs: Long,
    ): LyricsResult?

    suspend fun save(
        key: String,
        signature: String,
        result: LyricsResult,
        nowMs: Long,
    )

    suspend fun clear()
}

/** Tanpa cache persisten (bawaan, dan untuk platform tanpa penyimpanan). */
object NoLyricsCache : LyricsCacheStore {
    override suspend fun read(
        key: String,
        signature: String,
        nowMs: Long,
    ): LyricsResult? = null

    override suspend fun save(
        key: String,
        signature: String,
        result: LyricsResult,
        nowMs: Long,
    ) = Unit

    override suspend fun clear() = Unit
}

/** Cache di memori dengan aturan yang sama (tes dan pengembangan). Urutan buang: waktu terlama, seri = kunci. */
class InMemoryLyricsCache(
    private val limit: Int = LYRICS_CACHE_LIMIT,
    private val ttlMs: Long = LYRICS_CACHE_TTL_MS,
) : LyricsCacheStore {
    private class Entry(
        var at: Long,
        val signature: String,
        val result: LyricsResult,
    )

    private val entries = HashMap<String, Entry>()

    val size: Int get() = entries.size

    fun keys(): Set<String> = entries.keys.toSet()

    override suspend fun read(
        key: String,
        signature: String,
        nowMs: Long,
    ): LyricsResult? {
        val entry = entries[key] ?: return null
        if (nowMs - entry.at > ttlMs || entry.signature != signature) return null
        entry.at = nowMs
        return entry.result
    }

    override suspend fun save(
        key: String,
        signature: String,
        result: LyricsResult,
        nowMs: Long,
    ) {
        if (!result.isStorable()) return
        entries[key] = Entry(nowMs, signature, result)
        if (entries.size > limit) {
            val oldest = entries.entries.sortedWith(compareBy({ it.value.at }, { it.key })).take(entries.size - limit)
            for (e in oldest) entries.remove(e.key)
        }
    }

    override suspend fun clear() {
        entries.clear()
    }
}
