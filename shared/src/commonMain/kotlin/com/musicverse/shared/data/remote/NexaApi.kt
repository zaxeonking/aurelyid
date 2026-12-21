package com.musicverse.shared.data.remote

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.result.flatMap
import com.musicverse.shared.core.result.map
import com.musicverse.shared.core.text.encodeUriComponent
import com.musicverse.shared.core.text.trimJs
import com.musicverse.shared.data.dto.parsePlaybackResponse
import com.musicverse.shared.data.dto.parseSpotifyPlaylistResponse
import com.musicverse.shared.data.dto.parseSpotifyTrackResponse
import com.musicverse.shared.data.mapper.toPlaybackMetadata
import com.musicverse.shared.data.mapper.toRemotePlaylist
import com.musicverse.shared.domain.audio.PlaybackMetadata
import com.musicverse.shared.domain.playlist.RemotePlaylist
import com.musicverse.shared.domain.track.PlaylistUrlValidation

private const val PLAYLIST_PATH = "/api/spotifypl"
private const val PLAYBACK_PATH = "/api/spotifyplay"
private const val TRACK_PATH = "/api/spotify"

/** Legacy `DEFAULT_TIMEOUT_MS` (playlist) dan `PLAYBACK_TIMEOUT_MS` (cari judul). */
internal const val NEXA_PLAYLIST_TIMEOUT_MS = 15_000L
internal const val NEXA_PLAYBACK_TIMEOUT_MS = 30_000L

private val JSON_HEADERS = mapOf("Accept" to "application/json")

/**
 * Klien backend CADANGAN `api.nexadev.my.id` (kelas C di `09-networking.md` §2). Padanan `fetchPlaylist` jalur
 * cadangan dan `requestPlayback` di `services/spotifyApi.ts`. Tanpa coba-ulang, sama dengan legacy (hanya impor
 * langsung Spotify yang diulang). Pemanggil menentukan KAPAN cadangan dipakai (legacy: hanya bila impor langsung
 * gagal); kelas ini tidak membuat keputusan itu.
 *
 * Metode ini mengembalikan [MvError.Unsupported] bila [ApiEndpoints.nexaBase] kosong.
 */
class NexaApi(
    private val http: ApiHttp,
    private val endpoints: ApiEndpoints,
) {
    /**
     * `GET {base}/api/spotifypl?url={tautan ternormalisasi}`. Menerima hasil validasi yang SUDAH valid, jadi galat
     * `invalid_url` legacy tidak mungkin terjadi di sini (dicegah tipe).
     */
    suspend fun fetchPlaylist(playlist: PlaylistUrlValidation.Valid): AppResult<RemotePlaylist> {
        val base = endpoints.nexaBase() ?: return Outcome.Err(MvError.Unsupported)
        val url = "$base$PLAYLIST_PATH?url=${encodeUriComponent(playlist.normalizedUrl)}"
        return http
            .getText(url, NEXA_PLAYLIST_TIMEOUT_MS, JSON_HEADERS)
            .flatMap { body -> parseSpotifyPlaylistResponse(body) }
            .map { dto -> dto.toRemotePlaylist(playlist.playlistId, playlist.normalizedUrl) }
    }

    /**
     * `GET {base}/api/spotifyplay?q={judul}`. Hanya info lagu; `mp3_url` dibuang (`PlaybackMetadata`). Judul kosong
     * setelah `trim` JS = `BadResponse("invalid_query")` (keputusan N2: kontrak `05` §5 belum punya galat masukan;
     * legacy: kode `invalid_query`).
     */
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

    /**
     * `GET {base}/api/spotify?url={tautan lagu}` (legacy `requestTrack`): info lagu dari tautan Spotify, batas 30 dtk
     * (`PLAYBACK_TIMEOUT_MS`). [trackLink] sudah dinormalkan pemanggil (`extractSpotifyTrackLink`). Hanya info lagu;
     * audio dari respons dibuang. Tanpa coba-ulang.
     */
    suspend fun trackInfo(trackLink: String): AppResult<PlaybackMetadata> {
        val base = endpoints.nexaBase() ?: return Outcome.Err(MvError.Unsupported)
        val url = "$base$TRACK_PATH?url=${encodeUriComponent(trackLink)}"
        return http
            .getText(url, NEXA_PLAYBACK_TIMEOUT_MS, JSON_HEADERS)
            .flatMap { body -> parseSpotifyTrackResponse(body) }
            .map { dto -> dto.toPlaybackMetadata(trackLink) }
    }
}
