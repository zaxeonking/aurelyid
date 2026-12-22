package id.my.aurely.shared.data.remote

import id.my.aurely.shared.core.result.AppResult
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.core.result.map
import id.my.aurely.shared.core.text.encodeUriComponent
import id.my.aurely.shared.core.text.trimJs
import id.my.aurely.shared.data.dto.ProviderListKey
import id.my.aurely.shared.data.dto.parseAlbumGenreIds
import id.my.aurely.shared.data.dto.parseDeezerAlbums
import id.my.aurely.shared.data.dto.parseDeezerArtists
import id.my.aurely.shared.data.dto.parseDeezerGenres
import id.my.aurely.shared.data.dto.parseDeezerPlaylistDetail
import id.my.aurely.shared.data.dto.parseDeezerPlaylists
import id.my.aurely.shared.data.dto.parseDeezerReleases
import id.my.aurely.shared.data.dto.parseDeezerTrackRefs
import id.my.aurely.shared.data.dto.parseDeezerTracks
import id.my.aurely.shared.data.dto.parseFirstTrackArtist
import id.my.aurely.shared.data.dto.parseTrackDetail
import id.my.aurely.shared.data.mapper.mapAlbumTracks
import id.my.aurely.shared.data.mapper.mapArtistAlbums
import id.my.aurely.shared.data.mapper.mapArtistChart
import id.my.aurely.shared.data.mapper.mapArtistSearch
import id.my.aurely.shared.data.mapper.mapDeezerTracks
import id.my.aurely.shared.data.mapper.mapGenres
import id.my.aurely.shared.data.mapper.mapNewReleases
import id.my.aurely.shared.data.mapper.mapPlaylistDetail
import id.my.aurely.shared.data.mapper.mapPlaylistHits
import id.my.aurely.shared.data.mapper.mapRadioCandidates
import id.my.aurely.shared.data.mapper.mapTrackArtist
import id.my.aurely.shared.data.mapper.mapTrackIsrc
import id.my.aurely.shared.data.mapper.mapTrackLookupRows
import id.my.aurely.shared.data.mapper.mapTrackTempo
import id.my.aurely.shared.domain.catalog.Album
import id.my.aurely.shared.domain.catalog.Artist
import id.my.aurely.shared.domain.catalog.Genre
import id.my.aurely.shared.domain.catalog.NewAlbumHit
import id.my.aurely.shared.domain.catalog.PlaylistHit
import id.my.aurely.shared.domain.catalog.PlaylistHitWithTracks
import id.my.aurely.shared.domain.catalog.RadioCandidate
import id.my.aurely.shared.domain.catalog.TrackLookupRow
import id.my.aurely.shared.domain.track.Track

