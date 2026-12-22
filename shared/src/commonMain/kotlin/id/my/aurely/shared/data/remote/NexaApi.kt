package id.my.aurely.shared.data.remote

import id.my.aurely.shared.core.error.MvError
import id.my.aurely.shared.core.result.AppResult
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.core.result.flatMap
import id.my.aurely.shared.core.result.map
import id.my.aurely.shared.core.text.encodeUriComponent
import id.my.aurely.shared.core.text.trimJs
import id.my.aurely.shared.data.dto.parsePlaybackResponse
import id.my.aurely.shared.data.dto.parseSpotifyPlaylistResponse
import id.my.aurely.shared.data.dto.parseSpotifyTrackResponse
import id.my.aurely.shared.data.mapper.toPlaybackMetadata
import id.my.aurely.shared.data.mapper.toRemotePlaylist
import id.my.aurely.shared.domain.audio.PlaybackMetadata
import id.my.aurely.shared.domain.playlist.RemotePlaylist
import id.my.aurely.shared.domain.track.PlaylistUrlValidation

private const val PLAYLIST_PATH = "/api/spotifypl"
private const val PLAYBACK_PATH = "/api/spotifyplay"
private const val TRACK_PATH = "/api/spotify"

internal const val NEXA_PLAYLIST_TIMEOUT_MS = 15_000L
internal const val NEXA_PLAYBACK_TIMEOUT_MS = 30_000L

private val JSON_HEADERS = mapOf("Accept" to "application/json")

class NexaApi(
    private val http: ApiHttp,
    private val endpoints: ApiEndpoints,
) {
    suspend fun fetchPlaylist(playlist: PlaylistUrlValidation.Valid): AppResult<RemotePlaylist> {
        val base = endpoints.nexaBase() ?: return Outcome.Err(MvError.Unsupported)
        val url = "$base$PLAYLIST_PATH?url=${encodeUriComponent(playlist.normalizedUrl)}"
        return http
            .getText(url, NEXA_PLAYLIST_TIMEOUT_MS, JSON_HEADERS)
            .flatMap { body -> parseSpotifyPlaylistResponse(body) }
            .map { dto -> dto.toRemotePlaylist(playlist.playlistId, playlist.normalizedUrl) }
    }

    suspend fun searchPlayback(title: String): AppResult<PlaybackMetadata> {
        val query = title.trimJs()
        if (query.isEmpty()) return Outcome.Err(MvError.BadResponse("invalid_query"))
        val base = endpoints.nexaBase() ?: return Outcome.Err(MvError.Unsupported)
        val url = "$base$PLAYBACK_PATH?q=${encodeUriComponent(query)}"
        return http
            .getText(url, NEXA_PLAYBACK_TIMEOUT_MS, JSON_HEADERS)
            .flatMap { body -> parsePlaybackResponse(body) }
            .map { dto -> dto.toPlaybackMetadata() }
    }

    suspend fun trackInfo(trackLink: String): AppResult<PlaybackMetadata> {
        val base = endpoints.nexaBase() ?: return Outcome.Err(MvError.Unsupported)
        val url = "$base$TRACK_PATH?url=${encodeUriComponent(trackLink)}"
        return http
            .getText(url, NEXA_PLAYBACK_TIMEOUT_MS, JSON_HEADERS)
            .flatMap { body -> parseSpotifyTrackResponse(body) }
            .map { dto -> dto.toPlaybackMetadata(trackLink) }
    }
}
