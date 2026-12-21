package com.musicverse.shared.domain.download

import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Jalur tiap aksi ditelusuri tangan dari `downloads.ts` (`enqueue`, `pump`, `holdDownload`, ...). */
class DownloadQueueMachineTest {
    private fun sp(id: String) =
        Track(TrackId("x-$id"), "T$id", "A", "", null, null, "https://open.spotify.com/track/$id", null)

    private fun key(id: String) = "sp-$id"

    private class H(
        settings: DownloadSettings = DownloadSettings(),
    ) {
        val machine = DownloadQueueMachine()
        var s = QueueState(settings = settings)
        var now = 1_000_000L
        var fx: List<QueueEffect> = emptyList()
        var reply: QueueReply? = null
        val all = mutableListOf<QueueEffect>()

        fun send(e: QueueEvent): H {
            val t = machine.reduce(s, e, now)
            s = t.state
            fx = t.effects
            reply = t.reply
            all += t.effects
            return this
        }

        fun tick(ms: Long): H {
            now += ms
            return this
        }

        inline fun <reified T : QueueEffect> of(): List<T> = fx.filterIsInstance<T>()
    }

    private fun H.add(vararg ids: String): H {
        for (id in ids) send(QueueAction.Enqueue(sp(id)))
        return this
    }

    // ------------------------------------------------------------------ menambah

    @Test
    fun firstEnqueueStartsAtOnce() {
        val h = H().add("a")
        assertEquals(QueueReply.Enqueued(EnqueueResult.Queued), h.reply)
        assertEquals(key("a"), h.s.current?.key)
        assertTrue(h.s.queue.isEmpty())
        assertEquals(TransferStatus.Resolving, h.s.transfers[key("a")]?.status)
        assertEquals(listOf(key("a")), h.of<QueueEffect.StartJob>().map { it.job.key })
        assertEquals(1, h.of<QueueEffect.AskNotificationPermission>().size)
        val notify = h.of<QueueEffect.Notify>().single()
        assertEquals("Ta", notify.title)
        assertEquals("Downloading song", notify.text)
        assertTrue(notify.force)
        assertEquals(NotifyAction.Pause, notify.action)
        assertEquals(SavedDownloadQueue(listOf(sp("a")), emptyList()), h.of<QueueEffect.Persist>().single().saved)
    }

    @Test
    fun secondEnqueueWaitsBehindTheRunningOne() {
        val h = H().add("a", "b")
        assertEquals(listOf(key("b")), h.s.queue.map { it.key })
        assertTrue(h.of<QueueEffect.StartJob>().isEmpty())
        assertEquals(TransferStatus.Queued, h.s.transfers[key("b")]?.status)
        assertEquals(2, h.s.sessionTotal)
    }

    @Test
    fun enqueueResultsFollowDecideEnqueue() {
        val h = H().add("a")
        h.send(QueueAction.Enqueue(sp("a")))
        assertEquals(QueueReply.Enqueued(EnqueueResult.Busy), h.reply)
        h.send(QueueSystemEvent.DownloadedKeysChanged(setOf(key("z"))))
        h.send(QueueAction.Enqueue(sp("z")))
        assertEquals(QueueReply.Enqueued(EnqueueResult.Already), h.reply)
        h.send(QueueAction.Enqueue(sp("l").copy(externalUrl = "local:42")))
        assertEquals(QueueReply.Enqueued(EnqueueResult.Already), h.reply)
        assertEquals(1, h.s.sessionTotal)
        assertTrue(h.of<QueueEffect.AskNotificationPermission>().isEmpty())
    }

    @Test
    fun enqueueAllCountsAndStartsOnce() {
        val h = H()
        h.send(QueueSystemEvent.DownloadedKeysChanged(setOf(key("b"))))
        h.send(QueueAction.EnqueueAll(listOf(sp("a"), sp("b"), sp("a"), sp("c"))))
        assertEquals(QueueReply.Bulk(BulkEnqueueResult(queued = 2, already = 1, busy = 1)), h.reply)
        assertEquals(1, h.of<QueueEffect.StartJob>().size)
        assertEquals(listOf(key("c")), h.s.queue.map { it.key })
        assertEquals(2, h.s.sessionTotal)
    }

