package com.musicverse.shared.domain.player

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class QueueResolveTest {
    private val list = tracks(5)

    @Test
    fun trustsHintOnlyWhenIdMatches() {
        assertEquals(ResolvedQueue(list, 3), resolveQueueForTrack(list, list[3], 3))
        // filter/pencarian menggeser tampilan: petunjuk salah -> dicari lewat id
        assertEquals(ResolvedQueue(list, 3), resolveQueueForTrack(list, list[3], 0))
        assertEquals(ResolvedQueue(list, 3), resolveQueueForTrack(list, list[3], 99))
        assertEquals(ResolvedQueue(list, 3), resolveQueueForTrack(list, list[3], -1))
    }

    @Test
    fun trackOutsideThePlaylistPlaysAlone() {
        val other = track(42)
        assertEquals(ResolvedQueue(listOf(other), 0), resolveQueueForTrack(list, other, 2))
    }

    @Test
    fun duplicateIdsStartAtTheTappedEntry() {
        val dup = listOf(track(0), track(1), track(0))
        assertEquals(2, resolveQueueForTrack(dup, dup[2], 2).index)
        assertEquals(0, resolveQueueForTrack(dup, dup[2], 1).index) // tanpa petunjuk sah: entri pertama
    }

    @Test
    fun playAll() {
        assertEquals(ResolvedQueue(list, 0), resolveQueueForPlayAll(list))
        assertNull(resolveQueueForPlayAll(emptyList()))
    }

    @Test
    fun upcomingFollowsPlayOrder() {
        assertEquals(listOf(3, 4), upcomingTracks(list, 2, null).map { it.index })
        assertEquals(emptyList(), upcomingTracks(list, 4, null))
        assertEquals(emptyList(), upcomingTracks(list, null, null))
        assertEquals(emptyList(), upcomingTracks(list, 9, null))
        val order = listOf(2, 4, 0, 3, 1)
        val up = upcomingTracks(list, 2, order)
        assertEquals(listOf(4, 0, 3, 1), up.map { it.index })
        assertEquals(list[4], up.first().track)
        // urutan acak tak cocok (panjang beda) diabaikan
        assertEquals(listOf(3, 4), upcomingTracks(list, 2, listOf(0, 1)).map { it.index })
    }
}
