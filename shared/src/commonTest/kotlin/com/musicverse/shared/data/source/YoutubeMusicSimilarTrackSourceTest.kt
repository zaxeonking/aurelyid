package com.musicverse.shared.data.source

import com.musicverse.shared.data.remote.Reply
import com.musicverse.shared.data.remote.fakeApiHttp
import com.musicverse.shared.domain.player.SimilarTrackSource
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import com.musicverse.shared.sync.remote.YoutubeMusicLinkApi
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class YoutubeMusicSimilarTrackSourceTest {
    private val seed = Track(TrackId("dz-1"), "Hati-Hati", "Tulus, Lain", "", 200, null, null, null)

    private fun row(id: String, title: String) =
        """{"playlistPanelVideoRenderer":{"videoId":"$id","title":{"runs":[{"text":"$title"}]},""" +
            """"longBylineText":{"runs":[{"text":"Art","navigationEndpoint":{"browseEndpoint":{"browseId":"UC1"}}}]},""" +
            """"lengthText":{"runs":[{"text":"3:10"}]}}}"""

    private val searchBody = """{"x":[{"watchEndpoint":{"videoId":"SEED1"}}]}"""
    private val nextBody = """{"q":[${row("SEED1", "Hati-Hati")},${row("R1", "Satu")},${row("R2", "Dua")}]}"""

    private fun source(requests: MutableList<String>, fallback: SimilarTrackSource? = null, next: String = nextBody) =
        YoutubeMusicSimilarTrackSource(
            YoutubeMusicLinkApi(
                fakeApiHttp(requests) { url ->
                    when {
                        url.contains("/search") -> Reply(searchBody)
                        url.contains("/next") -> Reply(next)
                        else -> Reply("{}")
                    }
                },
            ),
            fallback,
        )

    @Test
    fun relatedComesFromYoutubeMusicRadioWithoutTheSeedItself() =
        runTest {
            val out = source(mutableListOf()).similarTo(seed)
            assertEquals(listOf("ytm-R1", "ytm-R2"), out.map { it.id.value })
        }

    @Test
    fun videoIdLookupIsRememberedPerSeed() =
        runTest {
            val requests = mutableListOf<String>()
            val s = source(requests)
            s.similarTo(seed)
            s.similarTo(seed)
            assertEquals(1, requests.count { it.contains("/search") })
            assertEquals(2, requests.count { it.contains("/next") })
        }

    @Test
    fun emptyResultFallsBackToTheOtherSource() =
        runTest {
            val fb = SimilarTrackSource { listOf(Track(TrackId("dz-9"), "Fallback", "X", "", null, null, null, null)) }
            val out = source(mutableListOf(), fb, next = "{}").similarTo(seed)
            assertEquals(listOf("dz-9"), out.map { it.id.value })
        }
}
