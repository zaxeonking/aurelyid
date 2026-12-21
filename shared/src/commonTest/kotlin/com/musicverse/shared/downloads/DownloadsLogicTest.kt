package com.musicverse.shared.downloads

import com.musicverse.shared.domain.download.Download
import com.musicverse.shared.domain.download.HeldReason
import com.musicverse.shared.domain.download.LocalMediaState
import com.musicverse.shared.domain.download.LocalScanStatus
import com.musicverse.shared.domain.download.LocalTrack
import com.musicverse.shared.domain.download.Transfer
import com.musicverse.shared.domain.download.TransferStatus
import com.musicverse.shared.domain.playlist.UserPlaylist
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private fun track(n: Int) = Track(TrackId("t$n"), "Lagu $n", "Artis $n", "", 200, null, "https://open.spotify.com/track/sp$n", null)

/** Kunci unduhan untuk [track] = `sp-sp<n>` (tautan Spotify, `downloadKeyOf`). */
private fun dl(
    n: Int,
    bytes: Long = 1_000L,
): Download =
    Download(
        key = "sp-sp$n",
        track = track(n),
        fileName = "sp-sp$n.mp3",
        coverFileName = null,
        bytes = bytes,
        savedAt = 0L,
        tagged = true,
    )

private fun playlist(
    id: String,
    vararg tracks: Int,
) = UserPlaylist(id, "Playlist $id", 0, 0, tracks.map { track(it) })

private fun transfer(
    status: TransferStatus,
    percent: Int? = null,
    bytes: Long? = null,
    message: String? = null,
    forced: Boolean = false,
    held: Boolean = false,
) = Transfer("k", status, percent = percent, bytes = bytes, message = message, forced = forced, held = held)

class DownloadsGroupingTest {
    @Test
    fun playlistsGroupTheirDownloadedTracksInPlaylistOrder() {
        val items = listOf(dl(1), dl(2), dl(3))
        val g = groupDownloads(items, listOf(playlist("a", 3, 1), playlist("b", 2)))
        assertEquals(listOf("a", "b"), g.groups.map { it.id })
        assertEquals(listOf("sp-sp3", "sp-sp1"), g.groups[0].rows.map { it.key })
        assertEquals(emptyList(), g.singles)
    }

    @Test
    fun tracksInNoPlaylistAreSingles() {
        val g = groupDownloads(listOf(dl(1), dl(2)), listOf(playlist("a", 1)))
        assertEquals(listOf("sp-sp2"), g.singles.map { it.key })
    }

    @Test
    fun playlistWithoutDownloadsIsNotAGroup() {
        val g = groupDownloads(listOf(dl(1)), listOf(playlist("a", 9), playlist("b", 1)))
        assertEquals(listOf("b"), g.groups.map { it.id })
    }

    @Test
    fun duplicateTrackInOnePlaylistAppearsOnce() {
        val g = groupDownloads(listOf(dl(1)), listOf(playlist("a", 1, 1, 1)))
        assertEquals(1, g.groups.single().rows.size)
    }

    @Test
    fun sameDownloadCanBeInTwoGroups() {
        val g = groupDownloads(listOf(dl(1)), listOf(playlist("a", 1), playlist("b", 1)))
        assertEquals(listOf("a", "b"), g.groups.map { it.id })
        assertTrue(g.singles.isEmpty())
    }

    @Test
    fun duplicateKeysUseLastEntryInGroupsButSinglesKeepAll() {
        val first = dl(1, bytes = 10)
        val last = dl(1, bytes = 20)
        val inGroup = groupDownloads(listOf(first, last), listOf(playlist("a", 1)))
        assertEquals(20L, inGroup.groups.single().rows.single().bytes)
        val loose = groupDownloads(listOf(first, last), emptyList())
        assertEquals(listOf(10L, 20L), loose.singles.map { it.bytes })
    }

    @Test
    fun summarySumsBytes() {
        assertEquals(DownloadsSummary(2, 3_000L), downloadsSummaryOf(listOf(dl(1, 1_000), dl(2, 2_000))))
        assertEquals(DownloadsSummary(0, 0L), downloadsSummaryOf(emptyList()))
    }
}

