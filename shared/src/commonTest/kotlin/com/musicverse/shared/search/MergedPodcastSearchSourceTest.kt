@file:Suppress("ktlint:standard:max-line-length")

package com.musicverse.shared.search

import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.data.remote.ItunesApi
import com.musicverse.shared.data.remote.Reply
import com.musicverse.shared.data.remote.fakeApiHttp
import com.musicverse.shared.data.remote.resultsBody
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MergedPodcastSearchSourceTest {
    private fun ytTrack(
        video: String,
        title: String,
        show: String = "Dunia Podcast",
        cover: String? = null,
        sec: Int? = null,
    ) = Track(TrackId("ytpod:$video"), title, show, show, sec, cover, "https://music.youtube.com/watch?v=$video", null)

    private fun appleShowJson(
        cid: Int,
        name: String,
        artist: String = "Raditya",
    ) = "{\"wrapperType\":\"track\",\"kind\":\"podcast\",\"collectionId\":$cid,\"collectionName\":\"$name\",\"artistName\":\"$artist\",\"artworkUrl600\":\"https://img.test/s$cid.jpg\"}"

    private fun appleEpJson(
        id: Int,
        cid: Int,
        title: String,
        show: String = "Dunia Podcast",
        millis: Int = 1_800_000,
    ) = "{\"wrapperType\":\"podcastEpisode\",\"kind\":\"podcast-episode\",\"trackId\":$id,\"collectionId\":$cid,\"trackName\":\"$title\",\"collectionName\":\"$show\"," +
        "\"trackTimeMillis\":$millis,\"artworkUrl600\":\"https://img.test/e$id.jpg\",\"episodeUrl\":\"https://cdn.test/$id.mp3\"}"

    private class FakePrimary(
        val shows: List<PodcastShow> = emptyList(),
        val eps: List<Track> = emptyList(),
        val fail: Boolean = false,
    ) : PodcastSearchSource {
        override suspend fun searchShows(query: String): AppResult<List<PodcastShow>> =
            if (fail) Outcome.Err(com.musicverse.shared.core.error.MvError.Network(false)) else Outcome.Ok(shows)

        override suspend fun searchEpisodes(query: String): AppResult<List<Track>> =
            if (fail) Outcome.Err(com.musicverse.shared.core.error.MvError.Network(false)) else Outcome.Ok(eps)

        override suspend fun episodes(show: PodcastShow): AppResult<List<Track>> =
            if (fail) Outcome.Err(com.musicverse.shared.core.error.MvError.Network(false)) else Outcome.Ok(eps)
    }

    @Test
    fun showsAreMergedWithoutDuplicatesAndAppleFillsGaps() =
        runTest {
            val yt = PodcastShow("MPSPabc", "Dunia Podcast", "", null)
            val api = ItunesApi(fakeApiHttp { Reply(resultsBody(appleShowJson(1, "Dunia Podcast"), appleShowJson(2, "Acara Lain"))) })
            val source = MergedPodcastSearchSource(FakePrimary(shows = listOf(yt)), api, storefronts = listOf("us"))

            val shows = (source.searchShows("dunia") as Outcome.Ok).value

            assertEquals(2, shows.size)
            assertEquals("MPSPabc", shows[0].id)
            assertEquals("Raditya", shows[0].author)
            assertEquals("https://img.test/s1.jpg", shows[0].coverUrl)
            assertEquals("apple:2", shows[1].id)
        }

    @Test
    fun episodesMergeSameTitleAndAddAppleOnly() =
        runTest {
            val yt = PodcastShow("MPSPabc", "Dunia Podcast", "Raditya", null)
            val api =
                ItunesApi(
                    fakeApiHttp { url ->
                        if (url.contains("entity=podcast&")) {
                            Reply(resultsBody(appleShowJson(1, "Dunia Podcast")))
                        } else {
                            Reply(resultsBody(appleShowJson(1, "Dunia Podcast"), appleEpJson(11, 1, "Episode Satu"), appleEpJson(12, 1, "Episode Dua")))
                        }
                    },
                )
            val primary = FakePrimary(shows = listOf(yt), eps = listOf(ytTrack("vidA", "Episode Satu")))
            val source = MergedPodcastSearchSource(primary, api, storefronts = listOf("us"))
            source.searchShows("dunia")

            val eps = (source.episodes(yt) as Outcome.Ok).value

            assertEquals(listOf("ytpod:vidA", "ytpod:apple.12"), eps.map { it.id.value })
            assertEquals("https://img.test/e11.jpg", eps[0].coverUrl)
            assertEquals(1800, eps[0].durationSeconds)
            assertNull(eps[1].podcastVideoId())
            assertEquals("vidA", eps[0].podcastVideoId())
        }

    @Test
    fun oneCatalogFailingStillShowsTheOther() =
        runTest {
            val api = ItunesApi(fakeApiHttp { Reply(resultsBody(appleShowJson(5, "Acara Apple"))) })
            val source = MergedPodcastSearchSource(FakePrimary(fail = true), api, storefronts = listOf("us"))

            val shows = (source.searchShows("acara") as Outcome.Ok).value

            assertEquals(listOf("apple:5"), shows.map { it.id })
            assertTrue(source.searchEpisodes("acara") is Outcome.Ok)
        }

    @Test
    fun similarLongTitlesWithCloseDurationAreOneEpisode() {
        val yt = listOf(ytTrack("v1", "Obrolan Santai Tentang Hidup", sec = 3000))
        val ap =
            listOf(ytTrack("apple.9", "#12 Obrolan Santai Tentang Hidup", sec = 3010))
        assertEquals(1, mergeEpisodes(yt, ap).size)
        // Eps 1 vs Eps 10: judul pendek tidak digabung.
        assertEquals(2, mergeEpisodes(listOf(ytTrack("a", "Eps 1")), listOf(ytTrack("apple.b", "Eps 10"))).size)
    }
}
