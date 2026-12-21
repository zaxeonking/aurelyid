package com.musicverse.shared.library

import com.musicverse.shared.domain.download.downloadKeyOf
import com.musicverse.shared.domain.player.QueueAddResult
import com.musicverse.shared.domain.player.QueuePosition
import com.musicverse.shared.domain.player.QueueSnapshot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TrackMenuTest {
    private val none = MenuQueueContext(QueueSnapshot(emptyList(), null, null), null)

    private fun items(entries: List<TrackMenuEntry>) = entries.map { it.item }

    @Test
    fun downloadEntryIsLastAndOnlyWhenAllowed() {
        assertFalse(TrackMenuItem.Download in items(trackMenuEntries(libTrack(1), none, inSource = true)))
        val withDownload = items(trackMenuEntries(libTrack(1), none, inSource = true, canDownload = true))
        assertEquals(TrackMenuItem.Download, withDownload.last())
        assertEquals(TrackMenuItem.StartRadio, withDownload[withDownload.size - 2])
        val fromSearch = items(trackMenuEntries(libTrack(1), none, inSource = false, fromSearch = true, canDownload = true))
        assertEquals(TrackMenuItem.Download, fromSearch.last())
    }

    @Test
    fun noQueueOffersQueueEntriesAndPlaylistActions() {
        val e = trackMenuEntries(libTrack(1), none, inSource = true)
        assertEquals(
            listOf(
                TrackMenuItem.PlayNow, TrackMenuItem.PlayNext, TrackMenuItem.AddToQueue, TrackMenuItem.SaveToPlaylist,
                TrackMenuItem.CopyToPlaylist, TrackMenuItem.MoveToPlaylist, TrackMenuItem.MoveAll, TrackMenuItem.RemoveFromPlaylist,
                TrackMenuItem.StartRadio,
            ),
            items(e),
        )
        assertTrue(e.all { it.enabled })
    }

    @Test
    fun runningQueueStillOffersQueueEntries() {
        val queue = QueueSnapshot(listOf(libTrack(8), libTrack(9)), 0, null)
        val e = trackMenuEntries(libTrack(1), MenuQueueContext(queue, libTrack(8)), inSource = true)
        assertTrue(TrackMenuItem.AddToQueue in items(e))
    }

    @Test
    fun searchRowsCanAlwaysQueueEvenWithARunningQueue() {
        val queue = QueueSnapshot(listOf(libTrack(8), libTrack(9)), 0, null)
        val ctx = MenuQueueContext(queue, libTrack(8))
        val e = trackMenuEntries(libTrack(1), ctx, inSource = false, fromSearch = true)
        assertEquals(
            listOf(
                TrackMenuItem.PlayNow, TrackMenuItem.PlayNext, TrackMenuItem.AddToQueue, TrackMenuItem.SaveToPlaylist,
                TrackMenuItem.StartRadio,
            ),
            items(e),
        )
    }

    @Test
    fun currentTrackHidesAddToQueueButKeepsPlayNext() {
        val queue = QueueSnapshot(listOf(libTrack(1), libTrack(2)), 0, null)
        val ctx = MenuQueueContext(queue, libTrack(1))
        val e = trackMenuEntries(libTrack(1), ctx, inSource = false)
        assertTrue(e.first { it.item == TrackMenuItem.PlayNext }.enabled)
        assertFalse(TrackMenuItem.AddToQueue in items(e))
        // Juga di menu hasil cari / menu pemutar (fromSearch = true).
        assertFalse(TrackMenuItem.AddToQueue in items(trackMenuEntries(libTrack(1), ctx, inSource = false, fromSearch = true)))
        // Lagu lain tetap bisa ditambahkan.
        assertTrue(TrackMenuItem.AddToQueue in items(trackMenuEntries(libTrack(2), ctx, inSource = false)))
    }

    @Test
    fun isCurrentTrackFollowsQueueIndex() {
        val queue = QueueSnapshot(listOf(libTrack(1), libTrack(2)), 1, null)
        assertFalse(isCurrentTrack(queue, libTrack(1)))
        assertTrue(isCurrentTrack(queue, libTrack(2)))
        assertFalse(isCurrentTrack(QueueSnapshot(emptyList(), null, null), libTrack(1)))
    }

    @Test
    fun previewMatchesPlayerRules() {
        assertEquals(QueueAddResult.Started, previewQueueAdd(QueueSnapshot(emptyList(), null, null), libTrack(1), QueuePosition.End))
        val running = QueueSnapshot(listOf(libTrack(8), libTrack(9)), 0, null)
        assertEquals(QueueAddResult.Added, previewQueueAdd(running, libTrack(1), QueuePosition.End))
        assertEquals(QueueAddResult.Added, previewQueueAdd(running, libTrack(9), QueuePosition.Next))
        assertEquals(QueueAddResult.Added, previewQueueAdd(running, libTrack(8), QueuePosition.End))
    }

    @Test
    fun offlineBlockOnlyWhenOfflineAndNotDownloaded() {
        val t = libTrack(1)
        val key = downloadKeyOf(t)
        assertFalse(isOfflineBlocked(true, emptySet(), t))
        assertTrue(isOfflineBlocked(false, emptySet(), t))
        assertFalse(isOfflineBlocked(false, setOf(key), t))
    }

    @Test
    fun pinEntryAppearsOnlyWhenAvailable() {
        val plain = items(trackMenuEntries(libTrack(1), none, inSource = true))
        assertFalse(TrackMenuItem.ReleasePin in plain)
        val both = items(trackMenuEntries(libTrack(1), none, inSource = true, hasPin = true))
        assertTrue(TrackMenuItem.ReleasePin in both)
        // Urutan legacy: ... Hapus dari playlist, Lepas pilihan manual, Radio.
        assertTrue(both.indexOf(TrackMenuItem.RemoveFromPlaylist) < both.indexOf(TrackMenuItem.ReleasePin))
        assertTrue(both.indexOf(TrackMenuItem.ReleasePin) < both.indexOf(TrackMenuItem.StartRadio))
    }

    @Test
    fun radioIsOfferedWithARunningQueue() {
        val queue = QueueSnapshot(listOf(libTrack(8), libTrack(9)), 0, null)
        val e = trackMenuEntries(libTrack(1), MenuQueueContext(queue, libTrack(8)), inSource = true)
        assertTrue(TrackMenuItem.StartRadio in items(e))
        assertTrue(e.first { it.item == TrackMenuItem.StartRadio }.enabled)
    }
}
