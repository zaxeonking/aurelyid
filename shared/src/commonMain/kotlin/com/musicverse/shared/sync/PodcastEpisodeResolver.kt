package com.musicverse.shared.sync

import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.search.PODCAST_TRACK_PREFIX
import com.musicverse.shared.search.PodcastSearchSource
import com.musicverse.shared.search.sameEpisode
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs

/** Awalan id episode hasil impor Spotify (`spotify-ep-<id>`): hanya metadata, belum punya audio/video yang bisa diputar. */
const val SPOTIFY_EPISODE_ID_PREFIX = "spotify-ep-"

private const val RESOLVE_PARALLEL = 4
private const val RESOLVE_TIMEOUT_MS = 8_000L

/** Selisih durasi (detik) terbesar agar hasil dianggap episode yang sama; judul yang sama dengan durasi jauh = episode lain. */
private const val RESOLVE_MAX_GAP_S = 120

/**
 * Mengubah episode podcast hasil impor Spotify menjadi episode yang BISA diputar, lewat katalog yang sama dengan
 * pencarian Podcast: YouTube Music (audio + mode Video) dan Apple Podcasts (cadangan audio). Hasilnya episode berid
 * `ytpod:<videoId>` (atau `ytpod:apple.<id>`), persis seperti episode yang dicari dan diputar dari tab Cari.
 *
 * Spotify tidak memberi audio/video, jadi episode `spotify-ep-...` yang disimpan apa adanya tidak punya sumber putar
 * dan tidak dikenali mode Video. Episode yang tidak ketemu padanannya dikembalikan apa adanya (tidak ada yang hilang).
 */
class PodcastEpisodeResolver(
    private val catalog: PodcastSearchSource,
) {
    /**
     * Padanan [track] di katalog; null bila bukan episode Spotify atau tidak ketemu. [claimed] = id hasil yang sudah
     * dipakai episode lain dalam satu impor: satu video TIDAK boleh menjadi padanan dua episode berbeda (id/tautan sama =
     * dibuang sebagai kembar saat masuk playlist, jadi episode "hilang" dan tampil sebagai "dilewati").
     */
    suspend fun resolve(
        track: Track,
        claimed: MutableSet<String> = HashSet(),
        claimLock: Mutex = Mutex(),
    ): Track? {
        if (!track.id.value.startsWith(SPOTIFY_EPISODE_ID_PREFIX)) return null
        val show = track.artistText.trim()
        val queries = listOf("$show ${track.title}".trim().take(120), track.title.trim().take(120)).distinct().filter { it.isNotEmpty() }
        for (q in queries) {
            val hits =
                withTimeoutOrNull(RESOLVE_TIMEOUT_MS) { catalog.searchEpisodes(q) }
                    ?.let { (it as? Outcome.Ok)?.value }
                    .orEmpty()
            val hit =
                claimLock.withLock {
                    hits
                        .firstOrNull { h ->
                            h.id.value.startsWith(PODCAST_TRACK_PREFIX) && h.id.value !in claimed &&
                                sameEpisode(track, h) && durationsClose(track, h)
                        }?.also { claimed += it.id.value }
                } ?: continue
            return hit.copy(
                coverUrl = hit.coverUrl ?: track.coverUrl,
                durationSeconds = hit.durationSeconds ?: track.durationSeconds,
            )
        }
        return null
    }

    /** [tracks] dengan setiap episode Spotify diganti padanannya (urutan sama); yang tidak ketemu tetap. */
    suspend fun resolveAll(tracks: List<Track>): List<Track> {
        if (tracks.none { it.id.value.startsWith(SPOTIFY_EPISODE_ID_PREFIX) }) return tracks
        val gate = Semaphore(RESOLVE_PARALLEL)
        return coroutineScope {
            val claimed = HashSet<String>()
            val claimLock = Mutex()
            tracks.map { t -> async { gate.withPermit { resolve(t, claimed, claimLock) } ?: t } }.map { it.await() }
        }
    }
}

private fun durationsClose(
    a: Track,
    b: Track,
): Boolean {
    val da = a.durationSeconds
    val db = b.durationSeconds
    return da == null || db == null || abs(da - db) <= RESOLVE_MAX_GAP_S
}
