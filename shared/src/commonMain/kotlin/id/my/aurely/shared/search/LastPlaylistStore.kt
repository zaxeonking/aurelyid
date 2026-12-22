package id.my.aurely.shared.search

import id.my.aurely.shared.data.storage.KeyValueStore
import id.my.aurely.shared.data.stored.parseSavedPlaylist
import id.my.aurely.shared.domain.playlist.PlaylistKind
import id.my.aurely.shared.domain.playlist.RemotePlaylist
import id.my.aurely.shared.domain.track.formatDuration
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

const val LAST_PLAYLIST_KEY = "aurely:last-playlist:v1"

class LastPlaylistStore(
    private val store: KeyValueStore,
) {
    suspend fun load(): RemotePlaylist? {
        val raw = store.get(LAST_PLAYLIST_KEY) ?: return null
        val parsed =
            try {
                parseSavedPlaylist(Json.parseToJsonElement(raw))?.playlist
            } catch (_: Exception) {
                return null
            }
        if (parsed == null || parsed.kind != PlaylistKind.Remote) {
            store.remove(LAST_PLAYLIST_KEY)
            return null
        }
        return parsed
    }

    suspend fun save(playlist: RemotePlaylist) {
        if (playlist.kind == PlaylistKind.SearchResult) return
        store.set(LAST_PLAYLIST_KEY, encodeLastPlaylist(playlist))
    }

    suspend fun clear() {
        store.remove(LAST_PLAYLIST_KEY)
    }
}

internal fun encodeLastPlaylist(playlist: RemotePlaylist): String =
    buildJsonObject {
        put("id", playlist.id)
        put("url", playlist.url)
        put("title", playlist.title)
        put("cover", playlist.coverUrl ?: "")
        playlist.author?.let { put("author", it) }
        put(
            "tracks",
            JsonArray(
                playlist.tracks.map { track ->
                    buildJsonObject {
                        put("id", track.id.value)
                        put("title", track.title)
                        put("artists", track.artistText)
                        put("album", track.album)
                        put("duration", track.durationSeconds?.let { formatDuration(it.toDouble()) } ?: "")
                        put("cover", track.coverUrl ?: "")
                        put("url", track.externalUrl ?: "")
                    }
                },
            ),
        )
    }.toString()
