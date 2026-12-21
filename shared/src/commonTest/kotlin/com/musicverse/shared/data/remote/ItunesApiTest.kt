package com.musicverse.shared.data.remote

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.domain.track.Track
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class ItunesApiTest {
    private fun <T> value(result: AppResult<T>): T = assertIs<Outcome.Ok<T>>(result).value

    @Test
    fun artistProfileIdsBuildsUrlAndKeepsOnlyExactNames() =
        runTest {
            val requests = mutableListOf<String>()
            val body =
                resultsBody(
                    itunesArtistJson(1, "UNGU"),
                    itunesArtistJson(2, "Ungu Muda"),
                    itunesArtistJson(3, "ungu"),
                    itunesArtistJson(1, "Ungu"),
                )
            val itunes = ItunesApi(fakeApiHttp(requests) { Reply(body) })

            val ids = value(itunes.artistProfileIds("Ungu"))

            assertEquals(
                listOf(
                    "https://itunes.apple.com/search?term=Ungu&media=music&entity=musicArtist&limit=10&country=ID",
                ),
                requests,
            )
            assertEquals(listOf("1", "3"), ids)
        }

    @Test
    fun profileSongsSkipsArtistRowAndUpsizesCover() =
        runTest {
            val requests = mutableListOf<String>()
            val body = resultsBody(itunesArtistJson(9, "Art"), itunesTrackJson(100, "Lagu Satu"))
            val itunes = ItunesApi(fakeApiHttp(requests) { Reply(body) })

            val tracks: List<Track> = value(itunes.profileSongs("9"))

            assertEquals(
                listOf("https://itunes.apple.com/lookup?id=9&entity=song&limit=200&country=ID"),
                requests,
            )
            assertEquals(1, tracks.size)
            assertEquals("it-100", tracks[0].id.value)
            assertEquals(200, tracks[0].durationSeconds)
            assertEquals("https://img.test/300x300bb.jpg", tracks[0].coverUrl)
        }

    @Test
    fun searchSongRowsUsesStorefrontAndReturnsRawRows() =
        runTest {
            val requests = mutableListOf<String>()
            val body = resultsBody(itunesTrackJson(5, "Yuzutsu", "RADWIMPS"))
            val itunes = ItunesApi(fakeApiHttp(requests) { Reply(body) })

            val rows = value(itunes.searchSongRows("Yuzutsu RADWIMPS", "jp"))

            assertEquals(
                listOf(
                    "https://itunes.apple.com/search?term=Yuzutsu%20RADWIMPS" +
                        "&country=jp&media=music&entity=song&limit=10",
                ),
                requests,
            )
            assertEquals("Yuzutsu", rows.single().trackName)
            assertEquals(200_000.0, rows.single().trackTimeMillis)
        }

    @Test
    fun errorsAreMapped() =
        runTest {
            val http403 = ItunesApi(fakeApiHttp { Reply("{}", HttpStatusCode.Forbidden) }).profileSongs("9")
            assertEquals(Outcome.Err(MvError.BadResponse("http_403")), http403)
            val notJson = ItunesApi(fakeApiHttp { Reply("oops") }).artistProfileIds("x")
            assertEquals(Outcome.Err(MvError.BadResponse("not_json")), notJson)
        }
}
