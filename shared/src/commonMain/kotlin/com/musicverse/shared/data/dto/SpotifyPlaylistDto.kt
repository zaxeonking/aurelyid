package com.musicverse.shared.data.dto

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.text.trimJs
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive

/** Satu lagu mentah dari `/api/spotifypl` setelah divalidasi (legacy `SpotifyApiTrack`). */
data class SpotifyTrackDto(
    val cover: String,
    val title: String,
    val artists: String,
    val album: String,
    /** Teks "m:ss" apa adanya. */
    val duration: String,
    val url: String,
)

/** Respons `/api/spotifypl` yang valid (`status` true). */
data class SpotifyPlaylistDto(
    val author: String?,
    val title: String,
    val cover: String,
    val tracks: List<SpotifyTrackDto>,
)

/**
 * Kode galat stabil untuk [MvError.BadResponse.detail]. Sengaja bukan pesan server: legacy memotong pesan server
 * sampai 200 karakter dan menampilkannya, tetapi pesan bebas bisa memuat data tak terduga; teks untuk pengguna
 * dibuat di UI dari kode ini (D2).
 */
object SpotifyPlaylistParseError {
    const val NOT_OBJECT = "not_object"
    const val MISSING_STATUS = "missing_status"
    const val STATUS_FALSE = "status_false"
    const val DATA_INCOMPLETE = "data_incomplete"
    const val TRACKS_NOT_ARRAY = "tracks_not_array"
    const val ALL_TRACKS_INVALID = "all_tracks_invalid"
    const val NOT_JSON = "not_json"
}

private fun parseTrack(raw: JsonElement): SpotifyTrackDto? {
    val obj = raw.asObjectOrNull() ?: return null
    val title = obj["title"].stringOrNull()
    if (title == null || title.trimJs().isEmpty()) return null
    val url = obj["url"].stringOrNull()
    if (url == null || url.trimJs().isEmpty()) return null
    return SpotifyTrackDto(
        cover = obj["cover"].text(),
        title = title.trimJs(),
        artists = obj["artists"].text(),
        album = obj["album"].text(),
        duration = obj["duration"].text(),
        url = url.trimJs(),
    )
}

/**
 * Padanan `parsePlaylistResponse` (`services/spotifyApi.ts`). Lagu tidak valid dibuang diam-diam, tetapi bila
 * ada lagu dan SEMUANYA tidak valid -> galat. `isrc` tidak dibaca (legacy juga membuangnya di parseTrack).
 */
fun parseSpotifyPlaylistResponse(body: JsonElement): Outcome<SpotifyPlaylistDto, MvError.BadResponse> {
    fun fail(code: String) = Outcome.Err(MvError.BadResponse(code))

    val obj = body.asObjectOrNull() ?: return fail(SpotifyPlaylistParseError.NOT_OBJECT)
    val status = (obj["status"] as? JsonPrimitive)?.takeIf { !it.isString }?.content
    if (status != "true" && status != "false") return fail(SpotifyPlaylistParseError.MISSING_STATUS)
    if (status == "false") return fail(SpotifyPlaylistParseError.STATUS_FALSE)

    val data = obj["data"].asObjectOrNull()
    val title = data?.get("title").stringOrNull()
    if (data == null || title == null || title.trimJs().isEmpty()) {
        return fail(SpotifyPlaylistParseError.DATA_INCOMPLETE)
    }

    val rawTracks = obj["tracks"] as? JsonArray ?: return fail(SpotifyPlaylistParseError.TRACKS_NOT_ARRAY)
    val parsed = rawTracks.mapNotNull { parseTrack(it) }
    if (rawTracks.isNotEmpty() && parsed.isEmpty()) return fail(SpotifyPlaylistParseError.ALL_TRACKS_INVALID)

    return Outcome.Ok(
        SpotifyPlaylistDto(
            author = obj["author"].stringOrNull(),
            title = title.trimJs(),
            cover = data["cover"].text(),
            tracks = parsed,
        ),
    )
}

/** Versi teks: JSON tidak valid -> `not_json`. (`SerializationException` adalah turunan `IllegalArgumentException`.) */
fun parseSpotifyPlaylistResponse(body: String): Outcome<SpotifyPlaylistDto, MvError.BadResponse> {
    val element =
        when (val parsed = parseJsonText(body, SpotifyPlaylistParseError.NOT_JSON)) {
            is Outcome.Err -> return parsed
            is Outcome.Ok -> parsed.value
        }
    return parseSpotifyPlaylistResponse(element)
}