class DeezerApi(
    private val http: ApiHttp,
) {
    suspend fun searchArtists(query: String): AppResult<List<Artist>> {
        val term = query.trimJs()
        if (term.isEmpty()) return Outcome.Ok(emptyList())
        return list("/search/artist?q=${encodeUriComponent(term)}&limit=10")
            .map { rows -> mapArtistSearch(parseDeezerArtists(rows)) }
    }

    suspend fun artistTopTracks(artistId: String): AppResult<List<Track>> =
        tracks("/artist/${encodeUriComponent(artistId)}/top?limit=100")

    suspend fun artistRadioTracks(
        artistId: String,
        limit: Int = 40,
    ): AppResult<List<Track>> = tracks("/artist/${encodeUriComponent(artistId)}/radio?limit=$limit")

    suspend fun artistAlbums(artistId: String): AppResult<List<Album>> =
        list("/artist/${encodeUriComponent(artistId)}/albums?limit=100")
            .map { rows -> mapArtistAlbums(parseDeezerAlbums(rows)) }

    suspend fun albumTracks(
        album: Album,
        artistName: String,
    ): AppResult<List<Track>> =
        list("/album/${encodeUriComponent(album.id)}/tracks?limit=200")
            .map { rows -> mapAlbumTracks(parseDeezerTracks(rows), album, artistName) }

    suspend fun chartTracks(limit: Int = 30): AppResult<List<Track>> = tracks("/chart/0/tracks?limit=$limit")

    suspend fun chartArtists(limit: Int = 20): AppResult<List<Artist>> =
        list("/chart/0/artists?limit=$limit").map { rows -> mapArtistChart(parseDeezerArtists(rows)) }

    suspend fun genres(): AppResult<List<Genre>> = list("/genre").map { rows -> mapGenres(parseDeezerGenres(rows)) }

    suspend fun genreTracks(
        genreId: String,
        limit: Int = 50,
    ): AppResult<List<Track>> = tracks("/chart/${encodeUriComponent(genreId)}/tracks?limit=$limit")

    suspend fun genreArtists(
        genreId: String,
        limit: Int = 12,
    ): AppResult<List<Artist>> =
        list("/chart/${encodeUriComponent(genreId)}/artists?limit=$limit")
            .map { rows -> mapArtistChart(parseDeezerArtists(rows)) }

    suspend fun searchTrackArtist(query: String): AppResult<Artist?> {
        val term = query.trimJs()
        if (term.isEmpty()) return Outcome.Ok(null)
        return list("/search?q=${encodeUriComponent(term)}&limit=1")
            .map { rows -> mapTrackArtist(parseFirstTrackArtist(rows)) }
    }

    suspend fun searchTracks(
        query: String,
        limit: Int = 10,
    ): AppResult<List<Track>> {
        val term = query.trimJs()
        if (term.isEmpty()) return Outcome.Ok(emptyList())
        return tracks("/search?q=${encodeUriComponent(term)}&limit=${limit.coerceIn(1, 25)}")
    }

    suspend fun chartPlaylists(limit: Int = 12): AppResult<List<PlaylistHit>> =
        list("/chart/0/playlists?limit=$limit").map { rows -> mapPlaylistHits(parseDeezerPlaylists(rows)) }

    suspend fun searchPlaylists(
        query: String,
        limit: Int = 2,
    ): AppResult<List<PlaylistHit>> {
        val term = query.trimJs()
        if (term.isEmpty()) return Outcome.Ok(emptyList())
        return list("/search/playlist?q=${encodeUriComponent(term)}&limit=$limit")
            .map { rows -> mapPlaylistHits(parseDeezerPlaylists(rows)) }
    }

    suspend fun playlistDetail(playlistId: String): AppResult<PlaylistHitWithTracks?> =
        http
            .getProviderObject("$DEEZER_BASE_URL/playlist/${encodeUriComponent(playlistId)}")
            .map { body -> mapPlaylistDetail(parseDeezerPlaylistDetail(body)) }

    suspend fun newReleases(limit: Int = 16): AppResult<List<NewAlbumHit>> =
        list("/editorial/0/releases?limit=$limit").map { rows -> mapNewReleases(parseDeezerReleases(rows)) }

    suspend fun moodTracks(
        query: String,
        limit: Int = 50,
    ): AppResult<List<Track>> {
        val q = encodeUriComponent(query)
        val lists =
            when (val found = list("/search/playlist?q=$q&limit=$MOOD_PLAYLIST_LIMIT")) {
                is Outcome.Err -> return Outcome.Err(found.error)
                is Outcome.Ok -> parseDeezerPlaylists(found.value)
            }
        for (hit in lists) {
            val playlistId = hit.id ?: continue
            val playlistTracks =
                when (val rows = list("/playlist/${encodeUriComponent(playlistId)}/tracks?limit=$limit")) {
                    is Outcome.Err -> return Outcome.Err(rows.error)
                    is Outcome.Ok -> mapDeezerTracks(parseDeezerTracks(rows.value))
                }
            if (playlistTracks.size >= MOOD_MIN_TRACKS) return Outcome.Ok(playlistTracks)
        }
        return tracks("/search?q=$q&limit=$limit")
    }

    suspend fun artistRadioCandidates(
        artistId: String,
        limit: Int = 60,
    ): AppResult<List<RadioCandidate>> =
        list("/artist/${encodeUriComponent(artistId)}/radio?limit=$limit")
            .map { rows -> mapRadioCandidates(parseDeezerTrackRefs(rows)) }

    suspend fun seedLookup(
        title: String,
        artist: String,
    ): AppResult<List<TrackLookupRow>> = trackLookup(title, artist, SEED_LOOKUP_LIMIT)

    suspend fun trackIdLookup(
        title: String,
        artist: String,
    ): AppResult<List<TrackLookupRow>> = trackLookup(title, artist, TRACK_ID_LOOKUP_LIMIT)

    suspend fun albumGenreIds(albumId: String): AppResult<List<Long>> =
        http
            .getProviderObject("$DEEZER_BASE_URL/album/${encodeUriComponent(albumId)}")
            .map { body -> parseAlbumGenreIds(body) }

    suspend fun trackTempo(deezerTrackId: String): AppResult<Double?> =
        http
            .getProviderObject("$DEEZER_BASE_URL/track/${encodeUriComponent(deezerTrackId)}")
            .map { body -> mapTrackTempo(parseTrackDetail(body)) }

    suspend fun trackIsrc(deezerTrackId: String): AppResult<String?> =
        http
            .getProviderObject("$DEEZER_BASE_URL/track/${encodeUriComponent(deezerTrackId)}")
            .map { body -> mapTrackIsrc(parseTrackDetail(body)) }

    private suspend fun trackLookup(
        title: String,
        artist: String,
        limit: Int,
    ): AppResult<List<TrackLookupRow>> {
        val q = "artist:\"${artist.replace("\"", "")}\" track:\"${title.replace("\"", "")}\""
        return list("/search?q=${encodeUriComponent(q)}&limit=$limit")
            .map { rows -> mapTrackLookupRows(parseDeezerTrackRefs(rows)) }
    }

    private suspend fun list(pathAndQuery: String) =
        http.getProviderList("$DEEZER_BASE_URL$pathAndQuery", ProviderListKey.DEEZER)

    private suspend fun tracks(pathAndQuery: String): AppResult<List<Track>> =
        list(pathAndQuery).map { rows -> mapDeezerTracks(parseDeezerTracks(rows)) }
}

private const val MOOD_PLAYLIST_LIMIT = 3
private const val MOOD_MIN_TRACKS = 10
private const val SEED_LOOKUP_LIMIT = 5
private const val TRACK_ID_LOOKUP_LIMIT = 8
