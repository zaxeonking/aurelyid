package id.my.aurely.shared.data.mapper

import id.my.aurely.shared.data.dto.PlaybackResponseDto
import id.my.aurely.shared.data.dto.SpotifyTrackInfoDto
import id.my.aurely.shared.data.dto.SpotifyTrackMetaDto
import id.my.aurely.shared.domain.audio.PlaybackMetadata
import id.my.aurely.shared.domain.track.parseDurationSeconds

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
