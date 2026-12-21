@file:Suppress("ktlint:standard:max-line-length")

package com.musicverse.shared.data.source

import com.musicverse.shared.data.remote.ItunesApi
import com.musicverse.shared.data.remote.Reply
import com.musicverse.shared.data.remote.fakeApiHttp
import com.musicverse.shared.data.remote.resultsBody
import com.musicverse.shared.domain.source.WantedTrack
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ApplePodcastSourcePluginTest {
    private fun episode(
        id: Int,
        title: String,
        show: String = "Acara Uji",
        url: String? = "https://cdn.test/ep$id.mp3?x=1",
    ): String {
        val ep = if (url == null) "" else ",\"episodeUrl\":\"$url\""
        return "{\"wrapperType\":\"podcastEpisode\",\"kind\":\"podcast-episode\",\"trackId\":$id,\"trackName\":\"$title\"," +
            "\"collectionName\":\"$show\",\"artistName\":\"Host\",\"trackTimeMillis\":1800000," +
            "\"artworkUrl600\":\"https://img.test/600.jpg\"$ep}"
    }

    @Test
    fun supportsOnlyPodcastTracks() {
        val plugin = ApplePodcastSourcePlugin(ItunesApi(fakeApiHttp { Reply(resultsBody()) }))
        assertTrue(plugin.supports(WantedTrack("Ep 1", "Acara Uji", 1800, podcast = true)))
        assertFalse(plugin.supports(WantedTrack("Lagu", "Artis", 200)))
    }

    @Test
    fun searchMapsEpisodesAndStreamsUseRememberedUrlWithoutExtraRequest() =
        runTest {
            val requests = mutableListOf<String>()
            val plugin =
                ApplePodcastSourcePlugin(
                    ItunesApi(fakeApiHttp(requests) { Reply(resultsBody(episode(7, "Episode Tujuh"), episode(8, "Tanpa Audio", url = null))) }),
                    storefronts = listOf("us"),
                )

            val hits = plugin.search("episode tujuh")
            assertEquals(1, hits.size)
            assertEquals("7", hits[0].id)
            assertEquals("Acara Uji", hits[0].artist)
            assertEquals(1800.0, hits[0].durationSeconds)
            assertTrue(requests.single().contains("entity=podcastEpisode"))

            val streams = plugin.streams("7")
            assertEquals("https://cdn.test/ep7.mp3?x=1", streams.single().url)
            assertEquals("audio/mpeg", streams.single().mime)
            assertEquals(1, requests.size)
        }

    @Test
    fun streamsFallBackToLookupWhenNotRemembered() =
        runTest {
            val requests = mutableListOf<String>()
            val plugin =
                ApplePodcastSourcePlugin(
                    ItunesApi(fakeApiHttp(requests) { Reply(resultsBody(episode(9, "Ep 9", url = "https://cdn.test/a.m4a"))) }),
                    storefronts = listOf("us"),
                )
            val stream = plugin.streams("9").single()
            assertEquals("https://cdn.test/a.m4a", stream.url)
            assertEquals("audio/mp4", stream.mime)
            assertTrue(requests.single().contains("/lookup?id=9"))
        }
}
