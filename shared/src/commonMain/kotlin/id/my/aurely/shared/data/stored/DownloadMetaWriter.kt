package id.my.aurely.shared.data.stored

import id.my.aurely.shared.domain.download.Download
import id.my.aurely.shared.domain.track.formatDuration
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

fun buildDownloadMetaJson(download: Download): String {
    val track = download.track
    val fields = LinkedHashMap<String, kotlinx.serialization.json.JsonElement>()
    fields["key"] = JsonPrimitive(download.key)
    fields["title"] = JsonPrimitive(track.title)
    fields["artists"] = JsonPrimitive(track.artistText)
    fields["album"] = JsonPrimitive(track.album)
    fields["duration"] = JsonPrimitive(formatDuration(track.durationSeconds?.toDouble()))
    fields["url"] = JsonPrimitive(track.externalUrl.orEmpty())
    fields["cover"] = JsonPrimitive(track.coverUrl.orEmpty())
    fields["fileName"] = JsonPrimitive(download.fileName)
    download.coverFileName?.let { fields["coverFileName"] = JsonPrimitive(it) }
    fields["bytes"] = JsonPrimitive(download.bytes)
    fields["savedAt"] = JsonPrimitive(download.savedAt)
    if (download.tagged) fields["tagged"] = JsonPrimitive(true)
    return JsonObject(fields).toString()
}
