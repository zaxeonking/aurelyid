package id.my.aurely.shared.data.dto

import id.my.aurely.shared.core.error.MvError
import id.my.aurely.shared.core.result.Outcome
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

data class SpotifyTrackInfoDto(
    val title: String,
    val artist: String,
    val duration: String,
    val thumbnail: String,
)

fun parseSpotifyTrackResponse(body: JsonElement): Outcome<SpotifyTrackInfoDto, MvError.BadResponse> {
    fun bad(code: String) = Outcome.Err(MvError.BadResponse(code))

    val obj = body.asObjectOrNull() ?: return bad(PlaybackParseError.NOT_OBJECT)
    val status =
        (obj["status"] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull
            ?: return bad(PlaybackParseError.MISSING_STATUS)
    if (!status) return bad(PlaybackParseError.STATUS_FALSE)
    val data = obj["data"].asObjectOrNull() ?: return bad(PlaybackParseError.DATA_INCOMPLETE)
    return Outcome.Ok(
        SpotifyTrackInfoDto(
            title = data["title"].text(),
            artist = data["artist"].text(),
            duration = data["duration"].text(),
            thumbnail = data["thumbnail"].text(),
        ),
    )
}

fun parseSpotifyTrackResponse(body: String): Outcome<SpotifyTrackInfoDto, MvError.BadResponse> {
    val element =
        when (val parsed = parseJsonText(body, PlaybackParseError.NOT_JSON)) {
            is Outcome.Err -> return parsed
            is Outcome.Ok -> parsed.value
        }
    return parseSpotifyTrackResponse(element)
}
