package id.my.aurely.shared.data.stored

import id.my.aurely.shared.core.error.StorageHealth
import id.my.aurely.shared.data.dto.asObjectOrNull
import id.my.aurely.shared.data.dto.isJsonTrue
import id.my.aurely.shared.data.dto.numberOrNull
import id.my.aurely.shared.data.dto.text
import id.my.aurely.shared.domain.download.Download
import id.my.aurely.shared.domain.download.isValidAudioFileName
import id.my.aurely.shared.domain.download.isValidCoverFileName
import id.my.aurely.shared.domain.download.isValidDownloadKey
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.domain.track.TrackId
import id.my.aurely.shared.domain.track.parseDurationSeconds
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement

private fun JsonElement?.finiteLongOrZero(): Long = numberOrNull()?.takeIf { it.isFinite() }?.toLong() ?: 0L

fun parseDownload(raw: JsonElement): Download? {
    val obj = raw.asObjectOrNull() ?: return null
    val key = obj["key"].text()
    val fileName = obj["fileName"].text()
    if (!isValidAudioFileName(fileName) || !isValidDownloadKey(key)) return null
    return Download(
        key = key,
        track =
            Track(
                id = TrackId(key),
                title = obj["title"].text(),
                artistText = obj["artists"].text(),
                album = obj["album"].text(),
                durationSeconds = parseDurationSeconds(obj["duration"].text()),
                coverUrl = obj["cover"].text().ifBlank { null },
                externalUrl = obj["url"].text().ifEmpty { null },
                isrc = null,
            ),
        fileName = fileName,
        coverFileName = obj["coverFileName"].text().takeIf { isValidCoverFileName(it) },
        bytes = obj["bytes"].finiteLongOrZero(),
        savedAt = obj["savedAt"].finiteLongOrZero(),
        tagged = obj["tagged"].isJsonTrue(),
    )
}

fun parseDownloadMeta(
    raw: JsonElement,
    key: String,
): Download? = parseDownload(raw)?.takeIf { it.key == key }

fun readDownloads(value: JsonElement): StoredRead<Download> {
    val entries =
        value.asObjectOrNull()?.get("items") as? JsonArray
            ?: return StoredRead(emptyList(), StorageHealth.Recovered)
    val parsed = entries.mapNotNull { parseDownload(it) }
    val health = if (parsed.size == entries.size) StorageHealth.Ok else StorageHealth.Recovered
    return StoredRead(parsed, health)
}
