package com.musicverse.shared.data.dto

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * DTO Deezer tambahan untuk irisan 9.3b (`artistApi.ts`: playlist kurasi, rilis baru, id radio, genre album, BPM/ISRC).
 * Gaya sama dengan [DeezerTrackDto]: semua field opsional, tipe salah menjadi null (M1), elemen daftar yang bukan
 * objek dilewati.
 */

/**
 * Satu baris lagu beserta id-nya. [trackId], [artistId], dan [albumId] mengikuti `if (row.id)` legacy: angka 0 dan
 * string kosong = null (beda dengan [DeezerTrackDto.id] yang mempertahankan 0 karena legacy memakai `??` di sana).
 */
data class DeezerTrackRefDto(
    val track: DeezerTrackDto,
    val trackId: String?,
    val artistId: String?,
    val albumId: String?,
)

data class DeezerPlaylistDto(
    /** ID "truthy" (angka != 0 atau string tak kosong); null = baris tak bisa dipakai. */
    val id: String?,
    val title: String?,
    val description: String?,
    /** `nb_tracks` apa adanya (angka JSON); null bila bukan angka. */
    val trackCount: Double?,
    val pictureBig: String?,
    val pictureXl: String?,
    val pictureMedium: String?,
    val userName: String?,
    val creatorName: String?,
)

/** Hasil `/playlist/{id}`: playlist + paling banyak 100 baris lagu pertama (sebelum baris tanpa judul disaring). */
data class DeezerPlaylistDetailDto(
    val playlist: DeezerPlaylistDto,
    val tracks: List<DeezerTrackDto>,
)

/** Baris `/editorial/0/releases`. */
data class DeezerReleaseDto(
    val id: String?,
    val title: String?,
    val artistName: String?,
    val coverBig: String?,
    val coverMedium: String?,
)

/** Bagian `/track/{id}` yang dipakai: tempo dan ISRC, nilai mentah (pembersihan ada di mapper). */
data class DeezerTrackDetailDto(
    val bpm: Double?,
    val isrc: String?,
)

/**
 * Baris lagu + id (padanan `fetchArtistRadioCandidates` dan `findDeezerSeed`). Barisnya sama dengan
 * [parseDeezerTracks]: bukan objek atau tanpa pembentuk [DeezerTrackDto] dibuang; urutan dipertahankan.
 */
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

/** Satu baris playlist; bukan objek = null. Dipakai daftar playlist dan badan `/playlist/{id}` (objek yang sama). */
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

/**
 * Lagu `tracks.data` dipotong 100 DULU (seperti `.slice(0, 100)` legacy), baru dibaca. `tracks.data` bukan array =
 * kosong. Bukan playlist valid pun tetap dikembalikan di sini; penyaringan ID/judul ada di mapper.
 */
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

/**
 * Id genre dari `/album/{id}` (`genres.data[].id`): hanya ANGKA JSON > 0 (string "5" dan 0 dibuang, legacy
 * `typeof id === 'number' && id > 0`); bagian pecahan dibuang. Urutan dan duplikat dipertahankan.
 */
fun parseAlbumGenreIds(body: JsonObject): List<Long> {
    val data = body["genres"].asObjectOrNull()?.get("data") as? JsonArray ?: return emptyList()
    return data.mapNotNull { element ->
        val id = element.asObjectOrNull()?.get("id").numberOrNull() ?: return@mapNotNull null
        if (id > 0.0 && !id.isInfinite()) id.toLong() else null
    }
}

fun parseTrackDetail(body: JsonObject): DeezerTrackDetailDto =
    DeezerTrackDetailDto(bpm = body["bpm"].numberOrNull(), isrc = body["isrc"].stringOrNull())