class RemoveConfirmTest {
    @Test
    fun countsRowsAndBytesAndSharedKeys() {
        val groups = groupDownloads(listOf(dl(1, 100), dl(2, 200)), listOf(playlist("a", 1, 2), playlist("b", 2))).groups
        val a = groups.first { it.id == "a" }
        val c = removeConfirmFor("a", a.name, a.rows, groups)
        assertEquals(2, c.count)
        assertEquals(300L, c.bytes)
        assertEquals(1, c.sharedWithOthers)
        assertEquals(setOf("sp-sp1", "sp-sp2"), c.keys)
        assertFalse(c.isSingles)
    }

    @Test
    fun singlesNeverShareAndHideTheKeptPlaylistSentence() {
        val g = groupDownloads(listOf(dl(1), dl(2)), listOf(playlist("a", 1)))
        val c = removeConfirmFor(SINGLES_GROUP_ID, "Single songs", g.singles, g.groups)
        assertEquals(1, c.count)
        assertEquals(0, c.sharedWithOthers)
        assertTrue(c.isSingles)
    }

    @Test
    fun countIsRowsNotUniqueKeys() {
        val rows = listOf(dl(1), dl(1))
        val c = removeConfirmFor("a", "A", rows, emptyList())
        assertEquals(2, c.count)
        assertEquals(1, c.keys.size)
    }
}

class TransferLabelTest {
    @Test
    fun heldWinsOverEverything() {
        assertEquals(TransferLabel.Held, transferLabelOf(transfer(TransferStatus.Queued, held = true), paused = true, heldBy = HeldReason.Wifi))
        assertEquals(TransferLabel.HeldPreparing, transferLabelOf(transfer(TransferStatus.Resolving, held = true), paused = false, heldBy = null))
    }

    @Test
    fun queuedPausedThenWaitingThenPlain() {
        val t = transfer(TransferStatus.Queued)
        assertEquals(TransferLabel.Paused, transferLabelOf(t, paused = true, heldBy = HeldReason.Wifi))
        assertEquals(TransferLabel.WaitingFor("Wi-Fi and charging"), transferLabelOf(t, paused = false, heldBy = HeldReason.WifiAndCharging))
        assertEquals(TransferLabel.WaitingQueue, transferLabelOf(t, paused = false, heldBy = null))
    }

    @Test
    fun resolvingRespectsForcedAndMessage() {
        assertEquals(TransferLabel.PreparingThenPaused, transferLabelOf(transfer(TransferStatus.Resolving), paused = true, heldBy = null))
        assertEquals(TransferLabel.Preparing(null), transferLabelOf(transfer(TransferStatus.Resolving, forced = true), paused = true, heldBy = null))
        assertEquals(TransferLabel.Preparing("YouTube"), transferLabelOf(transfer(TransferStatus.Resolving, message = "YouTube"), paused = false, heldBy = null))
        assertEquals(TransferLabel.Preparing(null), transferLabelOf(transfer(TransferStatus.Resolving, message = ""), paused = false, heldBy = null))
    }

    @Test
    fun downloadingPercentBytesPlain() {
        assertEquals(TransferLabel.Downloading(42, false), transferLabelOf(transfer(TransferStatus.Downloading, percent = 42), paused = false, heldBy = null))
        assertEquals(TransferLabel.Downloading(0, false), transferLabelOf(transfer(TransferStatus.Downloading, percent = 0), paused = false, heldBy = null))
        assertEquals(TransferLabel.DownloadingBytes(5_000, false), transferLabelOf(transfer(TransferStatus.Downloading, bytes = 5_000), paused = false, heldBy = null))
        assertEquals(TransferLabel.DownloadingPlain(false), transferLabelOf(transfer(TransferStatus.Downloading, bytes = 0), paused = false, heldBy = null))
        assertEquals(TransferLabel.DownloadingPlain(false), transferLabelOf(transfer(TransferStatus.Downloading), paused = false, heldBy = null))
    }

    @Test
    fun downloadingNoteOnlyWhenPausedAndNotForced() {
        assertEquals(TransferLabel.Downloading(10, true), transferLabelOf(transfer(TransferStatus.Downloading, percent = 10), paused = true, heldBy = null))
        assertEquals(TransferLabel.Downloading(10, false), transferLabelOf(transfer(TransferStatus.Downloading, percent = 10, forced = true), paused = true, heldBy = null))
    }

