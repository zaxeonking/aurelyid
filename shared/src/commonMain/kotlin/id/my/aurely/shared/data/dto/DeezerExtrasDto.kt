package id.my.aurely.shared.data.dto

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

data class DeezerTrackRefDto(
    val track: DeezerTrackDto,
    val trackId: String?,
    val artistId: String?,
    val albumId: String?,
)

data class DeezerPlaylistDto(
    val id: String?,
    val title: String?,
    val description: String?,
    val trackCount: Double?,
    val pictureBig: String?,
    val pictureXl: String?,
    val pictureMedium: String?,
    val userName: String?,
    val creatorName: String?,
)

data class DeezerPlaylistDetailDto(
    val playlist: DeezerPlaylistDto,
    val tracks: List<DeezerTrackDto>,
)

data class DeezerReleaseDto(
    val id: String?,
    val title: String?,
    val artistName: String?,
    val coverBig: String?,
    val coverMedium: String?,
)

data class DeezerTrackDetailDto(
    val bpm: Double?,
    val isrc: String?,
)

fun parseDeezerTrackRefs(rows: List<JsonElement>): List<DeezerTrackRefDto> =
    rows.mapNotNull { raw ->
        val obj = raw.asObjectOrNull() ?: return@mapNotNull null
        val track = parseDeezerTracks(listOf(raw)).firstOrNull() ?: return@mapNotNull null
        DeezerTrackRefDto(
            track = track,
            trackId = obj["id"].truthyIdOrNull(),
            artistId = obj["artist"].asObjectOrNull()?.get("id").truthyIdOrNull(),
            albumId = obj["album"].asObjectOrNull()?.get("id").truthyIdOrNull(),
        )
    }

fun parseDeezerPlaylist(raw: JsonElement?): DeezerPlaylistDto? {
    val obj = raw.asObjectOrNull() ?: return null
    return DeezerPlaylistDto(
        id = obj["id"].truthyIdOrNull(),
        title = obj["title"].stringOrNull(),
        description = obj["description"].stringOrNull(),
        trackCount = obj["nb_tracks"].numberOrNull(),
        pictureBig = obj["picture_big"].stringOrNull(),
        pictureXl = obj["picture_xl"].stringOrNull(),
        pictureMedium = obj["picture_medium"].stringOrNull(),
        userName = obj["user"].asObjectOrNull()?.get("name").stringOrNull(),
        creatorName = obj["creator"].asObjectOrNull()?.get("name").stringOrNull(),
    )
}

fun parseDeezerPlaylists(rows: List<JsonElement>): List<DeezerPlaylistDto> = rows.mapNotNull { parseDeezerPlaylist(it) }

fun parseDeezerPlaylistDetail(body: JsonObject): DeezerPlaylistDetailDto? {
    val playlist = parseDeezerPlaylist(body) ?: return null
    val data = body["tracks"].asObjectOrNull()?.get("data") as? JsonArray
    return DeezerPlaylistDetailDto(playlist, parseDeezerTracks(data?.take(PLAYLIST_DETAIL_MAX_TRACKS).orEmpty()))
}

private const val PLAYLIST_DETAIL_MAX_TRACKS = 100

fun parseDeezerReleases(rows: List<JsonElement>): List<DeezerReleaseDto> =
    rows.mapNotNull { raw ->
        val obj = raw.asObjectOrNull() ?: return@mapNotNull null
        DeezerReleaseDto(
            id = obj["id"].truthyIdOrNull(),
            title = obj["title"].stringOrNull(),
            artistName = obj["artist"].asObjectOrNull()?.get("name").stringOrNull(),
            coverBig = obj["cover_big"].stringOrNull(),
            coverMedium = obj["cover_medium"].stringOrNull(),
        )
    }

fun parseAlbumGenreIds(body: JsonObject): List<Long> {
    val data = body["genres"].asObjectOrNull()?.get("data") as? JsonArray ?: return emptyList()
    return data.mapNotNull { element ->
        val id = element.asObjectOrNull()?.get("id").numberOrNull() ?: return@mapNotNull null
        if (id > 0.0 && !id.isInfinite()) id.toLong() else null
    }
}

fun parseTrackDetail(body: JsonObject): DeezerTrackDetailDto =
    DeezerTrackDetailDto(bpm = body["bpm"].numberOrNull(), isrc = body["isrc"].stringOrNull())
