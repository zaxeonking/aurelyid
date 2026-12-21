package com.musicverse.shared.domain.player

import com.musicverse.shared.domain.playlist.trackIdentity
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class QueueKindTest {
    private fun ep(i: Int) = Track(TrackId("ytpod:e$i"), "Ep$i", "Pod", "", 2400, null, "https://youtube.com/watch?v=e$i", null)

    private fun ids(q: List<Track>) = q.map { it.id.value }

    @Test
    fun kindFollowsIdPrefixSpotifyEpisodeUrlAndKnownIdentity() {
        assertEquals(QueueKind.Music, track(1).queueKind())
        assertEquals(QueueKind.Podcast, ep(1).queueKind())
        val spEp = Track(TrackId("sp1"), "E", "P", "", 100, null, "https://open.spotify.com/episode/abc", null)
        assertEquals(QueueKind.Podcast, spEp.queueKind())
        val downloaded = Track(TrackId("dl-key-1"), "E", "P", "", 100, null, null, null)
        assertEquals(QueueKind.Music, downloaded.queueKind())
        assertEquals(QueueKind.Podcast, downloaded.queueKind(setOf(trackIdentity(downloaded))))
    }

    @Test
    fun sameKindQueueKeepsOnlyKindOfSelectedTrack() {
        val mixed = listOf(track(0), track(1), ep(2), track(3), ep(4))
        val music = sameKindQueue(mixed, 3)
        assertEquals(listOf("t0", "t1", "t3"), ids(music.queue))
        assertEquals(2, music.index)
        val pod = sameKindQueue(mixed, 4)
        assertEquals(listOf("ytpod:e2", "ytpod:e4"), ids(pod.queue))
        assertEquals(1, pod.index)
    }

    @Test
    fun sameKindQueueReturnsInputWhenAlreadyPure() {
        val q = tracks(3)
        assertEquals(FilteredQueue(q, 1), sameKindQueue(q, 1))
    }

    @Test
    fun playQueueDropsOtherKindAndPlaysSelectedTrack() {
        val h = Harness().play(listOf(track(0), ep(1), track(2), ep(3)), 2)
        assertEquals(listOf("t0", "t2"), ids(h.s.playback.queue))
        assertEquals(1, h.s.playback.currentIndex)
        assertEquals("t2", h.s.playback.currentTrack?.id?.value)
        val p = Harness().play(listOf(track(0), ep(1), track(2), ep(3)), 3)
        assertEquals(listOf("ytpod:e1", "ytpod:e3"), ids(p.s.playback.queue))
        assertEquals("ytpod:e3", p.s.playback.currentTrack?.id?.value)
    }

    @Test
    fun addToQueueAcceptsOtherKind() {
        val e = addToQueue(QueueSnapshot(tracks(3), 0, null), ep(9), QueuePosition.End, fromSearch = true)
        assertEquals(QueueAddResult.Added, e.result)
        assertEquals(4, e.queue.size)
    }

    @Test
    fun machineAddsOtherKindToQueue() {
        val h = Harness().playing(queue = tracks(3), index = 0)
        h.send(UserAction.AddToQueue(ep(9), QueuePosition.End, fromSearch = true))
        assertEquals(4, h.s.playback.queue.size)
    }

}
