package id.my.aurely.shared.data.remote

import id.my.aurely.shared.core.result.AppResult
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.core.result.getOrNull
import id.my.aurely.shared.data.mapper.mergeArtistTracks
import id.my.aurely.shared.domain.catalog.Artist
import id.my.aurely.shared.domain.track.Track
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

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
