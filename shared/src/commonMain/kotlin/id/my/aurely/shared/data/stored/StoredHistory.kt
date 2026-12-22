package id.my.aurely.shared.data.stored

import id.my.aurely.shared.core.error.StorageHealth
import id.my.aurely.shared.core.text.trimJs
import id.my.aurely.shared.data.dto.asObjectOrNull
import id.my.aurely.shared.data.dto.isJsonTrue
import id.my.aurely.shared.data.dto.numberOrNull
import id.my.aurely.shared.data.dto.stringOrNull
import id.my.aurely.shared.data.dto.text
import id.my.aurely.shared.data.dto.timestamp
import id.my.aurely.shared.domain.history.MAX_RECENT_PLAYS
import id.my.aurely.shared.domain.history.PlayLogEntry
import id.my.aurely.shared.domain.history.RecentPlay
import id.my.aurely.shared.domain.history.recentKey
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.domain.track.TrackId
import id.my.aurely.shared.domain.track.parseDurationSeconds
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement

private val PLAYLIST_ID_PATTERN = Regex("[A-Za-z0-9]{22}")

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
