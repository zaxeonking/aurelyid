package com.musicverse.shared.domain.playlist

import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class PodcastEpisodeRestoreTest {
    private fun track(
        id: String,
        url: String?,
    ) = Track(
        id = TrackId(id),
        title = "Eps",
        artistText = "Acara",
        album = "",
        durationSeconds = null,
        coverUrl = null,
        externalUrl = url,
        isrc = null,
    )

    @Test
    fun youtubeUrlGivesYtpodId() {
        assertEquals("ytpod:abc_DEF-123", podcastEpisodeIdFromUrl("https://music.youtube.com/watch?v=abc_DEF-123"))
        assertEquals("ytpod:abc_DEF-123", podcastEpisodeIdFromUrl("https://www.youtube.com/watch?list=x&v=abc_DEF-123&t=5"))
    }

    @Test
    fun appleUrlGivesAppleId() {
        assertEquals("ytpod:apple.1000612345678", podcastEpisodeIdFromUrl("https://podcasts.apple.com/us/podcast/x/id1?i=1000612345678&uo=4"))
    }

    @Test
    fun unknownUrlGivesNull() {
        assertNull(podcastEpisodeIdFromUrl("https://open.spotify.com/episode/abc"))
        assertNull(podcastEpisodeIdFromUrl(null))
        assertNull(podcastEpisodeIdFromUrl("https://music.youtube.com/watch"))
    }

    @Test
    fun playlistEntryRegainsYtpodId() {
        val stored = track("k3j9-track", "https://music.youtube.com/watch?v=vid12345678")
        assertEquals("ytpod:vid12345678", stored.asPodcastEpisode().id.value)
    }

    @Test
    fun alreadyYtpodIsUntouched() {
        val t = track("ytpod:vid1", "https://music.youtube.com/watch?v=vid1")
        assertSame(t, t.asPodcastEpisode())
    }

    @Test
    fun onlyKnownEpisodesAreRestored() {
        val episode = track("a-track", "https://music.youtube.com/watch?v=vid12345678")
        val song = track("b-track", "https://music.youtube.com/watch?v=song1234567")
        val out = restorePodcastEpisodes(listOf(episode, song), setOf(trackIdentity(episode)))
        assertEquals("ytpod:vid12345678", out[0].id.value)
        assertEquals("b-track", out[1].id.value)
    }
}

class EpisodeKeepsIdInPlaylistTest {
    @Test
    fun episodeKeepsYtpodIdWhenAddedToPlaylist() {
        val ep =
            Track(
                id = TrackId("ytpod:vid12345678"),
                title = "Eps",
                artistText = "Acara",
                album = "Acara",
                durationSeconds = 3000,
                coverUrl = null,
                externalUrl = "https://music.youtube.com/watch?v=vid12345678",
                isrc = null,
            )
        val base = UserPlaylist("my-x", "X", 0L, 0L, emptyList())
        val (next, result) = addTracksToUserPlaylist(base, listOf(ep), 1L) { "rand" }
        assertEquals(1, result.added)
        assertEquals("ytpod:vid12345678", next.tracks.single().id.value)
    }
}