    // ------------------------------------------------------------------ progres

    @Test
    fun progressUpdatesTransferAndThrottlesNotifications() {
        val h = H().add("a")
        h.send(JobEvent.Progress(key("a"), 50, 200))
        val t = h.s.transfers.getValue(key("a"))
        assertEquals(TransferStatus.Downloading, t.status)
        assertEquals(25, t.percent)
        assertEquals(50L, t.bytes)
        assertEquals(200L, t.total)
        assertTrue(h.of<QueueEffect.Notify>().isEmpty()) // 0 md sejak notifikasi mulai: ditahan
        h.tick(NOTIFY_MIN_GAP_MS).send(JobEvent.Progress(key("a"), 100, 200))
        val n = h.of<QueueEffect.Notify>().single()
        assertEquals(50, n.percent)
        assertFalse(n.force)
        assertEquals("Downloading song", n.text)
    }

    @Test
    fun unknownTotalGivesNoPercentAndStaleKeysAreIgnored() {
        val h = H().add("a")
        h.send(JobEvent.Progress(key("a"), 50, 0))
        assertNull(h.s.transfers.getValue(key("a")).percent)
        assertNull(h.s.transfers.getValue(key("a")).total)
        val before = h.s
        h.send(JobEvent.Progress(key("zzz"), 1, 2))
        h.send(JobEvent.Succeeded(key("zzz")))
        assertEquals(before, h.s)
    }

    @Test
    fun downloadingEventKeepsForcedFlag() {
        val h = H().add("a", "b")
        h.send(QueueAction.Pause).send(JobEvent.Succeeded(key("a")))
        h.send(QueueAction.DownloadNow(key("b")))
        h.send(JobEvent.Downloading(key("b")))
        val t = h.s.transfers.getValue(key("b"))
        assertEquals(TransferStatus.Downloading, t.status)
        assertTrue(t.forced)
        assertNull(t.percent)
    }

    // ------------------------------------------------------------------ hasil lagu

    @Test
    fun successMovesOnAndClosesTheSession() {
        val h = H().add("a", "b")
        h.tick(1).send(JobEvent.Succeeded(key("a")))
        assertEquals(key("b"), h.s.current?.key)
        assertNull(h.s.transfers[key("a")])
        assertTrue(key("a") in h.s.downloadedKeys)
        assertEquals(sp("a"), h.of<QueueEffect.SaveLyrics>().single().track)
        assertEquals("Song 2 of 2", h.of<QueueEffect.Notify>().single().text)

        h.send(JobEvent.Succeeded(key("b")))
        assertNull(h.s.current)
        val done = h.of<QueueEffect.Notify>().single()
        assertEquals("Downloads finished", done.title)
        assertEquals("2 songs downloaded", done.text)
        assertTrue(done.done)
        assertEquals(0, h.s.sessionTotal)
        assertEquals(0, h.s.sessionDone)
        assertEquals(1, h.s.sessionEpoch)
        assertEquals(SavedDownloadQueue(emptyList(), emptyList()), h.of<QueueEffect.Persist>().single().saved)
    }

    @Test
    fun singleSuccessText() {
        val h = H().add("a").send(JobEvent.Succeeded(key("a")))
        assertEquals("1 song downloaded", h.of<QueueEffect.Notify>().single().text)
    }

