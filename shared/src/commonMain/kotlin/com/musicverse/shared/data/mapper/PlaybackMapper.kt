package com.musicverse.shared.data.mapper

import com.musicverse.shared.data.dto.PlaybackResponseDto
import com.musicverse.shared.data.dto.SpotifyTrackInfoDto
import com.musicverse.shared.data.dto.SpotifyTrackMetaDto
import com.musicverse.shared.domain.audio.PlaybackMetadata
import com.musicverse.shared.domain.track.parseDurationSeconds

/**
 * Padanan `requestPlayback` legacy: hanya info lagunya. `mp3Url` SENGAJA dibuang (legacy mengisi `audioUrl` dengan
 * teks kosong karena itu cuplikan pihak ketiga); audio lagu hanya dari resolver plugin.
 */
fun PlaybackResponseDto.toPlaybackMetadata(): PlaybackMetadata =
    PlaybackMetadata(
        title = data.title,
        artistText = data.artist,
        album = data.album,
        durationSeconds = parseDurationSeconds(data.duration),
        year = data.year,
        coverUrl = data.cover.ifBlank { null },
        spotifyUrl = data.spotifyUrl.ifBlank { null },
    )

/** Padanan `toPlaybackInfo(meta)` legacy (Spotify langsung): info lagu tanpa audio. */
fun SpotifyTrackMetaDto.toPlaybackMetadata(): PlaybackMetadata =
    PlaybackMetadata(
        title = title,
        artistText = artist,
        album = album,
        durationSeconds = parseDurationSeconds(duration),
        year = year,
        coverUrl = cover.ifBlank { null },
        spotifyUrl = spotifyUrl.ifBlank { null },
    )

/**
 * Padanan `parseTrackResponse` legacy: album kosong, tanpa tahun, `spotifyUrl` = tautan yang diminta ([trackLink]),
 * sampul = `thumbnail`.
 */
fun SpotifyTrackInfoDto.toPlaybackMetadata(trackLink: String): PlaybackMetadata =
    PlaybackMetadata(
        title = title,
        artistText = artist,
        album = "",
        durationSeconds = parseDurationSeconds(duration),
        year = null,
        coverUrl = thumbnail.ifBlank { null },
        spotifyUrl = trackLink,
    )
