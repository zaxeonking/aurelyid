package com.musicverse.shared.home

import com.musicverse.shared.data.storage.KeyValueStore
import com.musicverse.shared.domain.track.Track
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

private const val QUICK_CACHE_KEY = "mv2:quickpicks:v1"

/** Umur cache hasil Quick picks: cukup pendek agar selera baru terasa, cukup panjang agar Beranda tidak menembak Deezer terus. */
const val QUICK_PICKS_TTL_MS = 30L * 60L * 1000L

/**
 * Cache hasil Quick picks bersuara ([loadQuickPicks]) supaya Beranda yang dibuka berulang tidak mengulang belasan
 * permintaan Deezer. Berlaku hanya bila [fingerprint] (benih + daftar "tidak suka") sama dan umurnya < [ttlMs];
 * benih/selera berubah = otomatis dihitung ulang. Hanya hasil bersuara yang disimpan, bukan cadangan lokal.
 */
class QuickPicksCache(
    private val store: KeyValueStore,
    private val ttlMs: Long = QUICK_PICKS_TTL_MS,
) {
    /**
     * Hasil terakhir TANPA memeriksa benih/umur: dipakai sebagai tampilan sementara (stale-while-revalidate) selagi
     * Quick picks baru dihitung, supaya Speed dial langsung terisi, bukan menunggu belasan permintaan jaringan.
     */
    suspend fun readAny(): List<Track>? {
        val obj =
            try {
                Json.parseToJsonElement(store.get(QUICK_CACHE_KEY) ?: return null) as? JsonObject
            } catch (_: Exception) {
                null
            } ?: return null
        val tracks = (obj["tracks"] as? JsonArray)?.mapNotNull(::trackFromJson).orEmpty()
        return tracks.takeIf { it.isNotEmpty() }
    }

    suspend fun read(
        now: Long,
        fingerprint: String,
    ): List<Track>? {
        val obj =
            try {
                Json.parseToJsonElement(store.get(QUICK_CACHE_KEY) ?: return null) as? JsonObject
            } catch (_: Exception) {
                null
            } ?: return null
        val at = (obj["at"] as? JsonPrimitive)?.longOrNull ?: return null
        val fp = (obj["fp"] as? JsonPrimitive)?.contentOrNull ?: return null
        if (fp != fingerprint || now < at || now - at >= ttlMs) return null
        val tracks = (obj["tracks"] as? JsonArray)?.mapNotNull(::trackFromJson).orEmpty()
        return tracks.takeIf { it.isNotEmpty() }
    }

    suspend fun write(
        now: Long,
        fingerprint: String,
        tracks: List<Track>,
    ) {
        if (tracks.isEmpty()) return
        val obj =
            JsonObject(
                mapOf(
                    "at" to JsonPrimitive(now),
                    "fp" to JsonPrimitive(fingerprint),
                    "tracks" to JsonArray(tracks.map(::trackToJson)),
                ),
            )
        store.set(QUICK_CACHE_KEY, obj.toString())
    }
}

/** Sidik jari ringkas (FNV-1a 64-bit) dari kunci benih + kunci terblokir; cukup untuk mendeteksi perubahan. */
fun quickPicksFingerprint(
    seedKeys: List<String>,
    blockedKeys: Set<String>,
): String {
    var h = -3750763034362895579L
    fun mix(s: String) {
        for (ch in s) {
            h = (h xor ch.code.toLong()) * 1099511628211L
        }
        h = (h xor 0x1FL) * 1099511628211L
    }
    seedKeys.forEach(::mix)
    mix("|")
    blockedKeys.sorted().forEach(::mix)
    return h.toULong().toString(16)
}