    @Test
    fun failureKeepsGoingAndIsRememberedWithItsMessage() {
        val h = H().add("a", "b")
        h.send(JobEvent.Failed(key("a"), "boom"))
        assertEquals(key("b"), h.s.current?.key)
        val t = h.s.transfers.getValue(key("a"))
        assertEquals(TransferStatus.Error, t.status)
        assertEquals("boom", t.message)
        assertEquals(1, h.s.sessionFailed)
        h.send(JobEvent.Succeeded(key("b")))
        assertEquals("1 done, 1 failed. Open Downloads to see details.", h.of<QueueEffect.Notify>().single().text)
        assertEquals(
            SavedDownloadQueue(emptyList(), listOf(FailedDownload(sp("a"), "boom"))),
            h.s.saved(),
        )
    }

    @Test
    fun blankFailureMessageFallsBackToDefault() {
        val h = H().add("a").send(JobEvent.Failed(key("a"), "  "))
        assertEquals(DEFAULT_FAILURE_TEXT, h.s.transfers.getValue(key("a")).message)
    }

    @Test
    fun savedQueueListsRunningFirstThenWaiting() {
        val h = H().add("a", "b", "c")
        assertEquals(listOf(sp("a"), sp("b"), sp("c")), h.s.saved().queue)
        assertEquals(3, h.s.pendingCount)
    }

    // ------------------------------------------------------------------ jeda

    @Test
    fun pauseLetsTheRunningOneFinishThenStops() {
        val h = H().add("a", "b")
        h.send(QueueAction.Pause)
        assertTrue(h.s.paused)
        assertTrue(h.s.shouldInterrupt(key("a")))
        h.send(JobEvent.Succeeded(key("a")))
        assertNull(h.s.current)
        assertTrue(h.of<QueueEffect.StartJob>().isEmpty())
        val n = h.of<QueueEffect.Notify>().single()
        assertEquals("Downloads paused", n.title)
        assertEquals("1 song waiting. Open Downloads to resume.", n.text)
        assertEquals(NotifyAction.Resume, n.action)
        assertTrue(h.s.paused)
    }

    @Test
    fun pauseWithNothingWaitingIsIgnored() {
        val h = H().add("a").send(QueueAction.Pause)
        assertFalse(h.s.paused)
    }

    @Test
    fun resumeClearsPauseAndStarts() {
        val h = H().add("a", "b").send(QueueAction.Pause).send(JobEvent.Succeeded(key("a")))
        h.send(QueueAction.Resume)
        assertFalse(h.s.paused)
        assertEquals(key("b"), h.s.current?.key)
        assertEquals(listOf(key("b")), h.of<QueueEffect.StartJob>().map { it.job.key })
    }

    @Test
    fun forcedJobIsNeverInterrupted() {
        val h = H().add("a", "b").send(QueueAction.Pause).send(JobEvent.Succeeded(key("a")))
        h.send(QueueAction.DownloadNow(key("b")))
        assertTrue(h.s.paused)
        assertEquals(key("b"), h.s.current?.key)
        assertFalse(h.s.shouldInterrupt(key("b")))
    }

    @Test
    fun interruptedJobGoesBackToTheFrontNotToFailed() {
        val h = H().add("a", "b").send(QueueAction.Pause)
        h.send(JobEvent.Interrupted(key("a")))
        assertEquals(listOf(key("a"), key("b")), h.s.queue.map { it.key })
        assertEquals(TransferStatus.Queued, h.s.transfers.getValue(key("a")).status)
        assertEquals(0, h.s.sessionFailed)
        assertTrue(h.s.failed.isEmpty())
        assertEquals("Downloads paused", h.of<QueueEffect.Notify>().single().title)
    }

    // ------------------------------------------------------------------ tahan satu lagu

