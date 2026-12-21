package com.musicverse.shared.library

import com.musicverse.shared.data.storage.KeyValueStore
import com.musicverse.shared.domain.playlist.LIKED_ID
import com.musicverse.shared.domain.playlist.UserPlaylist
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray

/**
 * Kunci daftar id playlist yang ditandai sebagai ALBUM (album dari akun Spotify/YouTube Music yang disimpan ke bagian
 * Album). Berawalan `mv:` supaya ikut Cadangan/Pulihkan. Album tetap playlist buatan biasa (lagu, pemutaran, ganti nama,
 * hapus tidak berubah); tanda ini hanya menentukan letaknya: halaman Album, bukan daftar Playlist di Pustaka.
 */
const val ALBUM_PLAYLISTS_KEY = "mv:albumPlaylists:v1"

const val MAX_ALBUM_IDS = 200

/** Toleran: bukan array = kosong; elemen bukan teks / kosong dilewati; id kembar dibuang; "Lagu Disukai" tak pernah album. */
fun parseAlbumIds(raw: String?): Set<String> {
    if (raw == null) return emptySet()
    val array =
        try {
            Json.parseToJsonElement(raw) as? JsonArray
        } catch (_: Exception) {
            null
        } ?: return emptySet()
    val out = LinkedHashSet<String>()
    for (item in array) {
        val id = (item as? JsonPrimitive)?.takeIf { it.isString }?.content ?: continue
        if (id.isEmpty() || id == LIKED_ID) continue
        out += id
        if (out.size >= MAX_ALBUM_IDS) break
    }
    return out
}

fun encodeAlbumIds(ids: Set<String>): String = buildJsonArray { ids.forEach { add(JsonPrimitive(it)) } }.toString()

/** [ids] setelah [id] ditandai ([album] = true) atau dilepas tandanya. "Lagu Disukai" diabaikan. */
fun albumIdsWith(
    ids: Set<String>,
    id: String,
    album: Boolean,
): Set<String> =
    when {
        id == LIKED_ID -> ids
        album -> if (id in ids) ids else (LinkedHashSet(ids).also { it.add(id) }).toSet()
        else -> ids - id
    }

/** Playlist buatan yang ditandai album, urut seperti [this]. "Lagu Disukai" tak pernah ikut. */
fun List<UserPlaylist>.albumsOnly(ids: Set<String>): List<UserPlaylist> = filter { it.id in ids && it.id != LIKED_ID }

/** Penyimpanan tanda album di [KeyValueStore] ([ALBUM_PLAYLISTS_KEY]). Bacaan rusak = kosong. */
class AlbumPlaylistStore(
    private val store: KeyValueStore,
) {
    suspend fun read(): Set<String> = parseAlbumIds(store.get(ALBUM_PLAYLISTS_KEY))

    suspend fun write(ids: Set<String>) {
        store.set(ALBUM_PLAYLISTS_KEY, encodeAlbumIds(ids))
    }
}
