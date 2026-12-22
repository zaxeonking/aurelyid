package id.my.aurely.shared.data.dto

import id.my.aurely.shared.core.error.MvError
import id.my.aurely.shared.core.error.PlayerErrorCode
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.core.text.trimJs
import id.my.aurely.shared.domain.track.isSafeHttpUrl
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

data class KyzzAudioDto(
    val audioUrl: String,
    val title: String,
    val artist: String,
    val album: String,
    val duration: String,
    val image: String,
) {
    override fun toString(): String = "KyzzAudioDto(title=$title, artist=$artist, album=$album)"
}

object KyzzParseError {
    const val NOT_JSON = "kyzz_not_json"
}

fun parseKyzzResponse(body: JsonElement): Outcome<KyzzAudioDto, MvError> {
    fun bad(code: String) = Outcome.Err(MvError.BadResponse(code))

    val obj = body.asObjectOrNull() ?: return bad(PlaybackParseError.NOT_OBJECT)
    val status =
        (obj["status"] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull
            ?: return bad(PlaybackParseError.MISSING_STATUS)
    if (!status) return bad(PlaybackParseError.STATUS_FALSE)

    val data = obj["data"].asObjectOrNull() ?: return bad(PlaybackParseError.DATA_INCOMPLETE)
    val url = data["url"].text().trimJs()
    if (url.isEmpty() || !isSafeHttpUrl(url)) return Outcome.Err(MvError.Playback(PlayerErrorCode.NoAudio))

    val meta = data["metadata"].asObjectOrNull()
    return Outcome.Ok(
        KyzzAudioDto(
            audioUrl = url,
            title = meta?.get("name").text(),
            artist = meta?.get("artist").text(),
            album = meta?.get("album").text(),
            duration = meta?.get("duration").text(),
            image = meta?.get("image").text(),
        ),
    )
}

fun parseKyzzResponse(body: String): Outcome<KyzzAudioDto, MvError> {
    val element =
        when (val parsed = parseJsonText(body, KyzzParseError.NOT_JSON)) {
            is Outcome.Err -> return parsed
            is Outcome.Ok -> parsed.value
        }
    return parseKyzzResponse(element)
}