    @Test
    fun heldJobIsSkippedAndResumeHeldStartsIt() {
        val h = H().add("a", "b", "c")
        h.send(QueueAction.Hold(key("b")))
        assertEquals(QueueReply.Accepted(true), h.reply)
        assertTrue(h.s.queue.first { it.key == key("b") }.held)
        assertTrue(h.s.transfers.getValue(key("b")).held)
        h.send(JobEvent.Succeeded(key("a")))
        assertEquals(key("c"), h.s.current?.key)
        h.send(JobEvent.Succeeded(key("c")))
        // Tersisa hanya yang ditahan: sesi ditutup seperti legacy, lagunya tetap menunggu.
        assertNull(h.s.current)
        assertEquals(listOf(key("b")), h.s.queue.map { it.key })
        assertEquals("2 songs downloaded", h.of<QueueEffect.Notify>().single().text)

        h.send(QueueAction.ResumeHeld(key("b")))
        assertEquals(QueueReply.Accepted(true), h.reply)
        assertEquals(key("b"), h.s.current?.key)
        assertFalse(h.s.transfers.getValue(key("b")).held)
    }

    @Test
    fun holdOnRunningPreparingJobRequestsInterruption() {
        val h = H().add("a")
        h.send(QueueAction.Hold(key("a")))
        assertEquals(QueueReply.Accepted(true), h.reply)
        assertTrue(h.s.shouldInterrupt(key("a")))
        h.send(JobEvent.Interrupted(key("a")))
        val back = h.s.queue.single()
        assertEquals(key("a"), back.key)
        assertTrue(back.held)
        assertTrue(h.s.transfers.getValue(key("a")).held)
    }

    @Test
    fun holdWhileDownloadingStopsTheFileAndKeepsItHeldInTheQueue() {
        val h = H().add("a", "b").send(JobEvent.Downloading(key("a")))
        h.send(QueueAction.Hold(key("a")))
        assertEquals(QueueReply.Accepted(true), h.reply)
        assertTrue(h.s.shouldInterrupt(key("a")))
        assertTrue(h.s.shouldAbort(key("a")))
        // Hold dua kali tidak berlaku lagi.
        h.send(QueueAction.Hold(key("a")))
        assertEquals(QueueReply.Accepted(false), h.reply)
        h.send(JobEvent.Interrupted(key("a")))
        assertEquals(key("b"), h.s.current?.key)
        val held = h.s.queue.single()
        assertEquals(key("a"), held.key)
        assertTrue(held.held)
        assertEquals(TransferStatus.Queued, h.s.transfers.getValue(key("a")).status)
        assertEquals(0, h.s.sessionFailed)
    }

    @Test
    fun pauseAllDoesNotAbortTheFileInTheMiddle() {
        val h = H().add("a", "b").send(JobEvent.Downloading(key("a"))).send(QueueAction.Pause)
        assertTrue(h.s.shouldInterrupt(key("a")))
        assertFalse(h.s.shouldAbort(key("a")))
    }

    @Test
    fun cannotHoldUnknown() {
        val h = H().add("a")
        h.send(QueueAction.Hold("nope"))
        assertEquals(QueueReply.Accepted(false), h.reply)
        h.send(QueueAction.ResumeHeld("nope"))
        assertEquals(QueueReply.Accepted(false), h.reply)
        h.send(QueueAction.DownloadNow("nope"))
        assertEquals(QueueReply.Accepted(false), h.reply)
    }

    @Test
    fun downloadNowPicksTheForcedOneEvenWhilePaused() {
        val h = H().add("a", "b", "c").send(QueueAction.Pause).send(JobEvent.Succeeded(key("a")))
        h.send(QueueAction.DownloadNow(key("c")))
        assertEquals(QueueReply.Accepted(true), h.reply)
        assertEquals(key("c"), h.s.current?.key)
        assertTrue(h.s.transfers.getValue(key("c")).forced)
        assertEquals(listOf(key("b")), h.s.queue.map { it.key })
    }

    // ------------------------------------------------------------------ syarat Wi-Fi / cas

