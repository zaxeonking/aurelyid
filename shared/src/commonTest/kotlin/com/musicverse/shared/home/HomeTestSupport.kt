package com.musicverse.shared.home

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.domain.catalog.Artist
import com.musicverse.shared.domain.catalog.Genre
import com.musicverse.shared.domain.catalog.NewAlbumHit
import com.musicverse.shared.domain.catalog.PlaylistHit
import com.musicverse.shared.domain.catalog.PlaylistHitWithTracks
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId

internal class HomeFakeClock(
    var now: Long = 1_000_000L,
) : Clock {
    override fun nowMs(): Long = now
}

internal fun homeTrack(
    id: String,
    artist: String = "Tulus",
) = Track(TrackId(id), "Judul $id", artist, "", 200, null, null, null)

internal fun homeArtist(
    id: String,
    name: String,
) = Artist(id, name, "https://img/$id.jpg", 10)

internal fun homePlaylist(
    id: String,
    cover: String? = "https://img/$id.jpg",
    description: String? = null,
) = PlaylistHit(id, "Playlist $id", cover, cover, 10, null, description)

private val unavailable: AppResult<Nothing> = Outcome.Err(MvError.Network(timedOut = false))

/** Sumber palsu: setiap pemanggilan dihitung di [calls]; bawaan semuanya gagal (jaringan). */
internal class FakeHomeSource : HomeDataSource {
    val calls = ArrayList<String>()

    var chartTracks: AppResult<List<Track>> = unavailable
    var radio: (String) -> AppResult<List<Track>> = { unavailable }
    var artistSearch: (String) -> AppResult<List<Artist>> = { unavailable }
    var trackArtist: (String) -> AppResult<Artist?> = { unavailable }
    var genres: AppResult<List<Genre>> = unavailable
    var genreTracks: (String) -> AppResult<List<Track>> = { unavailable }
    var genreArtists: (String) -> AppResult<List<Artist>> = { unavailable }
    var mood: (String) -> AppResult<List<Track>> = { unavailable }
    var chartPlaylists: AppResult<List<PlaylistHit>> = unavailable
    var newReleases: AppResult<List<NewAlbumHit>> = unavailable
    var playlistSearch: (String) -> AppResult<List<PlaylistHit>> = { unavailable }
    var detail: (String) -> AppResult<PlaylistHitWithTracks?> = { unavailable }
    var artistGenres: (String) -> AppResult<List<Long>> = { Outcome.Ok(emptyList()) }

    fun count(prefix: String) = calls.count { it.startsWith(prefix) }

    override suspend fun chartTracks(limit: Int): AppResult<List<Track>> {
        calls += "chartTracks"
        return chartTracks
    }

    override suspend fun artistRadio(
        artistId: String,
        limit: Int,
    ): AppResult<List<Track>> {
        calls += "radio:$artistId"
        return radio(artistId)
    }

    override suspend fun searchArtists(query: String): AppResult<List<Artist>> {
        calls += "searchArtists:$query"
        return artistSearch(query)
    }

    override suspend fun searchTrackArtist(query: String): AppResult<Artist?> {
        calls += "trackArtist:$query"
        return trackArtist(query)
    }

    override suspend fun genres(): AppResult<List<Genre>> {
        calls += "genres"
        return genres
    }

    override suspend fun genreTracks(
        genreId: String,
        limit: Int,
    ): AppResult<List<Track>> {
        calls += "genreTracks:$genreId"
        return genreTracks(genreId)
    }

    override suspend fun genreArtists(
        genreId: String,
        limit: Int,
    ): AppResult<List<Artist>> {
        calls += "genreArtists:$genreId"
        return genreArtists(genreId)
    }

    override suspend fun moodTracks(
        query: String,
        limit: Int,
    ): AppResult<List<Track>> {
        calls += "mood:$query"
        return mood(query)
    }

    override suspend fun chartPlaylists(limit: Int): AppResult<List<PlaylistHit>> {
        calls += "chartPlaylists"
        return chartPlaylists
    }

    override suspend fun newReleases(limit: Int): AppResult<List<NewAlbumHit>> {
        calls += "newReleases"
        return newReleases
    }

    override suspend fun searchPlaylists(
        query: String,
        limit: Int,
    ): AppResult<List<PlaylistHit>> {
        calls += "playlistSearch:$query"
        return playlistSearch(query)
    }

    override suspend fun playlistDetail(playlistId: String): AppResult<PlaylistHitWithTracks?> {
        calls += "detail:$playlistId"
        return detail(playlistId)
    }

    override suspend fun artistGenreIds(
        artist: String,
        sampleTitle: String,
    ): AppResult<List<Long>> {
        calls += "artistGenres:$artist"
        return artistGenres(artist)
    }
}
