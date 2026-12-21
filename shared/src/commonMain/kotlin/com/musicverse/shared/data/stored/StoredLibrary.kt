package com.musicverse.shared.data.stored

import com.musicverse.shared.core.error.StorageHealth
import com.musicverse.shared.core.text.trimJs
import com.musicverse.shared.data.dto.asObjectOrNull
import com.musicverse.shared.data.dto.stringOrNull
import com.musicverse.shared.data.dto.text
import com.musicverse.shared.data.dto.timestamp
import com.musicverse.shared.domain.playlist.PlaylistKind
import com.musicverse.shared.domain.playlist.RemotePlaylist
import com.musicverse.shared.domain.playlist.SavedPlaylist
import com.musicverse.shared.domain.track.PlaylistUrlValidation
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import com.musicverse.shared.domain.track.parseDurationSeconds
import com.musicverse.shared.domain.track.parseMusicLink
import com.musicverse.shared.domain.track.validateSpotifyPlaylistUrl
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

/**
 * PEMBACA data Koleksi legacy (`musicverse:library:v1`, `utils/libraryStorage.ts`). Hanya membaca: format tulis
 * Kotlin bergantung pada mesin penyimpanan yang dipilih di Fase 10 (SQLDelight vs Room) dan belum diputuskan.
 * Data dianggap tidak tepercaya: entri rusak dibuang, bukan memblokir (legacy + `05` §6).
 */
const val STORAGE_VERSION = 1
const val MAX_SAVED_PLAYLISTS = 30

data class StoredRead<T>(
    val items: List<T>,
    val health: StorageHealth,
)

/** Padanan `parseStoredTrack`: id, judul, url wajib; sisanya kosong bila hilang. Tanpa field lain (whitelist). */
fun parseStoredTrack(raw: JsonElement): Track? {
    val obj = raw.asObjectOrNull() ?: return null
    val id = obj["id"].stringOrNull()
    if (id.isNullOrEmpty()) return null
    val title = obj["title"].stringOrNull()
    if (title == null || title.trimJs().isEmpty()) return null
    val url = obj["url"].stringOrNull()
    if (url == null || url.trimJs().isEmpty()) return null
    return Track(
        id = TrackId(id),
        title = title,
        artistText = obj["artists"].text(),
        album = obj["album"].text(),
        durationSeconds = parseDurationSeconds(obj["duration"].text()),
        coverUrl = obj["cover"].text().ifBlank { null },
        externalUrl = url,
        isrc = null,
    )
}

/** Padanan `parseTracks`: bukan array -> null; ID ganda dibuang (yang pertama dipertahankan). */
private fun parseTracks(raw: JsonElement?): List<Track>? {
    val array = raw as? JsonArray ?: return null
    val seen = HashSet<String>()
    val tracks = ArrayList<Track>()
    for (item in array) {
        val track = parseStoredTrack(item) ?: continue
        if (!seen.add(track.id.value)) continue
        tracks.add(track)
    }
    return tracks
}

/** Padanan `parseSavedPlaylist`. Null bila struktur wajib tidak valid. */
fun parseSavedPlaylist(raw: JsonElement): SavedPlaylist? {
    val obj = raw.asObjectOrNull() ?: return null
    val id = obj["id"].stringOrNull()
    val url = obj["url"].stringOrNull()
    if (id.isNullOrEmpty() || url == null) return null
    val title = obj["title"].stringOrNull()
    if (title == null || title.trimJs().isEmpty()) return null
    // `author` ada tetapi bukan string (termasuk null JSON) -> ditolak, seperti legacy (`!== undefined`).
    val authorElement = obj["author"]
    if (authorElement != null && authorElement.stringOrNull() == null) return null

    val tracks = parseTracks(obj["tracks"]) ?: return null
    val savedAt = obj["savedAt"].timestamp()
    val cover = obj["cover"].text().ifBlank { null }

    if (obj["source"].stringOrNull() == "search") {
        if (url.trimJs().isEmpty() || tracks.isEmpty()) return null
        return SavedPlaylist(
            playlist =
                RemotePlaylist(
                    id = id,
                    url = url.trimJs(),
                    title = title.trimJs(),
                    coverUrl = cover,
                    author = null,
                    tracks = tracks,
                    kind = PlaylistKind.SearchResult,
                    related = emptyList(),
                ),
            savedAt = savedAt,
        )
    }

    val validation = validateSpotifyPlaylistUrl(url)
    // Spotify: ID tautan = id. Apple Music / YouTube Music: id = kunci tautan (`apple:playlist:pl.x`, `ytm:album:MPRE...`).
    val normalizedUrl =
        if (validation is PlaylistUrlValidation.Valid && validation.playlistId == id) {
            validation.normalizedUrl
        } else {
            parseMusicLink(url)?.takeIf { it.key == id }?.normalizedUrl ?: return null
        }
    return SavedPlaylist(
        playlist =
            RemotePlaylist(
                id = id,
                url = normalizedUrl,
                title = title.trimJs(),
                coverUrl = cover,
                author = authorElement.stringOrNull()?.ifEmpty { null },
                tracks = tracks,
                kind = PlaylistKind.Remote,
                related = emptyList(),
            ),
        savedAt = savedAt,
    )
}

internal fun isVersionOne(element: JsonElement?): Boolean {
    val p = element as? JsonPrimitive ?: return false
    return !p.isString && p.doubleOrNull == STORAGE_VERSION.toDouble()
}

/**
 * Padanan `readSavedPlaylists` untuk nilai JSON yang SUDAH diparse (membaca berkas/kunci = Fase 10).
 * Pembungkus tidak valid -> kosong + Recovered. ID ganda: yang `savedAt`-nya lebih baru (atau sama) menang dengan
 * posisi pertama dipertahankan. Entri hasil-cari dibuang diam-diam (bukan data rusak), maksimum 30.
 */
fun readSavedPlaylists(value: JsonElement): StoredRead<SavedPlaylist> {
    val obj = value.asObjectOrNull()
    val entries = obj?.get("playlists") as? JsonArray
    if (obj == null || !isVersionOne(obj["version"]) || entries == null) {
        return StoredRead(emptyList(), StorageHealth.Recovered)
    }
    val parsed = entries.mapNotNull { parseSavedPlaylist(it) }
    val baseHealth = if (parsed.size == entries.size) StorageHealth.Ok else StorageHealth.Recovered

    val byId = LinkedHashMap<String, SavedPlaylist>()
    for (item in parsed) {
        val existing = byId[item.playlist.id]
        if (existing == null || item.savedAt >= existing.savedAt) byId[item.playlist.id] = item
    }
    val items =
        byId.values
            .filter { it.playlist.kind != PlaylistKind.SearchResult }
            .take(MAX_SAVED_PLAYLISTS)
    val health = if (byId.size == parsed.size) baseHealth else StorageHealth.Recovered
    return StoredRead(items, health)
}
