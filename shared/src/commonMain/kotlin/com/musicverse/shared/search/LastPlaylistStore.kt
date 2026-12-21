package com.musicverse.shared.search

import com.musicverse.shared.data.storage.KeyValueStore
import com.musicverse.shared.data.stored.parseSavedPlaylist
import com.musicverse.shared.domain.playlist.PlaylistKind
import com.musicverse.shared.domain.playlist.RemotePlaylist
import com.musicverse.shared.domain.track.formatDuration
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Kunci legacy `utils/playlistStorage.ts`; sudah ikut diimpor sebagai `Setting` (`LegacyKeys.classifyLegacyKey`). */
const val LAST_PLAYLIST_KEY = "musicverse:last-playlist:v1"

/**
 * Playlist terakhir yang dimuat dari tautan (legacy `saveLastPlaylist`/`loadLastPlaylist`/`clearLastPlaylist`).
 * Bentuk JSON legacy (`PlaylistDetail`: `cover`/`artists`/`duration` bertipe teks) dipertahankan supaya data hasil
 * impor dari aplikasi lama terbaca. Hasil cari ([PlaylistKind.SearchResult]) tidak pernah disimpan (legacy:
 * `source !== 'search'`).
 *
 * Penyimpangan kecil: pembaca memakai `parseSavedPlaylist` (Koleksi), yang membuang lagu rusak dan menolak playlist
 * yang `id`-nya tidak sama dengan ID pada tautan; legacy menolak SELURUH playlist bila satu lagu rusak dan tidak
 * mencocokkan ID. Data yang ditulis legacy dan Kotlin selalu memenuhi keduanya, jadi selisihnya hanya pada data
 * rusak.
 */
class LastPlaylistStore(
    private val store: KeyValueStore,
) {
    /**
     * null bila belum ada, JSON tidak terbaca (dibiarkan, seperti legacy), atau strukturnya tidak valid (kunci
     * dihapus, seperti legacy).
     */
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

    /** Hasil cari diabaikan. Galat tulis diabaikan (legacy: penyimpanan penuh/diblokir = tanpa cache). */
    suspend fun save(playlist: RemotePlaylist) {
        if (playlist.kind == PlaylistKind.SearchResult) return
        store.set(LAST_PLAYLIST_KEY, encodeLastPlaylist(playlist))
    }

    suspend fun clear() {
        store.remove(LAST_PLAYLIST_KEY)
    }
}

/** Bentuk `PlaylistDetail` legacy. `author` hanya ditulis bila ada (legacy: `undefined` = kolom tidak ada). */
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
