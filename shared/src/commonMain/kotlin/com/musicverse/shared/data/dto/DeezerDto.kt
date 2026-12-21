package com.musicverse.shared.data.dto

import kotlinx.serialization.json.JsonElement

/**
 * DTO Deezer (`artistApi.ts`). Semua field opsional: tipe salah menjadi null/kosong, bukan galat (M1). Elemen daftar
 * yang bukan objek dilewati (legacy: `null` di dalam daftar melempar TypeError, angka/string dilewati; lihat `08` D9).
 */
data class DeezerArtistDto(
    /** ID bila "truthy" (angka != 0 atau string tak kosong); null = tak bisa dipakai. */
    val id: String?,
    val name: String?,
    val pictureMedium: String?,
    val pictureBig: String?,
    val fans: Double?,
)

data class DeezerAlbumDto(
    val id: String?,
    val title: String?,
    val coverMedium: String?,
    val releaseDate: String?,
    val recordType: String?,
)

data class DeezerTrackDto(
    /** Angka (termasuk 0) atau string apa adanya: legacy memakai `??`, bukan `||`. */
    val id: String?,
    val title: String?,
    /** Detik (bisa pecahan). */
    val duration: Double?,
    val link: String?,
    val artistName: String?,
    val albumTitle: String?,
    val albumCoverMedium: String?,
)

data class DeezerGenreDto(
    val id: String?,
    val name: String?,
    val pictureMedium: String?,
)

fun parseDeezerArtist(raw: JsonElement?): DeezerArtistDto? {
    val obj = raw.asObjectOrNull() ?: return null
    return DeezerArtistDto(
        id = obj["id"].truthyIdOrNull(),
        name = obj["name"].stringOrNull(),
        pictureMedium = obj["picture_medium"].stringOrNull(),
        pictureBig = obj["picture_big"].stringOrNull(),
        fans = obj["nb_fan"].numberOrNull(),
    )
}

fun parseDeezerArtists(rows: List<JsonElement>): List<DeezerArtistDto> = rows.mapNotNull { parseDeezerArtist(it) }

fun parseDeezerAlbums(rows: List<JsonElement>): List<DeezerAlbumDto> =
    rows.mapNotNull { raw ->
        val obj = raw.asObjectOrNull() ?: return@mapNotNull null
        DeezerAlbumDto(
            id = obj["id"].truthyIdOrNull(),
            title = obj["title"].stringOrNull(),
            coverMedium = obj["cover_medium"].stringOrNull(),
            releaseDate = obj["release_date"].stringOrNull(),
            recordType = obj["record_type"].stringOrNull(),
        )
    }

fun parseDeezerTracks(rows: List<JsonElement>): List<DeezerTrackDto> =
    rows.mapNotNull { raw ->
        val obj = raw.asObjectOrNull() ?: return@mapNotNull null
        val artist = obj["artist"].asObjectOrNull()
        val album = obj["album"].asObjectOrNull()
        DeezerTrackDto(
            id = obj["id"].idTextOrNull(),
            title = obj["title"].stringOrNull(),
            duration = obj["duration"].numberOrNull(),
            link = obj["link"].stringOrNull(),
            artistName = artist?.get("name").stringOrNull(),
            albumTitle = album?.get("title").stringOrNull(),
            albumCoverMedium = album?.get("cover_medium").stringOrNull(),
        )
    }

fun parseDeezerGenres(rows: List<JsonElement>): List<DeezerGenreDto> =
    rows.mapNotNull { raw ->
        val obj = raw.asObjectOrNull() ?: return@mapNotNull null
        DeezerGenreDto(
            id = obj["id"].truthyIdOrNull(),
            name = obj["name"].stringOrNull(),
            pictureMedium = obj["picture_medium"].stringOrNull(),
        )
    }

/** Padanan `searchTrackArtist`: artis dari baris PERTAMA hasil pencarian lagu (`rows[0]?.artist`). */
fun parseFirstTrackArtist(rows: List<JsonElement>): DeezerArtistDto? {
    val first = rows.firstOrNull().asObjectOrNull() ?: return null
    return parseDeezerArtist(first["artist"])
}
