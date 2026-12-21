package com.musicverse.shared.domain.source

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PodcastPickFromIdTest {
    @Test
    fun youtubeEpisodeResolvesToYoutubeMusicVideoId() {
        val pick = WantedTrack("Ep 1", "Acara", 1800, podcast = true, trackId = "ytpod:abc123").podcastPickFromId()
        assertEquals("ytmusic", pick?.pluginId)
        assertEquals("abc123", pick?.hit?.id)
    }

    @Test
    fun appleEpisodeResolvesToApplePodcastsId() {
        val pick = WantedTrack("Ep 1", "Acara", null, podcast = true, trackId = "ytpod:apple.987").podcastPickFromId()
        assertEquals("applepodcast", pick?.pluginId)
        assertEquals("987", pick?.hit?.id)
    }

    @Test
    fun nonPodcastOrBlankIdsGiveNoPick() {
        assertNull(WantedTrack("Lagu", "Artis", 200, trackId = "spotify-abc").podcastPickFromId())
        assertNull(WantedTrack("Ep", "Acara", 1, podcast = true, trackId = "ytpod:").podcastPickFromId())
        assertNull(WantedTrack("Ep", "Acara", 1, podcast = true, trackId = "ytpod:apple.").podcastPickFromId())
        assertNull(WantedTrack("Ep", "Acara", 1, podcast = true).podcastPickFromId())
    }
}
