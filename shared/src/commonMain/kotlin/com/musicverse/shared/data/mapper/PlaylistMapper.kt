package com.musicverse.shared.data.mapper

import com.musicverse.shared.data.dto.SpotifyPlaylistDto
import com.musicverse.shared.data.dto.SpotifyTrackDto
import com.musicverse.shared.domain.playlist.PlaylistKind
import com.musicverse.shared.domain.playlist.RemotePlaylist
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import com.musicverse.shared.domain.track.extractSpotifyTrackId
import com.musicverse.shared.domain.track.parseDurationSeconds

/**
 * ID lagu playlist legacy: `${index}-${spotifyTrackId|'track'}` (keputusan O1). Unik di dalam satu playlist,
 * bukan ID global. [index] = posisi pada daftar yang SUDAH disaring lagu tidak valid (sama dengan legacy).
 */
fun playlistTrackId(
    index: Int,
    url: String,
): TrackId = TrackId("$index-${extractSpotifyTrackId(url) ?: "track"}")

private fun String.blankToNull(): String? = ifBlank { null }

fun SpotifyTrackDto.toTrack(id: TrackId): Track =
    Track(
        id = id,
        title = title,
        artistText = artists,
        album = album,
        durationSeconds = parseDurationSeconds(duration),
        coverUrl = cover.blankToNull(),
        externalUrl = url,
        isrc = null,
    )

/**
 * Padanan akhir `fetchPlaylist`. [playlistId] dan [normalizedUrl] berasal dari `validateSpotifyPlaylistUrl`
 * (pemanggil), bukan dari respons.
 */
fun SpotifyPlaylistDto.toRemotePlaylist(
    playlistId: String,
    normalizedUrl: String,
): RemotePlaylist =
    RemotePlaylist(
        id = playlistId,
        url = normalizedUrl,
        title = title,
        coverUrl = cover.blankToNull(),
        author = author,
        tracks = tracks.mapIndexed { index, dto -> dto.toTrack(playlistTrackId(index, dto.url)) },
        kind = PlaylistKind.Remote,
        related = emptyList(),
    )