    @Test
    fun wifiOnlyOnCellularWaitsThenAutoStarts() {
        val h = H(DownloadSettings(wifiOnly = true))
        h.send(QueueSystemEvent.ConditionsRead(cellular = true, unplugged = false))
        h.add("a")
        assertNull(h.s.current)
        val n = h.of<QueueEffect.Notify>().single()
        assertEquals("Waiting for Wi-Fi", n.title)
        assertEquals("1 song waiting. Resumes automatically when connected to Wi-Fi.", n.text)
        assertTrue(n.waiting)
        assertEquals(listOf(QueueEffect.WatchConditions(true)), h.of<QueueEffect.WatchConditions>())

        h.send(QueueSystemEvent.ConditionsRead(cellular = false, unplugged = false))
        assertEquals(key("a"), h.s.current?.key)
        assertEquals(1, h.of<QueueEffect.StartJob>().size)
    }

    @Test
    fun downloadNowIgnoresUnmetConditions() {
        val h = H(DownloadSettings(wifiOnly = true, chargingOnly = true))
        h.send(QueueSystemEvent.ConditionsRead(cellular = true, unplugged = true))
        h.add("a")
        assertEquals("Waiting for Wi-Fi and charging", h.of<QueueEffect.Notify>().single().title)
        h.send(QueueAction.DownloadNow(key("a")))
        assertEquals(key("a"), h.s.current?.key)
    }

    @Test
    fun conditionsOnlyCountWhenTheirSwitchIsOn() {
        val h = H()
        h.send(QueueSystemEvent.ConditionsRead(cellular = true, unplugged = true))
        assertFalse(h.s.cellular)
        assertFalse(h.s.unplugged)
        assertNull(h.s.unmetCondition)
    }

    @Test
    fun turningTheSwitchOffClearsConditionAndStartsTheQueue() {
        val h = H(DownloadSettings(wifiOnly = true))
        h.send(QueueSystemEvent.ConditionsRead(cellular = true, unplugged = false)).add("a")
        h.send(QueueSystemEvent.SettingsChanged(DownloadSettings()))
        assertFalse(h.s.cellular)
        assertEquals(key("a"), h.s.current?.key)
        assertEquals(listOf(DownloadSettings()), h.of<QueueEffect.PersistSettings>().map { it.settings })
        assertEquals(listOf(QueueEffect.WatchConditions(false)), h.of<QueueEffect.WatchConditions>())
    }

    @Test
    fun watchStopsWhenNothingIsLeft() {
        val h = H(DownloadSettings(chargingOnly = true)).add("a")
        assertTrue(h.s.watching)
        h.send(JobEvent.Succeeded(key("a")))
        assertFalse(h.s.watching)
        assertEquals(listOf(QueueEffect.WatchConditions(false)), h.of<QueueEffect.WatchConditions>())
    }

    @Test
    fun settingsWithoutSwitchesNeverWatch() {
        val h = H().add("a")
        assertFalse(h.s.watching)
        assertTrue(h.all.none { it is QueueEffect.WatchConditions })
    }

    // ------------------------------------------------------------------ batal, buang, coba lagi

    @Test
    fun cancelRemovesQueuedAndShrinksTheSession() {
        val h = H().add("a", "b", "c")
        h.send(QueueAction.Cancel(key("b")))
        assertEquals(listOf(key("c")), h.s.queue.map { it.key })
        assertNull(h.s.transfers[key("b")])
        assertEquals(2, h.s.sessionTotal)
        assertEquals(listOf(sp("a"), sp("c")), h.of<QueueEffect.Persist>().single().saved.queue)
    }

    @Test
    fun cancelStopsTheRunningOneThenDropsItAndStartsTheNext() {
        val h = H().add("a", "b").send(JobEvent.Downloading(key("a")))
        h.send(QueueAction.Cancel(key("a")))
        // Berhenti diminta, baris langsung hilang dari layar.
        assertTrue(h.s.shouldAbort(key("a")))
        assertTrue(h.s.shouldInterrupt(key("a")))
        assertNull(h.s.transfers[key("a")])
        // Laporan kemajuan yang masih datang tidak memunculkannya lagi.
        h.send(JobEvent.Progress(key("a"), 10L, 100L))
        assertNull(h.s.transfers[key("a")])
        // Pembatalan kedua diabaikan.
        h.send(QueueAction.Cancel(key("a")))
        assertTrue(h.s.current?.cancelled == true)

        h.send(JobEvent.Interrupted(key("a")))
        assertEquals(key("b"), h.s.current?.key)
        assertTrue(h.s.queue.isEmpty())
        assertEquals(1, h.s.sessionTotal)
        assertEquals(0, h.s.sessionFailed)
        assertTrue(h.s.failed.isEmpty())
        assertEquals(listOf(key("a")), h.of<QueueEffect.DiscardPartial>().map { it.key })
        assertEquals(listOf(key("b")), h.of<QueueEffect.StartJob>().map { it.job.key })
    }

