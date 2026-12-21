package com.musicverse.shared.data.remote

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.domain.catalog.Album
import com.musicverse.shared.domain.catalog.Artist
import com.musicverse.shared.domain.catalog.Genre
import com.musicverse.shared.domain.track.Track
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

private const val ARTIST_ROWS_JSON =
    "{\"data\":[" +
        "{\"id\":10,\"name\":\"Ungu\",\"picture_big\":\"https://img.test/u.jpg\",\"nb_fan\":500}," +
        "{\"id\":11,\"name\":\"Ungu Band\",\"nb_fan\":900}," +
        "{\"id\":10,\"name\":\"Duplikat\",\"nb_fan\":1}," +
        "{\"name\":\"TanpaId\"}]}"

class DeezerApiTest {
    private fun api(
        requests: MutableList<String> = mutableListOf(),
        handler: (String) -> Reply,
    ) = DeezerApi(fakeApiHttp(requests, handler))

    private fun <T> value(result: AppResult<T>): T = assertIs<Outcome.Ok<T>>(result).value

    @Test
    fun searchArtistsBuildsUrlDedupesAndSortsByFans() =
        runTest {
            val requests = mutableListOf<String>()
            val result =
                api(requests) { Reply(ARTIST_ROWS_JSON) }.searchArtists("  Ungu & Co  ")

            assertEquals(listOf("https://api.deezer.com/search/artist?q=Ungu%20%26%20Co&limit=10"), requests)
            val artists: List<Artist> = value(result)
            assertEquals(listOf("Ungu Band", "Ungu"), artists.map { it.name })
            assertEquals(listOf("11", "10"), artists.map { it.id })
            assertNull(artists[0].pictureUrl)
            assertEquals("https://img.test/u.jpg", artists[1].pictureUrl)
        }

    @Test
    fun searchArtistsBlankQueryReturnsEmptyWithoutRequest() =
        runTest {
            val requests = mutableListOf<String>()
            val result = api(requests) { Reply(ARTIST_ROWS_JSON) }.searchArtists(" \u00A0 ")
            assertEquals(Outcome.Ok(emptyList<Artist>()), result)
            assertEquals(0, requests.size)
        }

    @Test
    fun providerErrorBodyWithHttp200IsBadResponse() =
        runTest {
            val result = api { Reply("{\"error\":{\"type\":\"Exception\",\"code\":4}}") }.chartTracks()
            assertEquals(Outcome.Err(MvError.BadResponse("provider_error")), result)
        }

    @Test
    fun httpErrorAndNonJsonAreMapped() =
        runTest {
            val http500 = api { Reply("{}", HttpStatusCode.InternalServerError) }.genres()
            assertEquals(Outcome.Err(MvError.BadResponse("http_500")), http500)
            val notJson = api { Reply("<html>") }.genres()
            assertEquals(Outcome.Err(MvError.BadResponse("not_json")), notJson)
        }

    @Test
    fun missingDataKeyIsEmptyListNotError() =
        runTest {
            val result = api { Reply("{\"total\":0}") }.chartArtists()
            assertEquals(Outcome.Ok(emptyList<Artist>()), result)
        }

    @Test
    fun artistTopTracksMapsDeezerTracks() =
        runTest {
            val requests = mutableListOf<String>()
            val result =
                api(requests) { Reply(dataBody(deezerTrackJson(1, "Song A"), "{\"id\":2}")) }.artistTopTracks("10")

            assertEquals(listOf("https://api.deezer.com/artist/10/top?limit=100"), requests)
            val tracks: List<Track> = value(result)
            assertEquals(1, tracks.size) // baris tanpa judul dibuang
            assertEquals("dz-1", tracks[0].id.value)
            assertEquals("Art", tracks[0].artistText)
            assertEquals(185, tracks[0].durationSeconds)
            assertEquals("https://www.deezer.com/track/1", tracks[0].externalUrl)
        }

