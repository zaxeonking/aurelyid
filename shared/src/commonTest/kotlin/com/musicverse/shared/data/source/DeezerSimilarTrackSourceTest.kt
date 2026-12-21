package com.musicverse.shared.data.source

import com.musicverse.shared.data.remote.DeezerApi
import com.musicverse.shared.data.remote.Reply
import com.musicverse.shared.data.remote.fakeApiHttp
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DeezerSimilarTrackSourceTest {
    private fun seed(artist: String = "Art") = Track(TrackId("s"), "Song", artist, "", 200, null, null, null)

    private fun row(
        id: Int,
        album: Int,
    ) = """{"id":$id,"title":"T$id","duration":180,"link":"https://www.deezer.com/track/$id",""" +
        """"artist":{"id":8,"name":"Other"},"album":{"id":$album,"title":"A","cover_medium":"https://i.test/c.jpg"}}"""

    private fun data(vararg rows: String) = """{"data":[${rows.joinToString(",")}]}"""

    private val seedRow =
        """{"id":10,"title":"Song","duration":200,"link":"https://www.deezer.com/track/10",""" +
            """"artist":{"id":7,"name":"Art"},"album":{"id":55,"title":"A"}}"""

    private fun source(
        requests: MutableList<String> = mutableListOf(),
        handler: (String) -> Reply,
    ) = DeezerSimilarTrackSource(DeezerApi(fakeApiHttp(requests, handler)), Random(1))

    @Test
    fun ranksByGenreThenTempo() =
        runTest {
            val handler = { url: String ->
                when {
                    url.contains("/search/artist") -> Reply(data())
                    url.contains("/search?q=") -> Reply(data(seedRow))
                    url.contains("/artist/7/radio") -> Reply(data(row(103, 66), row(102, 66), row(101, 55)))
                    url.contains("/album/55") -> Reply("""{"genres":{"data":[{"id":132}]}}""")
                    url.contains("/album/66") -> Reply("""{"genres":{"data":[{"id":99}]}}""")
                    url.endsWith("/track/10") -> Reply("""{"bpm":120}""")
                    url.endsWith("/track/101") -> Reply("""{"bpm":118}""")
                    url.endsWith("/track/102") -> Reply("""{"bpm":125}""")
                    url.endsWith("/track/103") -> Reply("""{"bpm":200}""")
                    else -> Reply("{}", HttpStatusCode.NotFound)
                }
            }

            val titles = source(handler = handler).similarTo(seed()).map { it.title }

            // 101: genre +2 dan tempo +1; 102: tempo +1; 103: tidak ada.
            assertEquals(listOf("T101", "T102", "T103"), titles)
        }

    @Test
    fun withoutSeedMatchFallsBackToArtistSearchAndKeepsAllCandidates() =
        runTest {
            val requests = mutableListOf<String>()
            val handler = { url: String ->
                when {
                    url.contains("/search/artist") -> Reply(data("""{"id":7,"name":"art"}"""))
                    url.contains("/search?q=") -> Reply(data())
                    url.contains("/artist/7/radio") -> Reply(data(row(101, 55), row(102, 66), row(103, 66)))
                    else -> Reply("{}", HttpStatusCode.NotFound)
                }
            }

            val titles = source(requests, handler).similarTo(seed()).map { it.title }

            assertEquals(setOf("T101", "T102", "T103"), titles.toSet())
            assertTrue(requests.none { it.contains("/album/") || it.contains("/track/") })
        }

    @Test
    fun trackWithoutArtistNameRequestsNothing() =
        runTest {
            val requests = mutableListOf<String>()
            assertEquals(emptyList(), source(requests) { Reply(data()) }.similarTo(seed(artist = "")))
            assertTrue(requests.isEmpty())
        }

    @Test
    fun serverErrorsMeanEmptyListSoRadioFallsBackToHistory() =
        runTest {
            val result = source { Reply("", HttpStatusCode.InternalServerError) }.similarTo(seed())
            assertEquals(emptyList(), result)
        }

    @Test
    fun failingGenreAndTempoLookupsKeepOriginalCandidates() =
        runTest {
            val handler = { url: String ->
                when {
                    url.contains("/search/artist") -> Reply(data())
                    url.contains("/search?q=") -> Reply(data(seedRow))
                    url.contains("/artist/7/radio") -> Reply(data(row(101, 55), row(102, 66)))
                    else -> Reply("", HttpStatusCode.InternalServerError)
                }
            }
            assertEquals(2, source(handler = handler).similarTo(seed()).size)
        }
}
