package com.musicverse.shared.data.stored

import com.musicverse.shared.core.error.StorageHealth
import com.musicverse.shared.data.dto.asObjectOrNull
import com.musicverse.shared.data.dto.isJsonTrue
import com.musicverse.shared.data.dto.stringOrNull
import com.musicverse.shared.data.dto.timestamp
import com.musicverse.shared.domain.playlist.LIKED_ID
import com.musicverse.shared.domain.playlist.MAX_USER_PLAYLISTS
import com.musicverse.shared.domain.playlist.MAX_USER_PLAYLIST_TRACKS
import com.musicverse.shared.domain.playlist.USER_PLAYLIST_ID_PREFIX
import com.musicverse.shared.domain.playlist.UserPlaylist
import com.musicverse.shared.domain.playlist.cleanPlaylistName
import com.musicverse.shared.domain.track.Track
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement

/**
 * PEMBACA data "Playlist saya" legacy (`musicverse:my-playlists:v1`, `utils/myPlaylistStorage.ts`). Seperti
 * [readSavedPlaylists]: hanya membaca, memakai nilai JSON yang sudah diparse (kunci/berkas = Fase 10), entri rusak
 * dibuang tanpa memblokir. Format tulis menunggu mesin penyimpanan Fase 10.
 */

/**
 * Padanan `parseMyPlaylist`. Null bila ID tidak berawalan `my-`, nama kosong setelah dirapikan, atau `tracks` bukan
 * array. Lagu rusak dan ID lagu ganda dibuang (yang pertama dipertahankan); paling banyak 1000 lagu pertama.
 */
fun parseUserPlaylist(raw: JsonElement): UserPlaylist? {
    val obj = raw.asObjectOrNull() ?: return null
    val id = obj["id"].stringOrNull()
    val rawName = obj["name"].stringOrNull()
    if (id == null || !id.startsWith(USER_PLAYLIST_ID_PREFIX) || rawName == null) return null
    val name = cleanPlaylistName(rawName) ?: return null
    val array = obj["tracks"] as? JsonArray ?: return null

    val seen = HashSet<String>()
    val tracks = ArrayList<Track>()
    for (item in array) {
        val track = parseStoredTrack(item) ?: continue
        if (!seen.add(track.id.value)) continue
        tracks.add(track)
        if (tracks.size >= MAX_USER_PLAYLIST_TRACKS) break
    }
    val createdAt = obj["createdAt"].timestamp()
    val updatedAt = obj["updatedAt"].timestamp().let { if (it == 0L) createdAt else it }
    return UserPlaylist(
        id = id,
        name = name,
        createdAt = createdAt,
        updatedAt = updatedAt,
        tracks = tracks,
        sourceId = obj["sourceId"].stringOrNull()?.ifEmpty { null },
        pinned = obj["pinned"].isJsonTrue() && id != LIKED_ID,
    )
}

/**
 * Padanan `readMyPlaylists` untuk nilai JSON yang SUDAH diparse. Pembungkus tidak valid (bukan objek, versi bukan 1,
 * `playlists` bukan array) -> kosong + Recovered. ID ganda: yang PERTAMA menang (beda dengan Koleksi, yang memilih
 * `savedAt` terbaru). Maksimum 100; health Ok hanya bila jumlah hasil sama dengan jumlah entri mentah.
 * Tidak menambahkan "Lagu Disukai": itu tugas [com.musicverse.shared.domain.playlist.ensureLiked] di pemanggil.
 */
fun readUserPlaylists(value: JsonElement): StoredRead<UserPlaylist> {
    val obj = value.asObjectOrNull()
    val entries = obj?.get("playlists") as? JsonArray
    if (obj == null || !isVersionOne(obj["version"]) || entries == null) {
        return StoredRead(emptyList(), StorageHealth.Recovered)
    }
    val byId = LinkedHashMap<String, UserPlaylist>()
    for (entry in entries) {
        val parsed = parseUserPlaylist(entry) ?: continue
        if (!byId.containsKey(parsed.id)) byId[parsed.id] = parsed
    }
    val items = byId.values.take(MAX_USER_PLAYLISTS)
    val health = if (items.size == entries.size) StorageHealth.Ok else StorageHealth.Recovered
    return StoredRead(items, health)
}