    @Test
    fun errorKeepsMessageAsIsIncludingEmpty() {
        assertEquals(TransferLabel.Failed("Gagal"), transferLabelOf(transfer(TransferStatus.Error, message = "Gagal"), paused = false, heldBy = null))
        assertEquals(TransferLabel.Failed(null), transferLabelOf(transfer(TransferStatus.Error), paused = false, heldBy = null))
        assertEquals(TransferLabel.Failed(""), transferLabelOf(transfer(TransferStatus.Error, message = ""), paused = false, heldBy = null))
    }
}

class TransferLeadingTest {
    @Test
    fun leadingIcons() {
        assertEquals(TransferLeading.Error, transferLeadingOf(transfer(TransferStatus.Error), false, null))
        assertEquals(TransferLeading.Resume, transferLeadingOf(transfer(TransferStatus.Queued, held = true), false, null))
        assertEquals(TransferLeading.Paused, transferLeadingOf(transfer(TransferStatus.Queued), true, HeldReason.Wifi))
        assertEquals(TransferLeading.NoWifi, transferLeadingOf(transfer(TransferStatus.Queued), false, HeldReason.Wifi))
        assertEquals(TransferLeading.NoWifi, transferLeadingOf(transfer(TransferStatus.Queued), false, HeldReason.WifiAndCharging))
        assertEquals(TransferLeading.NoCharge, transferLeadingOf(transfer(TransferStatus.Queued), false, HeldReason.Charging))
        assertEquals(TransferLeading.Working, transferLeadingOf(transfer(TransferStatus.Queued), false, null))
        assertEquals(TransferLeading.Working, transferLeadingOf(transfer(TransferStatus.Resolving), true, HeldReason.Wifi))
        assertEquals(TransferLeading.Working, transferLeadingOf(transfer(TransferStatus.Downloading), false, null))
        assertEquals(TransferLeading.Resume, transferLeadingOf(transfer(TransferStatus.Downloading, held = true), false, null))
    }

    @Test
    fun affordances() {
        val queued = transferAffordancesOf(transfer(TransferStatus.Queued))
        assertTrue(queued.canToggleHold && queued.showClose && !queued.showProgress && !queued.showRetry)
        val resolving = transferAffordancesOf(transfer(TransferStatus.Resolving))
        assertTrue(resolving.canToggleHold && resolving.showProgress && resolving.showClose && !resolving.determinate)
        val downloading = transferAffordancesOf(transfer(TransferStatus.Downloading, percent = 5))
        assertTrue(downloading.showProgress && downloading.determinate && downloading.canToggleHold && downloading.showClose)
        val failed = transferAffordancesOf(transfer(TransferStatus.Error))
        assertTrue(failed.showManualSearch && failed.showRetry && failed.showClose && !failed.showProgress)
    }
}

class ToolbarTest {
    @Test
    fun countsWaitingFailedWorking() {
        val tb =
            transferToolbarOf(
                listOf(
                    transfer(TransferStatus.Queued),
                    transfer(TransferStatus.Queued, held = true),
                    transfer(TransferStatus.Error),
                    transfer(TransferStatus.Downloading),
                ),
            )
        assertEquals(1, tb.waiting)
        assertEquals(1, tb.failed)
        assertTrue(tb.working && tb.visible && tb.showPauseResume && tb.showRetryAll)
    }

    @Test
    fun onlyHeldOrWorkingMeansNoToolbar() {
        val tb = transferToolbarOf(listOf(transfer(TransferStatus.Queued, held = true), transfer(TransferStatus.Resolving)))
        assertFalse(tb.visible)
        assertTrue(tb.working)
    }

    @Test
    fun noteFollowsLegacyOrder() {
        assertEquals(ToolbarNote.Restored(3), toolbarNoteOf(paused = true, restored = 3, working = true, heldBy = null))
        assertEquals(ToolbarNote.PausedAfterCurrent, toolbarNoteOf(true, 0, true, null))
        assertEquals(ToolbarNote.Paused, toolbarNoteOf(true, 0, false, HeldReason.Wifi))
        assertEquals(ToolbarNote.WaitingFor("charging"), toolbarNoteOf(false, 0, false, HeldReason.Charging))
        assertEquals(ToolbarNote.None, toolbarNoteOf(false, 5, true, null))
    }

