package com.musicverse.shared.data.mapper

import com.musicverse.shared.core.text.trimJs
import com.musicverse.shared.data.dto.DeezerPlaylistDetailDto
import com.musicverse.shared.data.dto.DeezerPlaylistDto
import com.musicverse.shared.data.dto.DeezerReleaseDto
import com.musicverse.shared.data.dto.DeezerTrackDetailDto
import com.musicverse.shared.data.dto.DeezerTrackRefDto
import com.musicverse.shared.domain.catalog.NewAlbumHit
import com.musicverse.shared.domain.catalog.PlaylistHit
import com.musicverse.shared.domain.catalog.PlaylistHitWithTracks
import com.musicverse.shared.domain.catalog.RadioCandidate
import com.musicverse.shared.domain.catalog.TrackLookupRow

/** Irisan 9.3b: pemetaan DTO Deezer tambahan ke domain (padanan `mapPlaylistRow` dst. di `artistApi.ts`). */

/** String pertama yang TIDAK kosong (padanan rantai `a || b || c` JS untuk string), atau null. */
private fun firstNonEmpty(vararg values: String?): String? = values.firstOrNull { !it.isNullOrEmpty() }

/**
 * Padanan `mapPlaylistRow`: baris tanpa ID "truthy" atau judul dibuang. Sampul kartu = `picture_big` lalu `medium`
 * lalu `xl`; sampul banner = `xl` lalu `big` lalu `medium`; jumlah lagu bawaan 0; pembuat = `user.name` lalu
 * `creator.name`; deskripsi dipangkas (JS `trim`), kosong = null.
 */
fun mapPlaylistHit(dto: DeezerPlaylistDto): PlaylistHit? {
    val id = dto.id ?: return null
    val title = dto.title?.ifEmpty { null } ?: return null
    return PlaylistHit(
        id = id,
        title = title,
        coverUrl = firstNonEmpty(dto.pictureBig, dto.pictureMedium, dto.pictureXl),
        coverXlUrl = firstNonEmpty(dto.pictureXl, dto.pictureBig, dto.pictureMedium),
        trackCount = dto.trackCount?.toInt() ?: 0,
        createdBy = firstNonEmpty(dto.userName, dto.creatorName),
        description = dto.description.orEmpty().trimJs().ifEmpty { null },
    )
}

fun mapPlaylistHits(rows: List<DeezerPlaylistDto>): List<PlaylistHit> = rows.mapNotNull(::mapPlaylistHit)

/** Padanan `fetchPlaylistDetail` setelah respons: null bila badan bukan playlist yang valid (tanpa ID/judul). */
fun mapPlaylistDetail(dto: DeezerPlaylistDetailDto?): PlaylistHitWithTracks? {
    val detail = dto ?: return null
    val playlist = mapPlaylistHit(detail.playlist) ?: return null
    return PlaylistHitWithTracks(playlist, mapDeezerTracks(detail.tracks))
}

/** Padanan `fetchNewReleases`: baris tanpa ID/judul dibuang; sampul `cover_big` lalu `cover_medium`; artis "". */
fun mapNewReleases(rows: List<DeezerReleaseDto>): List<NewAlbumHit> =
    rows.mapNotNull { row ->
        val id = row.id ?: return@mapNotNull null
        val title = row.title?.ifEmpty { null } ?: return@mapNotNull null
        NewAlbumHit(id, title, row.artistName.orEmpty(), firstNonEmpty(row.coverBig, row.coverMedium))
    }

/**
 * Padanan `fetchArtistRadioCandidates`: tiap baris dipetakan SENDIRIAN lewat [mapDeezerTracks] (seperti
 * `mapDeezerRows([row])` legacy), jadi lagu tanpa `id` selalu mendapat ID `dz-0` (nomor urut di dalam daftar satu
 * baris). Itu perilaku legacy yang dipertahankan; ID Deezer asli ada di [RadioCandidate.deezerTrackId].
 */
fun mapRadioCandidates(rows: List<DeezerTrackRefDto>): List<RadioCandidate> =
    rows.mapNotNull { row ->
        val track = mapDeezerTracks(listOf(row.track)).firstOrNull() ?: return@mapNotNull null
        RadioCandidate(track, row.trackId, row.albumId)
    }

/** Baris pencarian lagu mentah untuk pencocokan (Fase 18); tidak ada penyaringan. */
fun mapTrackLookupRows(rows: List<DeezerTrackRefDto>): List<TrackLookupRow> =
    rows.map { row ->
        TrackLookupRow(
            deezerTrackId = row.trackId,
            title = row.track.title,
            artistName = row.track.artistName,
            artistId = row.artistId,
            albumId = row.albumId,
            durationSeconds = row.track.duration,
        )
    }

/** Padanan `fetchTrackTempo`: angka hingga > 0 = BPM; selain itu null (legacy: 0 = tidak diketahui). */
fun mapTrackTempo(dto: DeezerTrackDetailDto): Double? = dto.bpm?.takeIf { !it.isNaN() && !it.isInfinite() && it > 0.0 }

/** Padanan `fetchTrackIsrc`: string dipangkas (JS `trim`), tak kosong, huruf besar; selain itu null. */
fun mapTrackIsrc(dto: DeezerTrackDetailDto): String? = dto.isrc?.trimJs()?.ifEmpty { null }?.uppercase()
