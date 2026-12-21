package com.musicverse.shared.data.remote

import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.result.getOrNull
import com.musicverse.shared.data.mapper.mergeArtistTracks
import com.musicverse.shared.domain.catalog.Artist
import com.musicverse.shared.domain.track.Track
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/**
 * Padanan `fetchArtistSongs` (`artistApi.ts`): semua lagu artis = 100 terpopuler Deezer + lagu profil iTunes yang
 * lolos (`mergeArtistTracks`). Urutan dan aturan galat meniru `Promise.allSettled` legacy:
 * 1. Deezer-top dan pencarian profil iTunes berjalan PARALEL; lagu tiap profil juga paralel.
 * 2. Gagal total hanya bila KEDUANYA gagal (galat yang dikembalikan = galat Deezer).
 * 3. Bila Deezer gagal, tidak ada lagu iTunes yang berhasil dimuat, dan Deezer kosong: galat Deezer.
 * 4. Selain itu, sumber yang gagal dianggap kosong dan hasil sumber lain tetap dikembalikan.
 * Pembatalan korutin membatalkan semua permintaan yang sedang jalan (legacy: `AbortSignal`).
 */
class ArtistSongsApi(
    private val deezer: DeezerApi,
    private val itunes: ItunesApi,
) {
    suspend fun artistSongs(artist: Artist): AppResult<List<Track>> =
        coroutineScope {
            val deezerRequest = async { deezer.artistTopTracks(artist.id) }
            val profilesRequest = async { itunes.artistProfileIds(artist.name) }
            val deezerResult = deezerRequest.await()
            val profilesResult = profilesRequest.await()
            if (deezerResult is Outcome.Err && profilesResult is Outcome.Err) {
                return@coroutineScope Outcome.Err(deezerResult.error)
            }

            val deezerTop = deezerResult.getOrNull().orEmpty()
            val profileIds = profilesResult.getOrNull().orEmpty()
            val profileSongs =
                profileIds
                    .map { id -> async { itunes.profileSongs(id) } }
                    .awaitAll()
                    .mapNotNull { it.getOrNull() }
            if (deezerTop.isEmpty() && profileSongs.isEmpty() && deezerResult is Outcome.Err) {
                return@coroutineScope Outcome.Err(deezerResult.error)
            }
            Outcome.Ok(mergeArtistTracks(deezerTop, profileSongs))
        }
}
