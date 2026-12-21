package com.musicverse.shared.search

import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.text.collapseJsWhitespace
import com.musicverse.shared.core.text.trimJs
import com.musicverse.shared.data.storage.KeyValueStore
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray

/** Kunci legacy `musicverse:search-history:v1` dipertahankan supaya data hasil impor langsung terbaca. */
const val SEARCH_HISTORY_KEY = "musicverse:search-history:v1"

/**
 * Riwayat pencarian mode Podcast, terpisah dari riwayat lagu (tidak ikut bahan rekomendasi Beranda).
 * Berawalan `mv:` supaya ikut Cadangan/Pulihkan (`isBackupKey`).
 */
const val PODCAST_SEARCH_HISTORY_KEY = "mv:podcastSearchHistory:v1"

/** Maks. kata kunci tersimpan (legacy `MAX_ITEMS`). */
const val MAX_SEARCH_HISTORY = 20

private const val MIN_RECORDED_LENGTH = 2
private const val MAX_RECORDED_LENGTH = 80

/**
 * Padanan `readSearchHistory`: bukan array valid -> kosong; hanya string yang bukan kosong setelah `trim()` JS;
 * terbaru dulu; maks. 20. Elemen disimpan APA ADANYA (tidak dipangkas), seperti legacy.
 */
fun parseSearchHistory(raw: String?): List<String> {
    if (raw == null) return emptyList()
    val array =
        try {
            Json.parseToJsonElement(raw) as? JsonArray
        } catch (_: Exception) {
            null
        } ?: return emptyList()
    return array
        .mapNotNull { el ->
            val p = el as? JsonPrimitive
            if (p != null && p.isString && p.content.trimJs() != "") p.content else null
        }.take(MAX_SEARCH_HISTORY)
}

/**
 * Padanan `recordSearch` (murni): `trim()` JS lalu deret spasi JS -> satu spasi; ditolak (null) bila panjang < 2 atau
 * > 80; duplikat tanpa beda huruf besar/kecil dibuang, yang baru di depan; maks. 20. Tautan Spotify tidak dicatat
 * (pemanggil hanya mencatat kueri jenis [ImportInput.Search]).
 */
fun recordSearchIn(
    history: List<String>,
    query: String,
): List<String>? {
    val text = query.trimJs().collapseJsWhitespace()
    if (text.length < MIN_RECORDED_LENGTH || text.length > MAX_RECORDED_LENGTH) return null
    val lower = text.lowercase()
    return (listOf(text) + history.filter { it.lowercase() != lower }).take(MAX_SEARCH_HISTORY)
}

/** Riwayat kata kunci di [KeyValueStore]. Bacaan rusak = kosong; tulis gagal dikembalikan, tidak dilempar. */
class SearchHistoryStore(
    private val store: KeyValueStore,
    /** Kunci `kv`; riwayat Podcast memakai [PODCAST_SEARCH_HISTORY_KEY] supaya terpisah dari riwayat lagu. */
    private val key: String = SEARCH_HISTORY_KEY,
) {
    suspend fun read(): List<String> = parseSearchHistory(store.get(key))

    /** Mengembalikan daftar terbaru; kueri yang ditolak ([recordSearchIn] null) tidak menulis apa pun. */
    suspend fun record(query: String): List<String> {
        val current = read()
        val next = recordSearchIn(current, query) ?: return current
        store.set(key, encode(next))
        return next
    }

    suspend fun clear(): AppResult<Unit> = store.set(key, encode(emptyList()))

    private fun encode(items: List<String>): String =
        buildJsonArray { items.forEach { add(JsonPrimitive(it)) } }.toString()
}
