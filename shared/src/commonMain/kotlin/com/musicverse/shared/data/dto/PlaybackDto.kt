package com.musicverse.shared.data.dto

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.error.PlayerErrorCode
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.text.trimJs
import com.musicverse.shared.domain.track.isSafeHttpUrl
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlin.math.abs

/**
 * Isi `data` pada respons `/api/spotifyplay` yang sudah divalidasi (legacy `SpotifyApiPlaybackData`).
 *
 * [mp3Url] adalah URL sementara dari pihak ketiga dan TIDAK dipakai untuk memutar (legacy membuangnya, lihat
 * `PlaybackMetadata`). Ia tetap divalidasi demi paritas, dan [toString] tidak memuatnya.
 */
data class PlaybackDataDto(
    val title: String,
    val artist: String,
    val album: String,
    /** Teks "m:ss" apa adanya. */
    val duration: String,
    val year: Int?,
    val cover: String,
    val spotifyUrl: String,
    val mp3Url: String,
) {
    override fun toString(): String = "PlaybackDataDto(title=$title, artist=$artist, album=$album, year=$year)"
}

/** Respons `/api/spotifyplay` yang valid (`status` true dan `mp3_url` http(s)). */
data class PlaybackResponseDto(
    val author: String?,
    val data: PlaybackDataDto,
)

/**
 * Kode galat stabil untuk [MvError.BadResponse.detail] (M3: bukan pesan server). Nilai bersama dengan
 * [SpotifyPlaylistParseError] disamakan; [INVALID_AUDIO_URL] khusus endpoint ini.
 */
object PlaybackParseError {
    const val NOT_OBJECT = "not_object"
    const val MISSING_STATUS = "missing_status"
    const val STATUS_FALSE = "status_false"
    const val DATA_INCOMPLETE = "data_incomplete"
    const val INVALID_AUDIO_URL = "invalid_audio_url"
    const val NOT_JSON = "not_json"
}

/** `typeof x === 'number' && Number.isFinite(x)` lalu dipotong ke Int; di luar jangkauan Int -> null (D13). */
private fun JsonElement?.yearOrNull(): Int? {
    val d = numberOrNull() ?: return null
    if (d.isNaN() || d.isInfinite() || abs(d) > Int.MAX_VALUE) return null
    return d.toInt()
}

/**
 * Padanan `parsePlaybackResponse` (`services/spotifyApi.ts`). Urutan pemeriksaan sama dengan legacy:
 *
 * 1. bukan objek -> `not_object`; `status` bukan boolean sungguhan -> `missing_status`;
 * 2. `status:false` -> `status_false` (pesan server dibuang, M3);
 * 3. `data` bukan objek -> `data_incomplete`;
 * 4. `mp3_url` kosong setelah `trimJs` (atau bukan string) -> [MvError.Playback] `NoAudio` (legacy: `no_audio`);
 * 5. `mp3_url` bukan http(s) -> `invalid_audio_url`.
 *
 * Field lain bertipe salah menjadi "" (judul dkk tidak dipangkas, seperti legacy); `year` hanya angka hingga.
 */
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

/** Versi teks: JSON tidak valid -> `not_json`. */
fun parsePlaybackResponse(body: String): Outcome<PlaybackResponseDto, MvError> {
    val element =
        when (val parsed = parseJsonText(body, PlaybackParseError.NOT_JSON)) {
            is Outcome.Err -> return parsed
            is Outcome.Ok -> parsed.value
        }
    return parsePlaybackResponse(element)
}