    @Test
    fun cancelledOneThatFailsOnTheWayOutIsNotAFailure() {
        val h = H().add("a").send(QueueAction.Cancel(key("a"))).send(JobEvent.Failed(key("a"), "x"))
        assertNull(h.s.current)
        assertTrue(h.s.failed.isEmpty())
        assertEquals(0, h.s.sessionFailed)
        assertTrue(h.s.transfers.isEmpty())
    }

    @Test
    fun cancelledOneThatStillFinishesIsKept() {
        val h = H().add("a").send(QueueAction.Cancel(key("a"))).send(JobEvent.Succeeded(key("a")))
        assertNull(h.s.current)
        assertTrue(key("a") in h.s.downloadedKeys)
        assertTrue(h.of<QueueEffect.DiscardPartial>().isEmpty())
    }

    @Test
    fun dismissErrorIgnoresTheRunningOne() {
        val h = H().add("a")
        val before = h.s
        h.send(QueueAction.DismissError(key("a")))
        assertEquals(before, h.s)
    }

    @Test
    fun cancellingTheLastWaitingOneDropsRestoredPause() {
        val h = H()
        h.send(QueueSystemEvent.Restore(RestoredDownloadQueue(listOf(DownloadJob(sp("a"), key("a"))), emptyList())))
        assertTrue(h.s.paused)
        h.send(QueueAction.Cancel(key("a")))
        assertFalse(h.s.paused)
        assertEquals(0, h.s.restored)
    }

    @Test
    fun dismissErrorForgetsTheFailure() {
        val h = H().add("a").send(JobEvent.Failed(key("a"), "x"))
        h.send(QueueAction.DismissError(key("a")))
        assertTrue(h.s.failed.isEmpty())
        assertNull(h.s.transfers[key("a")])
        assertEquals(SavedDownloadQueue(emptyList(), emptyList()), h.of<QueueEffect.Persist>().single().saved)
    }

    @Test
    fun retryInTheSameSessionTakesTheFailureBack() {
        val h = H().add("a", "b").send(JobEvent.Failed(key("a"), "x"))
        assertEquals(1, h.s.sessionFailed)
        h.send(QueueAction.Retry(key("a")))
        assertEquals(QueueReply.Accepted(true), h.reply)
        assertEquals(0, h.s.sessionFailed)
        assertEquals(3, h.s.sessionTotal)
        assertEquals(listOf(key("a")), h.s.queue.map { it.key })
        assertTrue(h.s.failed.isEmpty())
        assertEquals(TransferStatus.Queued, h.s.transfers.getValue(key("a")).status)
    }

    @Test
    fun retryAfterTheSessionEndedLeavesCountersAndStartsWhenIdle() {
        val h = H().add("a").send(JobEvent.Failed(key("a"), "x"))
        assertEquals(1, h.s.sessionEpoch)
        h.send(QueueAction.Retry(key("a")))
        assertEquals(0, h.s.sessionFailed)
        assertEquals(1, h.s.sessionTotal)
        assertEquals(key("a"), h.s.current?.key)
        assertEquals(1, h.of<QueueEffect.StartJob>().size)
    }

    @Test
    fun retryUnknownIsRejected() {
        val h = H().send(QueueAction.Retry("nope"))
        assertEquals(QueueReply.Accepted(false), h.reply)
    }

