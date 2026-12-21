package com.musicverse.shared.library

import com.musicverse.shared.domain.playlist.trackIdentity
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PodcastFollowsTest {
    private fun ep(n: Int) =
        Track(
            id = TrackId("ytpod:vid$n"),
            title = "Episode $n",
            artistText = "Show",
            album = "Show",
            durationSeconds = 600,
            coverUrl = null,
            externalUrl = "https://music.youtube.com/watch?v=vid$n",
            isrc = null,
        )

    @Test
    fun newEpisodesKeepSourceOrderAndSkipKnown() {
        val existing = listOf(ep(2), ep(1))
        val fetched = listOf(ep(4), ep(3), ep(2), ep(1))
        val fresh = planPodcastUpdate(existing, emptyList(), fetched)
        assertEquals(listOf("Episode 4", "Episode 3"), fresh.map { it.title })
    }

    @Test
    fun seenEpisodeDeletedByUserIsNotReAdded() {
        val existing = listOf(ep(2))
        val seen = listOf(ep(1), ep(2)).map { trackIdentity(it) }
        val fresh = planPodcastUpdate(existing, seen, listOf(ep(3), ep(2), ep(1)))
        assertEquals(listOf("Episode 3"), fresh.map { it.title })
    }

    @Test
    fun followsRoundTripAndTolerateGarbage() {
        val f = PodcastFollow("p1", "MPSPabc", "Show", "Author", null, listOf("a", "b"))
        assertEquals(listOf(f), parsePodcastFollows(encodePodcastFollows(listOf(f))))
        assertTrue(parsePodcastFollows("bukan json").isEmpty())
        assertTrue(parsePodcastFollows(null).isEmpty())
        assertTrue(parsePodcastFollows("""[1,{"playlistId":"x"}]""").isEmpty())
    }
}
