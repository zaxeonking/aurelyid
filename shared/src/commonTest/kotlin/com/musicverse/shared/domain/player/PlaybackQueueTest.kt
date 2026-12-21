package com.musicverse.shared.domain.player

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Aturan antrean murni (`05` §7.4). Ekspektasi dari dokumen kontrak; belum dibandingkan dengan `playerQueue.ts` asli [I]. */
class PlaybackQueueTest {
    private fun snap(
        n: Int,
        index: Int?,
        order: List<Int>? = null,
    ) = QueueSnapshot(tracks(n), index, order)

    private fun ids(q: List<com.musicverse.shared.domain.track.Track>) = q.map { it.id.value }

    @Test
    fun nextAndPreviousLinear() {
        assertEquals(1, nextIndex(3, 0, null))
        assertNull(nextIndex(3, 2, null))
        assertEquals(1, previousIndex(3, 2, null))
        assertNull(previousIndex(3, 0, null))
    }

    @Test
    fun nextAndPreviousFollowShuffleOrder() {
        val order = listOf(1, 2, 0)
        assertEquals(2, nextIndex(3, 1, order))
        assertEquals(0, nextIndex(3, 2, order))
        assertNull(nextIndex(3, 0, order))
        assertEquals(2, previousIndex(3, 0, order))
        assertNull(previousIndex(3, 1, order))
    }

    @Test
    fun unusableOrderFallsBackToLinear() {
        assertEquals(1, nextIndex(3, 0, listOf(0, 1))) // panjang salah
        assertEquals(1, nextIndex(3, 0, listOf(5, 6, 7))) // tidak memuat indeks aktif
    }

    @Test
    fun invalidCurrentIndexGivesNull() {
        assertNull(nextIndex(3, null, null))
        assertNull(nextIndex(3, 3, null))
        assertNull(previousIndex(3, -1, null))
        assertNull(nextIndex(0, 0, null))
    }

    @Test
    fun plainShuffleStartsAtStartIndexAndIsPermutation() {
        repeat(20) {
            val o = PlainShuffle(kotlin.random.Random(it)).order(tracks(6), 4)
            assertEquals(4, o.first())
            assertEquals((0 until 6).toList(), o.sorted())
        }
        assertEquals(emptyList(), PlainShuffle().order(tracks(0), 0))
    }

    @Test
    fun addToEmptyQueueStarts() {
        val e = addToQueue(QueueSnapshot(emptyList(), null, null), track(9), QueuePosition.Next, fromSearch = false)
        assertEquals(QueueAddResult.Started, e.result)
        assertEquals(listOf("t9"), ids(e.queue))
        assertEquals(0, e.index)
    }

    @Test
    fun addCurrentTrackAddsCopy() {
        val e = addToQueue(snap(3, 1), track(1), QueuePosition.Next, fromSearch = true)
        assertEquals(QueueAddResult.Added, e.result)
        assertEquals(listOf("t0", "t1", "t1", "t2"), ids(e.queue))
        assertEquals(1, e.index)
    }

    @Test
    fun addOutsideTrackNotFromSearchIsAdded() {
        val e = addToQueue(snap(3, 0), track(9), QueuePosition.Next, fromSearch = false)
        assertEquals(QueueAddResult.Added, e.result)
        assertEquals(listOf("t0", "t9", "t1", "t2"), ids(e.queue))
    }

    @Test
    fun addFromSearchNextAndEnd() {
        val next = addToQueue(snap(3, 0), track(9), QueuePosition.Next, fromSearch = true)
        assertEquals(QueueAddResult.Added, next.result)
        assertEquals(listOf("t0", "t9", "t1", "t2"), ids(next.queue))
        assertEquals(0, next.index)
        val end = addToQueue(snap(3, 0), track(9), QueuePosition.End, fromSearch = true)
        assertEquals(listOf("t0", "t1", "t2", "t9"), ids(end.queue))
    }

    @Test
    fun addAlreadyQueuedTrackAddsAnotherEntry() {
        val e = addToQueue(snap(4, 0), track(3), QueuePosition.Next, fromSearch = false)
        assertEquals(QueueAddResult.Added, e.result)
        assertEquals(listOf("t0", "t3", "t1", "t2", "t3"), ids(e.queue))
    }

    @Test
    fun editingWhileShuffledRespectsUserOrderAndResetsOrder() {
        // order 2,0,1 dengan lagu aktif t0 (posisi ke-2 dalam order) -> tampil: t2,t0,t1
        val e = addToQueue(snap(3, 0, listOf(2, 0, 1)), track(9), QueuePosition.Next, fromSearch = true)
        assertEquals(listOf("t2", "t0", "t9", "t1"), ids(e.queue))
        assertEquals(1, e.index)
        assertEquals(listOf(0, 1, 2, 3), e.shuffleOrder)
    }

    @Test
    fun moveUpcoming() {
        val e = moveUpcoming(snap(5, 1), from = 0, to = 2)!! // upcoming: t2,t3,t4 -> t3,t4,t2
        assertEquals(listOf("t0", "t1", "t3", "t4", "t2"), ids(e.queue))
        assertEquals(1, e.index)
    }

    @Test
    fun moveUpcomingInvalidIsNull() {
        assertNull(moveUpcoming(snap(3, 0), 0, 5))
        assertNull(moveUpcoming(snap(3, 0), -1, 0))
        assertNull(moveUpcoming(snap(3, 2), 0, 0)) // tidak ada "Berikutnya"
        assertNull(moveUpcoming(QueueSnapshot(emptyList(), null, null), 0, 0))
    }

    @Test
    fun removeUpcomingNeverRemovesCurrent() {
        val e = removeUpcoming(snap(4, 1), 0)!!
        assertEquals(listOf("t0", "t1", "t3"), ids(e.queue))
        assertNull(removeUpcoming(snap(4, 1), 2))
        assertNull(removeUpcoming(snap(4, 3), 0))
        assertTrue(e.queue.any { it.id.value == "t1" })
    }

    @Test
    fun removeWhileShuffledMaterializes() {
        val e = removeUpcoming(snap(4, 0, listOf(0, 3, 1, 2)), 0)!! // tampil t0,t3,t1,t2 -> hapus t3
        assertEquals(listOf("t0", "t1", "t2"), ids(e.queue))
        assertEquals(listOf(0, 1, 2), e.shuffleOrder)
    }
}
