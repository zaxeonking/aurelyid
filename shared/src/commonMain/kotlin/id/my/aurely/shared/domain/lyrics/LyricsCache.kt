package id.my.aurely.shared.domain.lyrics

const val LYRICS_CACHE_LIMIT = 500

const val LYRICS_CACHE_TTL_MS = 30L * 24 * 60 * 60 * 1000

interface LyricsCacheStore {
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
