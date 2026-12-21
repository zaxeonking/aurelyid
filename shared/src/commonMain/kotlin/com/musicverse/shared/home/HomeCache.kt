package com.musicverse.shared.home

import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.withContext
import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.data.dto.asObjectOrNull
import com.musicverse.shared.data.dto.numberOrNull
import com.musicverse.shared.data.storage.KeyValueStore
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private const val HOUR_MS = 3_600_000L

/** Masa berlaku cache (legacy `services/homeFeed.ts`). */
object HomeTtl {
    const val CHART = 6 * HOUR_MS
    const val RADIO = 12 * HOUR_MS
    const val ARTIST = 30 * DAY_MS
    const val GENRES = 7 * DAY_MS
    const val LIST = 6 * HOUR_MS
    const val MOOD = 12 * HOUR_MS
    const val SHELF = 12 * HOUR_MS
    const val PLAYLIST = 12 * HOUR_MS
}

/**
 * Kunci cache Beranda. Awalan `mv:home:`/`mv:browse:` legacy dipertahankan, tetapi versinya `k1` (bukan `v1`):
 * bentuk data Kotlin berbeda dari TypeScript, jadi salinan legacy sengaja tidak dibaca (D21-3). Kunci legacy
 * yang tersisa tidak berbahaya dan boleh dibersihkan kemudian.
 */
object HomeCacheKeys {
    const val CHART_TRACKS = "mv:home:chart-tracks:k1"
    const val CHART_PLAYLISTS = "mv:home:chart-playlists:k1"
    const val NEW_RELEASES = "mv:home:new-releases:k1"
    const val GENRES = "mv:browse:genres:k1"

    fun radio(artistId: String) = "mv:home:radio:k1:$artistId"

    fun artistByName(normalized: String) = "mv:home:artist:k2:$normalized"

    fun artistBySeed(normalized: String) = "mv:home:seed:k1:$normalized"

    fun artistGenres(normalized: String) = "mv:home:artist-genres:k1:$normalized"

    fun genreTracks(genreId: String) = "mv:browse:genre-tracks:k1:$genreId"

    fun genreArtists(genreId: String) = "mv:browse:genre-artists:k1:$genreId"

    fun mood(normalizedQuery: String) = "mv:browse:mood:k1:$normalizedQuery"

    fun shelf(shelfId: String) = "mv:home:shelf:k1:$shelfId"

    fun playlist(playlistId: String) = "mv:home:playlist:k1:$playlistId"

}

/**
 * Cache dengan masa berlaku di atas [KeyValueStore] (legacy `cached()` di `services/homeFeed.ts`). Galat jaringan
 * tidak pernah dilempar: bila gagal dan ada salinan lama, salinan lama dipakai; bila tidak, hasilnya null dan bagian
 * itu tidak tampil. Salinan tidak dihapus bila kedaluwarsa (sengaja, supaya bisa jadi cadangan saat offline).
 */
class HomeCache(
    private val store: KeyValueStore,
    private val clock: Clock,
    /** Tempat baca, bongkar, muat, dan simpan cache. Aplikasi memberi thread latar supaya layar tidak tersendat. */
    private val context: CoroutineContext = EmptyCoroutineContext,
) {
    /**
     * [load] mengembalikan null bila GAGAL atau hasilnya kosong (legacy melempar `Error('empty')` untuk keduanya);
     * hasil null tidak menimpa salinan lama. Alur: salinan segar -> dipakai tanpa jaringan; selain itu [load];
     * [load] null -> salinan lama (bila ada) atau null.
     */
    suspend fun <T : Any> cached(
        key: String,
        ttlMs: Long,
        codec: CacheCodec<T>,
        load: suspend () -> T?,
    ): T? = withContext(context) { read(key, ttlMs, codec, load) }

    private suspend fun <T : Any> read(
        key: String,
        ttlMs: Long,
        codec: CacheCodec<T>,
        load: suspend () -> T?,
    ): T? {
        var stale: T? = null
        val entry = readEntry(key)
        if (entry != null) {
            val decoded = codec.decode(entry.second)
            if (decoded != null) {
                stale = decoded
                if (clock.nowMs() - entry.first < ttlMs) return decoded
            }
        }
        val fresh = load() ?: return stale
        val json =
            buildJsonObject {
                put("at", clock.nowMs())
                put("data", codec.encode(fresh))
            }
        store.set(key, json.toString())
        return fresh
    }

    /** (at, data) bila entri berbentuk `{at: angka, data: ...}`; selain itu null (legacy: `typeof at === 'number'`). */
    private suspend fun readEntry(key: String): Pair<Long, JsonElement>? {
        val raw = store.get(key) ?: return null
        val obj =
            try {
                Json.parseToJsonElement(raw).asObjectOrNull()
            } catch (_: Exception) {
                null
            } ?: return null
        val at = obj["at"].numberOrNull() ?: return null
        val data = obj["data"] ?: return null
        return at.toLong() to data
    }
}
