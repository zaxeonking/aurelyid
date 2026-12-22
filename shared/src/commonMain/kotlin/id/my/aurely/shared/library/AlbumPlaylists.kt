package id.my.aurely.shared.library

import id.my.aurely.shared.data.storage.KeyValueStore
import id.my.aurely.shared.domain.playlist.LIKED_ID
import id.my.aurely.shared.domain.playlist.UserPlaylist
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray

const val ALBUM_PLAYLISTS_KEY = "mv:albumPlaylists:v1"

const val MAX_ALBUM_IDS = 200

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

fun List<UserPlaylist>.albumsOnly(ids: Set<String>): List<UserPlaylist> = filter { it.id in ids && it.id != LIKED_ID }

class AlbumPlaylistStore(
    private val store: KeyValueStore,
) {
    suspend fun read(): Set<String> = parseAlbumIds(store.get(ALBUM_PLAYLISTS_KEY))

    suspend fun write(ids: Set<String>) {
        store.set(ALBUM_PLAYLISTS_KEY, encodeAlbumIds(ids))
    }
}
