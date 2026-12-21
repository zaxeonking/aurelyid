package com.musicverse.shared.home

import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.data.remote.DeezerApi
import com.musicverse.shared.domain.catalog.Artist
import com.musicverse.shared.domain.catalog.Genre
import com.musicverse.shared.domain.catalog.NewAlbumHit
import com.musicverse.shared.domain.catalog.PlaylistHit
import com.musicverse.shared.domain.catalog.PlaylistHitWithTracks
import com.musicverse.shared.domain.track.Track

/**
 * Permintaan jaringan yang dipakai [HomeFeedService] (legacy `services/artistApi.ts`, semuanya dari Deezer). Antarmuka
 * kecil supaya layanan dan pelari bisa dites tanpa jaringan; implementasi produksi: [DeezerHomeSource].
 */
interface HomeDataSource {
    suspend fun chartTracks(limit: Int): AppResult<List<Track>>


    suspend fun artistRadio(
        artistId: String,
        limit: Int,
    ): AppResult<List<Track>>

    suspend fun searchArtists(query: String): AppResult<List<Artist>>

    suspend fun searchTrackArtist(query: String): AppResult<Artist?>

    suspend fun genres(): AppResult<List<Genre>>

    /** Daftar genre untuk tab Jelajah; [genres] tetap milik Deezer (dipakai personalisasi). */
    suspend fun browseGenres(): AppResult<List<Genre>> = genres()

    suspend fun genreTracks(
        genreId: String,
        limit: Int,
    ): AppResult<List<Track>>

    suspend fun genreArtists(
        genreId: String,
        limit: Int,
    ): AppResult<List<Artist>>

    suspend fun moodTracks(
        query: String,
        limit: Int,
    ): AppResult<List<Track>>

    suspend fun chartPlaylists(limit: Int): AppResult<List<PlaylistHit>>

    suspend fun newReleases(limit: Int): AppResult<List<NewAlbumHit>>

    suspend fun searchPlaylists(
        query: String,
        limit: Int,
    ): AppResult<List<PlaylistHit>>

    suspend fun playlistDetail(playlistId: String): AppResult<PlaylistHitWithTracks?>

    /**
     * Id genre Deezer untuk satu artis, lewat album salah satu lagunya ([sampleTitle]): Deezer tidak memberi genre per
     * artis. Kosong = tidak ketemu. Bawaan kosong supaya sumber lain/palsu tidak wajib mengisinya.
     */
    suspend fun artistGenreIds(
        artist: String,
        sampleTitle: String,
    ): AppResult<List<Long>> = Outcome.Ok(emptyList())
}

/** [HomeDataSource] di atas [DeezerApi] (9.3/9.3b). */
class DeezerHomeSource(
    private val api: DeezerApi,
) : HomeDataSource {
    override suspend fun chartTracks(limit: Int) = api.chartTracks(limit)


    override suspend fun artistRadio(
        artistId: String,
        limit: Int,
    ) = api.artistRadioTracks(artistId, limit)

    override suspend fun searchArtists(query: String) = api.searchArtists(query)

    override suspend fun searchTrackArtist(query: String) = api.searchTrackArtist(query)

    override suspend fun genres() = api.genres()

    override suspend fun genreTracks(
        genreId: String,
        limit: Int,
    ) = api.genreTracks(genreId, limit)

    override suspend fun genreArtists(
        genreId: String,
        limit: Int,
    ) = api.genreArtists(genreId, limit)

    override suspend fun moodTracks(
        query: String,
        limit: Int,
    ) = api.moodTracks(query, limit)

    override suspend fun chartPlaylists(limit: Int) = api.chartPlaylists(limit)

    override suspend fun newReleases(limit: Int) = api.newReleases(limit)

    override suspend fun searchPlaylists(
        query: String,
        limit: Int,
    ) = api.searchPlaylists(query, limit)

    override suspend fun playlistDetail(playlistId: String) = api.playlistDetail(playlistId)

    override suspend fun artistGenreIds(
        artist: String,
        sampleTitle: String,
    ): AppResult<List<Long>> {
        val rows =
            when (val found = api.seedLookup(sampleTitle, artist)) {
                is Outcome.Ok -> found.value
                is Outcome.Err -> return found
            }
        val albumId =
            rows
                .firstOrNull { !it.albumId.isNullOrEmpty() && sameArtist(it.artistName.orEmpty(), artist) }
                ?.albumId
                ?: return Outcome.Ok(emptyList())
        return api.albumGenreIds(albumId)
    }
}