    @Test
    fun freshKeys() {
        assertEquals(emptySet(), freshKeysOf(null, setOf("a", "b")))
        assertEquals(setOf("c"), freshKeysOf(setOf("a", "b"), setOf("a", "b", "c")))
        assertEquals(emptySet(), freshKeysOf(setOf("a", "b"), setOf("a")))
    }
}

class CurrentRowTest {
    @Test
    fun sameKeyOrSameSongIsCurrent() {
        val row = track(1)
        assertTrue(isCurrentRow(row, "sp-sp1", track(1)))
        assertFalse(isCurrentRow(row, "sp-sp1", track(2)))
        assertFalse(isCurrentRow(row, "sp-sp1", null))
        // Lagu yang sama dari sumber lain (id dan tautan beda, judul + artis sama).
        val other = Track(TrackId("zz"), "Lagu 1", "Artis 1", "", null, null, "https://example.test/x", null)
        assertTrue(isCurrentRow(row, "sp-sp1", other))
    }
}

class LocalFolderLogicTest {
    private fun lt(bytes: Long) = LocalTrack("1", "t", "a", "", 10, bytes, 0)

    private fun state(
        status: LocalScanStatus,
        vararg bytes: Long,
    ) = LocalMediaState(status, bytes.map { lt(it) }, 0L)

    @Test
    fun summaryPrefersTracksThenStatus() {
        assertEquals(LocalSummary.Tracks(2, 300L, updating = false), localSummaryOf(state(LocalScanStatus.Ready, 100, 200)))
        assertEquals(LocalSummary.Tracks(1, 5L, updating = true), localSummaryOf(state(LocalScanStatus.Scanning, 5)))
        assertEquals(LocalSummary.NeedsPermission, localSummaryOf(state(LocalScanStatus.Denied)))
        assertEquals(LocalSummary.Unsupported, localSummaryOf(state(LocalScanStatus.Unsupported)))
        assertEquals(LocalSummary.Failed, localSummaryOf(state(LocalScanStatus.Error)))
        assertEquals(LocalSummary.Scanning, localSummaryOf(state(LocalScanStatus.Scanning)))
        assertEquals(LocalSummary.Scanning, localSummaryOf(state(LocalScanStatus.Idle)))
        assertEquals(LocalSummary.Default, localSummaryOf(state(LocalScanStatus.Ready)))
    }

    @Test
    fun errorWithOldTracksStillShowsTracksSummaryAndFailedBody() {
        val s = state(LocalScanStatus.Error, 7)
        assertTrue(localSummaryOf(s) is LocalSummary.Tracks)
        val b = localBodyOf(s)
        assertTrue(b.failed && b.list && !b.scanningEmpty)
    }

    @Test
    fun bodyBranches() {
        assertTrue(localBodyOf(state(LocalScanStatus.Denied)).permission)
        assertTrue(localBodyOf(state(LocalScanStatus.Unsupported)).unsupported)
        assertTrue(localBodyOf(state(LocalScanStatus.Scanning)).scanningEmpty)
        assertTrue(localBodyOf(state(LocalScanStatus.Idle)).scanningEmpty)
        assertTrue(localBodyOf(state(LocalScanStatus.Ready)).readyEmpty)
        assertFalse(localBodyOf(state(LocalScanStatus.Scanning, 1)).scanningEmpty)
    }

    @Test
    fun showMore() {
        assertNull(localMoreOf(50, 100))
        assertNull(localMoreOf(100, 100))
        assertEquals(LocalMore(100, 150), localMoreOf(250, 100))
        assertEquals(LocalMore(20, 20), localMoreOf(220, 200))
    }

    @Test
    fun rescanDisabledWithoutPermissionOrSupport() {
        assertFalse(localRescanEnabled(LocalScanStatus.Denied))
        assertFalse(localRescanEnabled(LocalScanStatus.Unsupported))
        assertTrue(localRescanEnabled(LocalScanStatus.Ready))
        assertTrue(localRescanEnabled(LocalScanStatus.Error))
    }
}
