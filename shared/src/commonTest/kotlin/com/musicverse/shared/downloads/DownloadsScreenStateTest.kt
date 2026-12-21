package com.musicverse.shared.downloads

import com.musicverse.shared.domain.download.Download
import com.musicverse.shared.domain.download.DownloadJob
import com.musicverse.shared.domain.download.FailedEntry
import com.musicverse.shared.domain.download.QueueState
import com.musicverse.shared.domain.download.Transfer
import com.musicverse.shared.domain.download.TransferStatus
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private fun track(n: Int) = Track(TrackId("t$n"), "Lagu $n", "Artis $n", "", 200, null, "https://open.spotify.com/track/sp$n", null)

private fun job(n: Int) = DownloadJob(track(n), "sp-sp$n")

private fun transfer(
    n: Int,
    status: TransferStatus,
) = Transfer(key = "sp-sp$n", status = status)

private fun dl(n: Int) = Download("sp-sp$n", track(n), "sp-sp$n.mp3", null, 1_000L, 0L, true)

class DownloadsScreenStateTest {
    @Test
    fun emptyEverything_isEmpty() {
        val s = downloadsScreenOf(emptyList(), emptyList(), QueueState())
        assertTrue(s.isEmpty)
        assertFalse(s.hasQueue)
        assertFalse(s.toolbar.visible)
    }

    @Test
    fun rowsOrder_currentThenQueueThenFailed() {
        val q =
            QueueState(
                current = job(1),
                queue = listOf(job(2), job(3)),
                failed = mapOf("sp-sp4" to FailedEntry(job(4), 0)),
                transfers =
                    mapOf(
                        "sp-sp1" to transfer(1, TransferStatus.Downloading),
                        "sp-sp2" to transfer(2, TransferStatus.Queued),
                        "sp-sp3" to transfer(3, TransferStatus.Queued),
                        "sp-sp4" to transfer(4, TransferStatus.Error),
                    ),
            )
        val s = downloadsScreenOf(emptyList(), emptyList(), q)
        assertEquals(listOf("sp-sp1", "sp-sp2", "sp-sp3", "sp-sp4"), s.rows.map { it.key })
        assertTrue(s.hasQueue)
        assertFalse(s.isEmpty)
        assertEquals(2, s.toolbar.waiting)
        assertEquals(1, s.toolbar.failed)
    }

    @Test
    fun jobWithoutTransfer_isSkipped_andDuplicatesShowOnce() {
        val q =
            QueueState(
                current = job(1),
                queue = listOf(job(1), job(2)),
                transfers = mapOf("sp-sp1" to transfer(1, TransferStatus.Downloading)),
            )
        val s = downloadsScreenOf(emptyList(), emptyList(), q)
        assertEquals(listOf("sp-sp1"), s.rows.map { it.key })
    }

    @Test
    fun summaryAndGroups_comeFromDownloads() {
        val s = downloadsScreenOf(listOf(dl(1), dl(2)), emptyList(), QueueState())
        assertEquals(2, s.summary.count)
        assertEquals(2_000L, s.summary.bytes)
        assertEquals(2, s.groups.singles.size)
        assertFalse(s.isEmpty)
    }

    @Test
    fun pausedFlag_followsQueue() {
        assertTrue(downloadsScreenOf(emptyList(), emptyList(), QueueState(paused = true)).paused)
    }

    @Test
    fun rowCarriesLabelLeadingAndAffordances() {
        val q =
            QueueState(
                current = job(1),
                failed = mapOf("sp-sp2" to FailedEntry(job(2), 0)),
                transfers =
                    mapOf(
                        "sp-sp1" to transfer(1, TransferStatus.Downloading).copy(percent = 40),
                        "sp-sp2" to transfer(2, TransferStatus.Error).copy(message = "Gagal"),
                    ),
            )
        val rows = downloadsScreenOf(emptyList(), emptyList(), q).rows
        assertEquals(TransferLabel.Downloading(40, false), rows[0].label)
        assertEquals(TransferLeading.Working, rows[0].leading)
        assertTrue(rows[0].affordances.canToggleHold)
        assertTrue(rows[0].affordances.showClose)
        assertTrue(rows[0].affordances.showProgress)
        assertEquals(TransferLabel.Failed("Gagal"), rows[1].label)
        assertEquals(TransferLeading.Error, rows[1].leading)
        assertTrue(rows[1].affordances.showRetry)
        assertTrue(rows[1].affordances.showClose)
    }

    @Test
    fun nameFallsBackToTrackTitle_andNoteFollowsPause() {
        val q =
            QueueState(
                queue = listOf(job(1)),
                transfers = mapOf("sp-sp1" to transfer(1, TransferStatus.Queued)),
                paused = true,
                restored = 3,
            )
        val s = downloadsScreenOf(emptyList(), emptyList(), q)
        assertEquals("Lagu 1", s.rows[0].name)
        assertEquals(ToolbarNote.Restored(3), s.note)
        assertEquals(TransferLabel.Paused, s.rows[0].label)
    }

    @Test
    fun settingsFlagsFollowQueueSettings() {
        val q = QueueState(settings = com.musicverse.shared.domain.download.DownloadSettings(wifiOnly = true))
        val s = downloadsScreenOf(emptyList(), emptyList(), q)
        assertTrue(s.wifiOnly)
        assertFalse(s.chargingOnly)
    }
}