    @Test
    fun artistRadioAndChartsUseLegacyLimits() =
        runTest {
            val requests = mutableListOf<String>()
            val deezer = api(requests) { Reply(dataBody()) }
            deezer.artistRadioTracks("10")
            deezer.artistRadioTracks("10", limit = 20)
            deezer.chartTracks()
            deezer.chartArtists()
            deezer.genreTracks("132")
            deezer.genreArtists("132")
            deezer.genres()

            assertEquals(
                listOf(
                    "https://api.deezer.com/artist/10/radio?limit=40",
                    "https://api.deezer.com/artist/10/radio?limit=20",
                    "https://api.deezer.com/chart/0/tracks?limit=30",
                    "https://api.deezer.com/chart/0/artists?limit=20",
                    "https://api.deezer.com/chart/132/tracks?limit=50",
                    "https://api.deezer.com/chart/132/artists?limit=12",
                    "https://api.deezer.com/genre",
                ),
                requests,
            )
        }

    @Test
    fun genresDropAllAndRowsWithoutName() =
        runTest {
            val body =
                dataBody(
                    "{\"id\":0,\"name\":\"Semua\"}",
                    "{\"id\":132,\"name\":\"Pop\",\"picture_medium\":\"https://img.test/p.jpg\"}",
                    "{\"id\":133}",
                )
            val genres: List<Genre> = value(api { Reply(body) }.genres())
            assertEquals(listOf("Pop"), genres.map { it.name })
            assertEquals("132", genres[0].id)
        }

    @Test
    fun artistAlbumsSortsNewestFirstAndOneAlbumPerTitle() =
        runTest {
            val requests = mutableListOf<String>()
            val body =
                dataBody(
                    "{\"id\":1,\"title\":\"Lama\",\"release_date\":\"2001-05-01\",\"record_type\":\"album\"}",
                    "{\"id\":2,\"title\":\"Baru\",\"release_date\":\"2020-01-01\",\"record_type\":\"single\"}",
                    "{\"id\":3,\"title\":\"lama\",\"release_date\":\"1999-01-01\",\"record_type\":\"album\"}",
                )
            val albums: List<Album> = value(api(requests) { Reply(body) }.artistAlbums("10"))

            assertEquals(listOf("https://api.deezer.com/artist/10/albums?limit=100"), requests)
            assertEquals(listOf("Baru", "Lama"), albums.map { it.title })
            assertEquals(listOf("Single", "Album"), albums.map { it.kind })
            assertEquals("2020", albums[0].year)
        }

    @Test
    fun albumTracksUseAlbumTitleAndFallbackArtist() =
        runTest {
            val requests = mutableListOf<String>()
            val album = Album("77", "Judul Album", "https://img.test/a.jpg", "2020", "Album", false)
            val body = dataBody("{\"id\":5,\"title\":\"Lagu 1\"}")
            val tracks: List<Track> = value(api(requests) { Reply(body) }.albumTracks(album, "Artis Cadangan"))

            assertEquals(listOf("https://api.deezer.com/album/77/tracks?limit=200"), requests)
            assertEquals("Judul Album", tracks[0].album)
            assertEquals("Artis Cadangan", tracks[0].artistText)
            assertEquals("https://img.test/a.jpg", tracks[0].coverUrl)
        }

    @Test
    fun searchTrackArtistUsesFirstRowAndZeroFans() =
        runTest {
            val requests = mutableListOf<String>()
            val body = dataBody("{\"id\":1,\"title\":\"x\",\"artist\":{\"id\":42,\"name\":\"Penyanyi\"}}")
            val artist: Artist? = value(api(requests) { Reply(body) }.searchTrackArtist(" lagu "))

            assertEquals(listOf("https://api.deezer.com/search?q=lagu&limit=1"), requests)
            assertEquals("42", artist?.id)
            assertEquals(0L, artist?.fans)
        }

    @Test
    fun searchTrackArtistBlankOrEmptyResultIsNull() =
        runTest {
            val requests = mutableListOf<String>()
            val deezer = api(requests) { Reply(dataBody()) }
            assertEquals(Outcome.Ok(null), deezer.searchTrackArtist("  "))
            assertEquals(0, requests.size)
            assertEquals(Outcome.Ok(null), deezer.searchTrackArtist("tak ada"))
            assertEquals(1, requests.size)
        }
}
