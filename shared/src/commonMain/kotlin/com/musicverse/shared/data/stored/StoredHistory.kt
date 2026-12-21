package com.musicverse.shared.data.stored

import com.musicverse.shared.core.error.StorageHealth
import com.musicverse.shared.core.text.trimJs
import com.musicverse.shared.data.dto.asObjectOrNull
import com.musicverse.shared.data.dto.isJsonTrue
import com.musicverse.shared.data.dto.numberOrNull
import com.musicverse.shared.data.dto.stringOrNull
import com.musicverse.shared.data.dto.text
import com.musicverse.shared.data.dto.timestamp
import com.musicverse.shared.domain.history.MAX_RECENT_PLAYS
import com.musicverse.shared.domain.history.PlayLogEntry
import com.musicverse.shared.domain.history.RecentPlay
import com.musicverse.shared.domain.history.recentKey
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import com.musicverse.shared.domain.track.parseDurationSeconds
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement

/**
 * PEMBACA riwayat legacy: "Baru diputar" (`musicverse:recent:v1`, `libraryStorage.ts`) dan log pemutaran lengkap
 * (`musicverse:play-log:v1`, `playLog.ts`). Hanya membaca nilai JSON yang sudah diparse (kunci/berkas = Fase 10).
 * Penulis, `addRecentPlay`, `appendPlayLog`, `mergeNativePlays` (jendela dedupe 30 dtk / 90 dtk / 15 mnt) dan statistik
 * adalah logika repository (Fase 11/22), bukan model/mapping.
 */
private val PLAYLIST_ID_PATTERN = Regex("[A-Za-z0-9]{22}")

/**
 * Padanan `parseRecentPlay`. Lagu lewat [parseStoredTrack] (id/judul/URL wajib); `playedAt` tak valid -> 0;
 * `playlistId` hanya bila tepat 22 karakter alfanumerik; `playlistTitle` hanya bila `playlistId` ada dan judulnya
 * tak kosong menurut `trim()` JS (nilainya tidak dipangkas).
 */
fun parseRecentPlay(raw: JsonElement): RecentPlay? {
    val obj = raw.asObjectOrNull() ?: return null
    val track = obj["track"]?.let { parseStoredTrack(it) } ?: return null
    val playlistId = obj["playlistId"].stringOrNull()?.takeIf { PLAYLIST_ID_PATTERN.matches(it) }
    val title = obj["playlistTitle"].stringOrNull()?.takeIf { it.trimJs().isNotEmpty() }
    return RecentPlay(
        track = track,
        playedAt = obj["playedAt"].timestamp(),
        playlistId = playlistId,
        playlistTitle = if (playlistId != null) title else null,
    )
}

/**
 * Padanan `readRecentPlays`: pembungkus tidak valid (bukan objek, versi bukan 1, `items` bukan array) -> kosong +
 * Recovered. Entri rusak dibuang (health Recovered). Lalu urut `playedAt` menurun (stabil), satu entri per
 * [recentKey] (yang terbaru), maksimum 20. Duplikat dan batas 20 TIDAK memengaruhi health.
 */
fun readRecentPlays(value: JsonElement): StoredRead<RecentPlay> {
    val obj = value.asObjectOrNull()
    val entries = obj?.get("items") as? JsonArray
    if (obj == null || !isVersionOne(obj["version"]) || entries == null) {
        return StoredRead(emptyList(), StorageHealth.Recovered)
    }
    val parsed = entries.mapNotNull { parseRecentPlay(it) }
    val health = if (parsed.size == entries.size) StorageHealth.Ok else StorageHealth.Recovered
    val seen = HashSet<String>()
    val items =
        parsed
            .sortedByDescending { it.playedAt }
            .filter { seen.add(recentKey(it.track)) }
            .take(MAX_RECENT_PLAYS)
    return StoredRead(items, health)
}

/**
 * Lagu di log pemutaran. SENGAJA lebih longgar daripada [parseStoredTrack] (seperti legacy): id/judul/URL harus string
 * tetapi boleh kosong; field teks lain bertipe salah -> kosong; field tambahan dibuang.
 */
private fun parsePlayLogTrack(raw: JsonElement?): Track? {
    val t = raw.asObjectOrNull() ?: return null
    val id = t["id"].stringOrNull() ?: return null
    val title = t["title"].stringOrNull() ?: return null
    val url = t["url"].stringOrNull() ?: return null
    return Track(
        id = TrackId(id),
        title = title,
        artistText = t["artists"].text(),
        album = t["album"].text(),
        durationSeconds = parseDurationSeconds(t["duration"].text()),
        coverUrl = t["cover"].text().ifBlank { null },
        externalUrl = url,
        isrc = null,
    )
}

/**
 * Padanan `readPlayLog`: nilai bukan objek atau tanpa `items` array -> kosong (versi TIDAK diperiksa, tanpa health).
 * Entri tanpa lagu valid atau `at` bukan angka dibuang. `at` boleh nol atau negatif (tanpa batas bawah, beda dengan
 * `timestamp`); pecahan dipotong ke bawah. Hasil urut `at` menurun (stabil, tanpa dedupe, tanpa batas 1500: itu urusan
 * penulis).
 */
fun readPlayLog(value: JsonElement): List<PlayLogEntry> {
    val items = value.asObjectOrNull()?.get("items") as? JsonArray ?: return emptyList()
    val list = ArrayList<PlayLogEntry>()
    for (raw in items) {
        val obj = raw.asObjectOrNull() ?: continue
        val track = parsePlayLogTrack(obj["track"]) ?: continue
        val at = obj["at"].numberOrNull() ?: continue
        list.add(PlayLogEntry(track, at.toLong(), obj["native"].isJsonTrue()))
    }
    return list.sortedByDescending { it.at }
}
