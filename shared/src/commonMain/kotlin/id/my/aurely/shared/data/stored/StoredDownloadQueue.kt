package id.my.aurely.shared.data.stored

import id.my.aurely.shared.core.text.trimJs
import id.my.aurely.shared.data.dto.asObjectOrNull
import id.my.aurely.shared.data.dto.isJsonTrue
import id.my.aurely.shared.data.dto.stringOrNull
import id.my.aurely.shared.data.dto.text
import id.my.aurely.shared.domain.download.DEFAULT_DOWNLOAD_QUALITY
import id.my.aurely.shared.domain.download.DEFAULT_FAILURE_TEXT
import id.my.aurely.shared.domain.download.DownloadQuality
import id.my.aurely.shared.domain.download.DownloadSettings
import id.my.aurely.shared.domain.download.FailedDownload
import id.my.aurely.shared.domain.download.SavedDownloadQueue
import id.my.aurely.shared.domain.download.downloadKeyOf
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.domain.track.TrackId
import id.my.aurely.shared.domain.track.parseDurationSeconds
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement

const val DOWNLOAD_SETTINGS_KEY: String = "aurely:download-settings:v1"

fun readDownloadSettings(value: JsonElement?): DownloadSettings {
    val obj = value.asObjectOrNull() ?: return DownloadSettings()
    return DownloadSettings(
        wifiOnly = obj["wifiOnly"].isJsonTrue(),
        chargingOnly = obj["chargingOnly"].isJsonTrue(),
        exportMusic = obj["exportMusic"].isJsonTrue(),
        quality = DownloadQuality.fromStoredName(obj["downloadQuality"].stringOrNull()) ?: DEFAULT_DOWNLOAD_QUALITY,
        thirdPartyFallback = obj["thirdPartyFallback"].isJsonTrue(),
    )
}

internal fun parseQueuedTrack(raw: JsonElement?): Track? {
    val obj = raw.asObjectOrNull() ?: return null
    val title = obj["title"].text()
    if (title.trimJs().isEmpty()) return null
    val artists = obj["artists"].text()
    val url = obj["url"].text()
    val id = obj["id"].text().ifEmpty { "restored-" + downloadKeyOf(title, artists, url) }
    return Track(
        id = TrackId(id),
        title = title,
        artistText = artists,
        album = obj["album"].text(),
        durationSeconds = parseDurationSeconds(obj["duration"].text()),
        coverUrl = obj["cover"].text().ifEmpty { null },
        externalUrl = url.ifEmpty { null },
        isrc = null,
    )
}

fun readDownloadQueue(value: JsonElement?): SavedDownloadQueue {
    val obj = value.asObjectOrNull() ?: return SavedDownloadQueue(emptyList(), emptyList())
    val queue = (obj["queue"] as? JsonArray)?.mapNotNull { parseQueuedTrack(it) }.orEmpty()
    val failed =
        (obj["failed"] as? JsonArray)
            ?.mapNotNull { entry ->
                val item = entry.asObjectOrNull() ?: return@mapNotNull null
                val track = parseQueuedTrack(item["track"]) ?: return@mapNotNull null
                FailedDownload(track, item["message"].stringOrNull() ?: DEFAULT_FAILURE_TEXT)
            }.orEmpty()
    return SavedDownloadQueue(queue, failed)
}