    @Test
    fun retryAllCountsWhatWentBackToTheQueue() {
        val h = H().add("a", "b", "c").send(JobEvent.Failed(key("a"), "x")).send(JobEvent.Failed(key("b"), "y"))
        assertEquals(2, h.s.failed.size)
        h.send(QueueAction.RetryAllFailed)
        assertEquals(QueueReply.RetriedAll(2), h.reply)
        assertTrue(h.s.failed.isEmpty())
        assertEquals(listOf(key("a"), key("b")), h.s.queue.map { it.key })
    }

    @Test
    fun retryOfSomethingDownloadedMeanwhileIsRejected() {
        val h = H().add("a").send(JobEvent.Failed(key("a"), "x"))
        h.send(QueueSystemEvent.DownloadedKeysChanged(setOf(key("a"))))
        h.send(QueueAction.Retry(key("a")))
        assertEquals(QueueReply.Accepted(false), h.reply)
        assertTrue(h.s.queue.isEmpty())
    }

    // ------------------------------------------------------------------ pemulihan

    @Test
    fun restoreQueuesPausedAndKeepsFailedMessages() {
        val restored =
            RestoredDownloadQueue(
                jobs = listOf(DownloadJob(sp("a"), key("a")), DownloadJob(sp("b"), key("b"))),
                failed = listOf(FailedDownload(sp("f"), "msg")),
            )
        val h = H().send(QueueSystemEvent.Restore(restored))
        assertTrue(h.s.paused)
        assertEquals(2, h.s.restored)
        assertEquals(2, h.s.sessionTotal)
        assertTrue(h.of<QueueEffect.StartJob>().isEmpty())
        assertEquals("msg", h.s.transfers.getValue(key("f")).message)
        assertEquals(TransferStatus.Queued, h.s.transfers.getValue(key("a")).status)
        assertEquals(
            SavedDownloadQueue(listOf(sp("a"), sp("b")), listOf(FailedDownload(sp("f"), "msg"))),
            h.of<QueueEffect.Persist>().single().saved,
        )
        h.send(QueueAction.Resume)
        assertEquals(key("a"), h.s.current?.key)
        assertEquals(0, h.s.restored)
    }

    @Test
    fun restoreSkipsWhatIsAlreadyKnown() {
        val h = H().add("a")
        h.send(QueueSystemEvent.DownloadedKeysChanged(setOf(key("d"))))
        val restored =
            RestoredDownloadQueue(
                jobs = listOf("a", "d", "n").map { DownloadJob(sp(it), key(it)) },
                failed = emptyList(),
            )
        h.send(QueueSystemEvent.Restore(restored))
        assertEquals(listOf(key("n")), h.s.queue.map { it.key })
        assertEquals(1, h.s.restored)
    }

    @Test
    fun restoreWithNothingKeepsStateUnpaused() {
        val h = H().send(QueueSystemEvent.Restore(RestoredDownloadQueue(emptyList(), emptyList())))
        assertFalse(h.s.paused)
        assertTrue(h.fx.isEmpty())
    }

    // ------------------------------------------------------------------ lain-lain

    @Test
    fun persistOnlyWhenTheSavedContentChanges() {
        val h = H().add("a", "b")
        h.send(QueueAction.Pause)
        assertTrue(h.of<QueueEffect.Persist>().isEmpty())
        h.send(JobEvent.Succeeded(key("a")))
        assertEquals(listOf(sp("b")), h.of<QueueEffect.Persist>().single().saved.queue)
    }

    @Test
    fun downloadedKeysChangeDoesNotRunTheQueue() {
        val h = H().add("a", "b").send(QueueAction.Pause).send(JobEvent.Succeeded(key("a")))
        h.send(QueueSystemEvent.DownloadedKeysChanged(emptySet()))
        assertNull(h.s.current)
        assertNotNull(h.s.queue.singleOrNull())
    }
}
