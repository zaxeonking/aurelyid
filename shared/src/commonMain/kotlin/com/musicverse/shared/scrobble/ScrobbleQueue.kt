package com.musicverse.shared.scrobble

import com.musicverse.shared.data.storage.KeyValueStore
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

enum class ScrobbleProvider(
    val code: String,
) {
    LastFm("lastfm"),
    ListenBrainz("listenbrainz"),
    ;

    companion object {
        fun fromCode(code: String?): ScrobbleProvider? = entries.firstOrNull { it.code == code }
    }
}

/** Scrobble yang menunggu terkirim (disimpan agar bertahan saat offline / aplikasi ditutup). */
data class PendingScrobble(
    val id: String,
    val provider: ScrobbleProvider,
    val artist: String,
    val title: String,
    val album: String?,
    val durationSeconds: Int?,
    val timestampSeconds: Long,
    val attempts: Int = 0,
    val nextAttemptAtMs: Long = 0L,
)

/** Kunci baru, bukan impor legacy. */
const val SCROBBLE_PENDING_KEY: String = "mv2:scrobble:pending:v1"

/** Antrean dibatasi agar KV tidak membengkak bila akun lama tak pernah tersambung. Yang tertua dibuang. */
const val MAX_PENDING_SCROBBLES: Int = 500

const val BASE_RETRY_MS: Long = 30_000L
const val MAX_RETRY_MS: Long = 6L * 60 * 60 * 1000

/** Jeda percobaan ulang eksponensial (30 dtk, 1, 2, ... maks 6 jam); [retryAfterMs] dari server menang bila lebih lama. */
fun nextAttemptDelayMs(
    attempts: Int,
    retryAfterMs: Long? = null,
): Long {
    val exponent = (attempts - 1).coerceIn(0, 10)
    val backoff = (BASE_RETRY_MS * (1L shl exponent)).coerceAtMost(MAX_RETRY_MS)
    return maxOf(backoff, retryAfterMs ?: 0L)
}

/** Antrean tahan-restart di atas [KeyValueStore]. Semua operasi diserialkan satu kunci. */
class PendingScrobbleQueue(
    private val store: KeyValueStore,
) {
    private val lock = Mutex()
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun all(): List<PendingScrobble> = lock.withLock { read() }

    suspend fun add(entries: List<PendingScrobble>) {
        if (entries.isEmpty()) return
        lock.withLock {
            val merged = read().filter { old -> entries.none { it.id == old.id } } + entries
            write(merged.takeLast(MAX_PENDING_SCROBBLES))
        }
    }

    suspend fun remove(id: String) {
        lock.withLock { write(read().filter { it.id != id }) }
    }

    suspend fun update(entry: PendingScrobble) {
        lock.withLock { write(read().map { if (it.id == entry.id) entry else it }) }
    }

    suspend fun removeProvider(provider: ScrobbleProvider) {
        lock.withLock { write(read().filter { it.provider != provider }) }
    }

    private suspend fun read(): List<PendingScrobble> {
        val raw = store.get(SCROBBLE_PENDING_KEY) ?: return emptyList()
        val array =
            try {
                json.parseToJsonElement(raw) as? JsonArray
            } catch (_: Exception) {
                null
            } ?: return emptyList()
        return array.mapNotNull { parse(it as? JsonObject) }
    }

    private suspend fun write(list: List<PendingScrobble>) {
        store.set(
            SCROBBLE_PENDING_KEY,
            buildJsonArray {
                for (e in list) {
                    add(
                        buildJsonObject {
                            put("id", e.id)
                            put("provider", e.provider.code)
                            put("artist", e.artist)
                            put("title", e.title)
                            e.album?.let { put("album", it) }
                            e.durationSeconds?.let { put("duration", it) }
                            put("ts", e.timestampSeconds)
                            put("attempts", e.attempts)
                            put("next", e.nextAttemptAtMs)
                        },
                    )
                }
            }.toString(),
        )
    }

    private fun parse(o: JsonObject?): PendingScrobble? {
        o ?: return null
        fun str(k: String) = (o[k] as? JsonPrimitive)?.contentOrNull
        val provider = ScrobbleProvider.fromCode(str("provider")) ?: return null
        return PendingScrobble(
            id = str("id") ?: return null,
            provider = provider,
            artist = str("artist") ?: return null,
            title = str("title") ?: return null,
            album = str("album"),
            durationSeconds = (o["duration"] as? JsonPrimitive)?.intOrNull,
            timestampSeconds = (o["ts"] as? JsonPrimitive)?.longOrNull ?: return null,
            attempts = (o["attempts"] as? JsonPrimitive)?.intOrNull ?: 0,
            nextAttemptAtMs = (o["next"] as? JsonPrimitive)?.longOrNull ?: 0L,
        )
    }
}
