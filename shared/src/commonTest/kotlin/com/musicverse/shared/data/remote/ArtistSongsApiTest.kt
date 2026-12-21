package com.musicverse.shared.data.remote

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.domain.catalog.Artist
import com.musicverse.shared.domain.track.Track
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

private val ARTIST = Artist(id = "10", name = "Ungu", pictureUrl = null, fans = 0L)

/** Pengarah URL per sumber; yang tidak diisi menjawab HTTP 500. */
private class Routes(
    var deezerTop: Reply = Reply("{}", HttpStatusCode.InternalServerError),
    var profiles: Reply = Reply("{}", HttpStatusCode.InternalServerError),
    var songs: Map<String, Reply> = emptyMap(),
) {
    fun reply(url: String): Reply =
        when {
            "api.deezer.com/artist/10/top" in url -> deezerTop
            "itunes.apple.com/search" in url -> profiles
            "itunes.apple.com/lookup?id=" in url -> {
                val id = url.substringAfter("lookup?id=").substringBefore("&")
                songs[id] ?: Reply("{}", HttpStatusCode.InternalServerError)
            }
            else -> Reply("{}", HttpStatusCode.NotFound)
        }
}

class ArtistSongsApiTest {
    private fun songsApi(
        routes: Routes,
        requests: MutableList<String> = mutableListOf(),
    ): ArtistSongsApi {
        val http = fakeApiHttp(requests) { routes.reply(it) }
        return ArtistSongsApi(DeezerApi(http), ItunesApi(http))
    }

    private fun titles(result: AppResult<List<Track>>): List<String> =
        assertIs<Outcome.Ok<List<Track>>>(result).value.map { it.title }

    @Test
    fun mergesDeezerFirstThenAcceptedItunesProfileWithoutDuplicates() =
        runTest {
            val routes =
                Routes(
                    deezerTop =
                        Reply(dataBody(deezerTrackJson(1, "Cinta Pertama"), deezerTrackJson(2, "Lagu Dua"))),
                    profiles = Reply(resultsBody(itunesArtistJson(7, "Ungu"), itunesArtistJson(8, "UNGU"))),
                    songs =
                        mapOf(
                            // profil 7 berbagi judul dengan Deezer: diterima
                            "7" to
                                Reply(
                                    resultsBody(itunesTrackJson(70, "cinta pertama"), itunesTrackJson(71, "Lagu Baru")),
                                ),
                            // profil 8 tidak berbagi judul: artis lain ber-nama sama, ditolak
                            "8" to Reply(resultsBody(itunesTrackJson(80, "Lagu Orang Lain"))),
                        ),
                )

            val result = songsApi(routes).artistSongs(ARTIST)

            assertEquals(listOf("Cinta Pertama", "Lagu Dua", "Lagu Baru"), titles(result))
        }

    @Test
    fun deezerEmptyUsesFirstItunesProfileOnly() =
        runTest {
            val routes =
                Routes(
                    deezerTop = Reply(dataBody()),
                    profiles = Reply(resultsBody(itunesArtistJson(7, "Ungu"), itunesArtistJson(8, "Ungu"))),
                    songs =
                        mapOf(
                            "7" to Reply(resultsBody(itunesTrackJson(70, "Satu"))),
                            "8" to Reply(resultsBody(itunesTrackJson(80, "Dua"))),
                        ),
                )

            assertEquals(listOf("Satu"), titles(songsApi(routes).artistSongs(ARTIST)))
        }

    @Test
    fun bothSourcesFailingReturnsDeezerError() =
        runTest {
            val result = songsApi(Routes()).artistSongs(ARTIST)
            assertEquals(Outcome.Err(MvError.BadResponse("http_500")), result)
        }

    @Test
    fun deezerFailingButItunesWorkingStillReturnsItunesSongs() =
        runTest {
            val routes =
                Routes(
                    profiles = Reply(resultsBody(itunesArtistJson(7, "Ungu"))),
                    songs = mapOf("7" to Reply(resultsBody(itunesTrackJson(70, "Satu")))),
                )
            assertEquals(listOf("Satu"), titles(songsApi(routes).artistSongs(ARTIST)))
        }

    @Test
    fun deezerFailingAndNoItunesSongsLoadedReturnsDeezerError() =
        runTest {
            val routes = Routes(profiles = Reply(resultsBody(itunesArtistJson(7, "Ungu"))))
            val result = songsApi(routes).artistSongs(ARTIST)
            assertEquals(Outcome.Err(MvError.BadResponse("http_500")), result)
        }

    @Test
    fun itunesFailingButDeezerWorkingReturnsDeezerOnly() =
        runTest {
            val routes = Routes(deezerTop = Reply(dataBody(deezerTrackJson(1, "Satu"))))
            assertEquals(listOf("Satu"), titles(songsApi(routes).artistSongs(ARTIST)))
        }

    @Test
    fun deezerEmptyAndItunesProfileLookupFailingIsOkEmpty() =
        runTest {
            // Deezer BERHASIL tetapi kosong, iTunes gagal: bukan galat total (legacy: hanya bila Deezer rejected).
            val routes = Routes(deezerTop = Reply(dataBody()))
            assertEquals(emptyList(), titles(songsApi(routes).artistSongs(ARTIST)))
        }

    @Test
    fun requestsBothSourcesAndEachProfile() =
        runTest {
            val requests = mutableListOf<String>()
            val routes =
                Routes(
                    deezerTop = Reply(dataBody(deezerTrackJson(1, "Satu"))),
                    profiles = Reply(resultsBody(itunesArtistJson(7, "Ungu"), itunesArtistJson(8, "Ungu"))),
                    songs = mapOf("7" to Reply(resultsBody()), "8" to Reply(resultsBody())),
                )
            songsApi(routes, requests).artistSongs(ARTIST)

            assertEquals(4, requests.size)
            assertTrue(requests.any { "artist/10/top?limit=100" in it })
            assertTrue(requests.any { "lookup?id=7&" in it })
            assertTrue(requests.any { "lookup?id=8&" in it })
        }
}
