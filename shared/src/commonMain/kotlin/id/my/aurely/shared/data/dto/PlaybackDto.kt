package id.my.aurely.shared.data.dto

import id.my.aurely.shared.core.error.MvError
import id.my.aurely.shared.core.error.PlayerErrorCode
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.core.text.trimJs
import id.my.aurely.shared.domain.track.isSafeHttpUrl
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlin.math.abs

data class PlaybackDataDto(
    val title: String,
    val artist: String,
    val album: String,
    val duration: String,
    val year: Int?,
    val cover: String,
    val spotifyUrl: String,
    val mp3Url: String,
) {
    override fun toString(): String = "PlaybackDataDto(title=$title, artist=$artist, album=$album, year=$year)"
}

data class PlaybackResponseDto(
    val author: String?,
    val data: PlaybackDataDto,
)

object PlaybackParseError {
    const val NOT_OBJECT = "not_object"
    const val MISSING_STATUS = "missing_status"
    const val STATUS_FALSE = "status_false"
    const val DATA_INCOMPLETE = "data_incomplete"
    const val INVALID_AUDIO_URL = "invalid_audio_url"
    const val NOT_JSON = "not_json"
}

private fun JsonElement?.yearOrNull(): Int? {
    val d = numberOrNull() ?: return null
    if (d.isNaN() || d.isInfinite() || abs(d) > Int.MAX_VALUE) return null
    return d.toInt()
}

fun parsePlaybackResponse(body: JsonElement): Outcome<PlaybackResponseDto, MvError> {
    fun bad(code: String) = Outcome.Err(MvError.BadResponse(code))

    val obj = body.asObjectOrNull() ?: return bad(PlaybackParseError.NOT_OBJECT)
    val statusPrimitive = obj["status"] as? JsonPrimitive
    val status =
        statusPrimitive?.takeIf { !it.isString }?.booleanOrNull
            ?: return bad(PlaybackParseError.MISSING_STATUS)
    if (!status) return bad(PlaybackParseError.STATUS_FALSE)

    val data = obj["data"].asObjectOrNull() ?: return bad(PlaybackParseError.DATA_INCOMPLETE)

    val mp3Url = data["mp3_url"].text().trimJs()
    if (mp3Url.isEmpty()) return Outcome.Err(MvError.Playback(PlayerErrorCode.NoAudio))
    if (!isSafeHttpUrl(mp3Url)) return bad(PlaybackParseError.INVALID_AUDIO_URL)

    return Outcome.Ok(
        PlaybackResponseDto(
            author = obj["author"].stringOrNull(),
            data =
                PlaybackDataDto(
                    title = data["title"].text(),
                    artist = data["artist"].text(),
                    album = data["album"].text(),
                    duration = data["duration"].text(),
                    year = data["year"].yearOrNull(),
                    cover = data["cover"].text(),
                    spotifyUrl = data["spotify_url"].text(),
                    mp3Url = mp3Url,
                ),
        ),
    )
}

fun parsePlaybackResponse(body: String): Outcome<PlaybackResponseDto, MvError> {
    val element =
        when (val parsed = parseJsonText(body, PlaybackParseError.NOT_JSON)) {
            is Outcome.Err -> return parsed
            is Outcome.Ok -> parsed.value
        }
    return parsePlaybackResponse(element)
}
