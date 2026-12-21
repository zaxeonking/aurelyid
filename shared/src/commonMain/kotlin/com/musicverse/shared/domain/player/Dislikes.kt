package com.musicverse.shared.domain.player

import com.musicverse.shared.data.storage.KeyValueStore
import com.musicverse.shared.domain.track.Track
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** Kunci baru (fitur baru): larik JSON berisi [radioTrackKey] lagu yang ditandai "tidak suka". */
const val DISLIKES_KEY: String = "mv2:dislikes:v1"

/** Batas daftar; yang tertua dibuang agar KV tidak membengkak. */
const val MAX_DISLIKES: Int = 2000

/**
 * Lagu "tidak suka": tidak pernah dipilih radio otomatis/Mulai radio. Tidak menyentuh antrean yang pengguna susun
 * sendiri atau playlist. Kuncinya [radioTrackKey] (judul + artis pertama), jadi versi lagu yang sama dari sumber lain
 * ikut terblokir.
 */
class DislikedTracks(
    private val store: KeyValueStore,
) {
    private val keys = MutableStateFlow<List<String>>(emptyList())
    private var loaded = false

    /** Kunci yang terblokir (urutan: tertua dulu). */
    val blocked: StateFlow<List<String>> get() = keys

    suspend fun restore() {
        keys.value = parseDislikes(store.get(DISLIKES_KEY))
        loaded = true
    }

    suspend fun keySet(): Set<String> {
        if (!loaded) restore()
        return keys.value.toHashSet()
    }

    fun isDisliked(track: Track): Boolean = radioTrackKey(track) in keys.value

    /** Tandai/batalkan. Mengembalikan daftar baru; no-op bila sudah sesuai. */
    suspend fun set(
        track: Track,
        disliked: Boolean,
    ) {
        if (!loaded) restore()
        val key = radioTrackKey(track)
        if (key.isBlank() || key == "|") return
        val current = keys.value
        val next =
            if (disliked) {
                if (key in current) return
                (current + key).takeLast(MAX_DISLIKES)
            } else {
                if (key !in current) return
                current - key
            }
        keys.value = next
        store.set(DISLIKES_KEY, dislikesText(next))
    }

    suspend fun clear() {
        keys.value = emptyList()
        loaded = true
        store.remove(DISLIKES_KEY)
    }
}

/** Data rusak/bukan larik = kosong; elemen bukan teks dibuang; duplikat dibuang (urutan pertama menang). */
fun parseDislikes(raw: String?): List<String> {
    if (raw == null) return emptyList()
    val array =
        try {
            Json.parseToJsonElement(raw) as? JsonArray
        } catch (_: Exception) {
            null
        } ?: return emptyList()
    val seen = LinkedHashSet<String>()
    for (e in array) (e as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.takeIf { it.isNotBlank() }?.let { seen += it }
    return seen.toList().takeLast(MAX_DISLIKES)
}

fun dislikesText(keys: List<String>): String = JsonArray(keys.map { JsonPrimitive(it) }).toString()
