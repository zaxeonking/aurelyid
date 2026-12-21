package com.musicverse.shared.data.remote

import com.musicverse.shared.core.coroutines.guarded
import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.policy.RetryPolicy
import com.musicverse.shared.core.policy.execute
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.result.map
import com.musicverse.shared.core.text.trimJs
import com.musicverse.shared.data.mapper.toPlaybackMetadata
import com.musicverse.shared.data.mapper.toRemotePlaylist
import com.musicverse.shared.domain.audio.PlaybackMetadata
import com.musicverse.shared.domain.playlist.RemotePlaylist
import com.musicverse.shared.domain.track.PlaylistUrlValidation
import com.musicverse.shared.domain.track.extractSpotifyTrackId
import com.musicverse.shared.domain.track.extractSpotifyTrackLink
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * Legacy `IMPORTER_MAX_RETRIES = 5` (6 percobaan), jeda `min(5000, 800 * 2^percobaan)` (`services/spotifyApi.ts`).
 * Jeda GANDA, bukan linear: karena itu `RetryPolicy.exponential` ditambahkan di 9.5.
 */
val SPOTIFY_IMPORTER_RETRY =
    RetryPolicy(maxRetries = 5, baseDelayMs = 800L, maxDelayMs = 5_000L, exponential = true)

/** Kode galat tautan lagu tidak valid (legacy: `invalid_url`). */
const val SPOTIFY_INVALID_LINK = "invalid_url"

/** Kode galat kata kunci kosong (legacy: `invalid_query`, sama dengan `NexaApi.searchPlayback`). */
const val SPOTIFY_INVALID_QUERY = "invalid_query"

/**
 * Orkestrasi sumber Spotify di `services/spotifyApi.ts`: Spotify LANGSUNG (diulang, [SPOTIFY_IMPORTER_RETRY]) dengan
 * nexadev sebagai cadangan. Hanya info lagu/playlist; audio bukan urusan kelas ini (Fase 18).
 *
 * - [fetchPlaylist] dan [trackByLink]: langsung dahulu; hanya bila semua percobaan gagal (atau tak layak diulang)
 *   memakai nexadev. Galat nexadev menjadi galat akhir.
 * - [searchTrackByTitle]: HYBRID, langsung (dengan coba-ulang) dan nexadev BERSAMAAN; yang pertama sukses menang,
 *   yang lain dibatalkan. Galat hanya bila keduanya gagal.
 * - [searchRelatedTracks]: hanya langsung; gagal = daftar kosong.
 *
 * Beda sadar dari legacy: bila nexadev `Unsupported` (`NEXA_BASE_URL` kosong; legacy punya host bawaan), galat
 * akhir adalah galat jalur langsung, bukan `Unsupported`.
 */
class SpotifySourceApi(
    private val direct: SpotifyDirectApi,
    private val nexa: NexaApi,
    private val retry: RetryPolicy = SPOTIFY_IMPORTER_RETRY,
) {
    private suspend fun <T> withRetry(block: suspend () -> AppResult<T>): AppResult<T> =
        retry.execute(isRetryable = ::isSpotifyRetryable) { block() }

    private fun <T> fallbackError(
        directError: MvError,
        fallback: AppResult<T>,
    ): AppResult<T> =
        if (fallback is Outcome.Err && fallback.error == MvError.Unsupported) Outcome.Err(directError) else fallback

    suspend fun fetchPlaylist(playlist: PlaylistUrlValidation.Valid): AppResult<RemotePlaylist> {
        val viaDirect = withRetry { direct.importPlaylist(playlist.playlistId) }
        if (viaDirect is Outcome.Ok) {
            return Outcome.Ok(viaDirect.value.toRemotePlaylist(playlist.playlistId, playlist.normalizedUrl))
        }
        val error = (viaDirect as Outcome.Err).error
        if (error == MvError.Cancelled) return Outcome.Err(error)
        return fallbackError(error, nexa.fetchPlaylist(playlist))
    }

    /**
     * Sampul saja dari nexadev (BARU, beda dari legacy): dipakai bila impor langsung berhasil tetapi sebagian lagu
     * tidak membawa sampul (halaman embed / token anonim). Kunci = ID lagu Spotify, jadi pencocokannya pasti.
     * Gagal, `Unsupported` (`NEXA_BASE_URL` kosong), atau dibatalkan = peta kosong; tidak pernah menggagalkan impor.
     */
    suspend fun coversViaNexa(playlist: PlaylistUrlValidation.Valid): Map<String, String> {
        val result = nexa.fetchPlaylist(playlist)
        if (result !is Outcome.Ok) return emptyMap()
        return result.value.tracks
            .mapNotNull { track ->
                val id = track.externalUrl?.let(::extractSpotifyTrackId) ?: return@mapNotNull null
                val cover = track.coverUrl?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                id to cover
            }.toMap()
    }

    suspend fun trackByLink(input: String): AppResult<PlaybackMetadata> {
        val link =
            extractSpotifyTrackLink(input)
                ?: return Outcome.Err(MvError.BadResponse(SPOTIFY_INVALID_LINK))
        val trackId = extractSpotifyTrackId(link)
        if (trackId == null) return nexa.trackInfo(link)
        val viaDirect = withRetry { direct.importTrack(trackId) }
        if (viaDirect is Outcome.Ok) return Outcome.Ok(viaDirect.value.toPlaybackMetadata())
        val error = (viaDirect as Outcome.Err).error
        if (error == MvError.Cancelled) return Outcome.Err(error)
        return fallbackError(error, nexa.trackInfo(link))
    }

    suspend fun searchTrackByTitle(query: String): AppResult<PlaybackMetadata> {
        val text = query.trimJs()
        if (text.isEmpty()) return Outcome.Err(MvError.BadResponse(SPOTIFY_INVALID_QUERY))
        return raceDirectAndBackup(
            direct = { withRetry { direct.searchTrack(text) }.map { it.toPlaybackMetadata() } },
            backup = { nexa.searchPlayback(query) },
        )
    }

    suspend fun searchRelatedTracks(query: String): List<PlaybackMetadata> =
        when (val r = withRetry { direct.searchTracks(query, 10) }) {
            is Outcome.Ok -> r.value.map { it.toPlaybackMetadata() }
            is Outcome.Err -> emptyList()
        }
}

/**
 * Balapan `firstSuccess` legacy: dua pekerjaan jalan bersamaan; `Ok` pertama menang dan yang lain dibatalkan. Bila
 * keduanya `Err`: galat [backup] (legacy menampilkan galat pihak ketiga karena paling informatif), kecuali
 * `Unsupported` atau `Cancelled`, lalu galat [direct].
 */
internal suspend fun <T> raceDirectAndBackup(
    direct: suspend () -> AppResult<T>,
    backup: suspend () -> AppResult<T>,
): AppResult<T> =
    coroutineScope {
        val results = Channel<Pair<Boolean, AppResult<T>>>(2)
        val jobs =
            listOf(
                launch { results.send(true to guarded(direct)) },
                launch { results.send(false to guarded(backup)) },
            )
        var directError: MvError = MvError.Unsupported
        var backupError: MvError = MvError.Unsupported
        for (i in 0 until 2) {
            val (isDirect, result) = results.receive()
            when (result) {
                is Outcome.Ok -> {
                    jobs.forEach { it.cancel() }
                    return@coroutineScope result
                }
                is Outcome.Err -> if (isDirect) directError = result.error else backupError = result.error
            }
        }
        val useDirect = backupError == MvError.Unsupported || backupError == MvError.Cancelled
        Outcome.Err(if (useDirect) directError else backupError)
    }
