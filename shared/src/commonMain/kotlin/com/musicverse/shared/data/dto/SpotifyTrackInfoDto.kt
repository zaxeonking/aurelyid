package com.musicverse.shared.data.dto

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.Outcome
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/**
 * Isi `data` respons `/api/spotify?url=` (legacy `parseTrackResponse`, `services/spotifyApi.ts`). SENGAJA hanya info
 * lagu: `data.url` dan `data.preview` (audio pihak ketiga) tidak dibaca; audio hanya dari resolver plugin.
 * Judul cadangan berformat "Judul - Artis" dan dipakai apa adanya.
 */
data class SpotifyTrackInfoDto(
    val title: String,
    val artist: String,
    /** Teks durasi apa adanya. */
    val duration: String,
    val thumbnail: String,
)

/**
 * Padanan `parseTrackResponse`. Urutan: bukan objek -> `not_object`; `status` bukan boolean sungguhan ->
 * `missing_status`; `status:false` -> `status_false`; `data` bukan objek -> `data_incomplete`. Kode sama dengan
 * [PlaybackParseError]; tidak ada pemeriksaan URL audio (tidak dipakai).
 */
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

/** Versi teks: JSON tidak valid -> `not_json`. */
fun parseSpotifyTrackResponse(body: String): Outcome<SpotifyTrackInfoDto, MvError.BadResponse> {
    val element =
        when (val parsed = parseJsonText(body, PlaybackParseError.NOT_JSON)) {
            is Outcome.Err -> return parsed
            is Outcome.Ok -> parsed.value
        }
    return parseSpotifyTrackResponse(element)
}
