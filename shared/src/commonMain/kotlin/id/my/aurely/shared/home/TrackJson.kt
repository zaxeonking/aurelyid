package id.my.aurely.shared.home

import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.domain.track.TrackId
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

internal fun trackToJson(track: Track): JsonObject =
    JsonObject(
        mapOf(
            "id" to JsonPrimitive(track.id.value),
            "t" to JsonPrimitive(track.title),
            "a" to JsonPrimitive(track.artistText),
            "al" to JsonPrimitive(track.album),
            "d" to (track.durationSeconds?.let { JsonPrimitive(it) } ?: JsonNull),
            "c" to (track.coverUrl?.let { JsonPrimitive(it) } ?: JsonNull),
            "u" to (track.externalUrl?.let { JsonPrimitive(it) } ?: JsonNull),
            "i" to (track.isrc?.let { JsonPrimitive(it) } ?: JsonNull),
        ),
    )

internal fun trackFromJson(element: JsonElement): Track? {
    val o = element as? JsonObject ?: return null

    fun str(k: String): String? = (o[k] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull

    val id = str("id")?.takeIf { it.isNotBlank() } ?: return null
    val title = str("t")?.takeIf { it.isNotBlank() } ?: return null
    return Track(
        id = TrackId(id),
        title = title,
        artistText = str("a").orEmpty(),
        album = str("al").orEmpty(),
        durationSeconds = (o["d"] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.intOrNull,
        coverUrl = str("c")?.ifEmpty { null },
        externalUrl = str("u")?.ifEmpty { null },
        isrc = str("i")?.ifEmpty { null },
    )
}
