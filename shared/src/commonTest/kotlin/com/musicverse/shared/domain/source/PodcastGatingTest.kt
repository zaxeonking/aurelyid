@file:Suppress("ktlint:standard:max-line-length")

package com.musicverse.shared.domain.source

import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PodcastGatingTest {
    private fun track(
        id: String,
        url: String? = null,
    ) = Track(TrackId(id), "Judul Episode Panjang", "Acara Uji", "Acara Uji", 1800, null, url, null)

    @Test
    fun toWantedMarksPodcastEpisodes() {
        assertTrue(track("ytpod:vid1").toWanted().podcast)
        assertTrue(track("ytpod:apple.99").toWanted().podcast)
        assertTrue(track("sp1", "https://open.spotify.com/episode/abc").toWanted().podcast)
        assertFalse(track("sp2", "https://open.spotify.com/track/abc").toWanted().podcast)
        assertFalse(track("x").toWanted().podcast)
    }

    private class RecordingPlugin(
        override val id: String,
        private val podcastOnly: Boolean,
    ) : SourcePlugin {
        override val displayName: String = id
        var searches = 0

        override fun supports(wanted: WantedTrack): Boolean = !podcastOnly || wanted.podcast

        override suspend fun search(query: String): List<SourceHit> {
            searches += 1
            return listOf(SourceHit("h1", "Judul Episode Panjang", "Acara Uji", "Acara Uji", 1800.0, ""))
        }

        override suspend fun streams(hitId: String): List<StreamSource> = listOf(StreamSource("https://cdn.test/a.mp3", 0, "audio/mpeg", null, null, null))
    }

    private val clock =
        object : Clock {
            override fun nowMs(): Long = 1_000_000L
        }

    private fun matcher(plugin: SourcePlugin) = SourceMatcher(listOf(plugin), AudioProbe { _, _ -> 1800.0 }, clock)

    @Test
    fun podcastOnlyPluginIsSkippedForSongs() =
        runTest {
            val plugin = RecordingPlugin("applepodcast", podcastOnly = true)
            val result = matcher(plugin).resolve(WantedTrack("Judul Episode Panjang", "Acara Uji", 1800))
            assertNull(result.match)
            assertEquals(ResolveOutcome.NoMatch, result.outcome)
            assertEquals(0, plugin.searches)
        }

    @Test
    fun podcastOnlyPluginIsUsedForEpisodes() =
        runTest {
            val plugin = RecordingPlugin("applepodcast", podcastOnly = true)
            val result = matcher(plugin).resolve(WantedTrack("Judul Episode Panjang", "Acara Uji", 1800, podcast = true))
            assertNotNull(result.match)
            assertEquals(ResolveOutcome.Ok, result.outcome)
            assertTrue(plugin.searches >= 1)
        }
}
