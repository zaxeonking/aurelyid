package com.musicverse.shared.domain.download.run

import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.data.storage.InMemoryDownloadRepository
import com.musicverse.shared.data.storage.download
import com.musicverse.shared.domain.download.DEFAULT_FAILURE_TEXT
import com.musicverse.shared.domain.download.DownloadJob
import com.musicverse.shared.domain.download.DownloadSettings
import com.musicverse.shared.domain.download.EnqueueResult
import com.musicverse.shared.domain.download.FailedDownload
import com.musicverse.shared.domain.download.JobEvent
import com.musicverse.shared.domain.download.QueueAction
import com.musicverse.shared.domain.download.QueueEffect
import com.musicverse.shared.domain.download.QueueReply
import com.musicverse.shared.domain.download.SavedDownloadQueue
import com.musicverse.shared.domain.download.TransferStatus
import com.musicverse.shared.domain.download.downloadKeyOf
import com.musicverse.shared.domain.track.Track
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

class DownloadQueueControllerTest {
    private class Call(
        val job: DownloadJob,
        val settings: DownloadSettings,
        val shouldInterrupt: () -> Boolean,
        val shouldAbort: () -> Boolean,
        val report: (JobEvent) -> Unit,
    ) {
        val result = CompletableDeferred<JobResult>()
    }

    private class FakeExecutor : DownloadJobExecutor {
        val calls = ArrayList<Call>()
        var crash: Exception? = null

        override suspend fun run(
            job: DownloadJob,
            settings: DownloadSettings,
            shouldInterrupt: () -> Boolean,
            shouldAbort: () -> Boolean,
            report: (JobEvent) -> Unit,
        ): JobResult {
            crash?.let { throw it }
            val call = Call(job, settings, shouldInterrupt, shouldAbort, report)
            calls += call
            return call.result.await()
        }
    }

    private class Rig(
        val repo: InMemoryDownloadRepository,
        val executor: FakeExecutor,
        val controller: DownloadQueueController,
    ) {
        val notes = ArrayList<QueueEffect.Notify>()
        val lyrics = ArrayList<String>()
        var permissionAsks = 0
        var cellular = false
        var unplugged = false
        val copied = ArrayList<String>()
        val discarded = ArrayList<String>()
    }

    private fun TestScope.rig(
        repo: InMemoryDownloadRepository = InMemoryDownloadRepository(),
        withCopy: Boolean = false,
    ): Rig {
        val executor = FakeExecutor()
        lateinit var holder: Rig
        val clock =
            object : Clock {
                override fun nowMs(): Long = 1_700_000_000_000L + testScheduler.currentTime
            }
        val controller =
            DownloadQueueController(
                repository = repo,
                executor = executor,
                conditions = { DownloadConditions(holder.cellular, holder.unplugged) },
                notifier = { holder.notes += it },
                permission = { holder.permissionAsks++ },
                lyrics = { _, key -> holder.lyrics += key },
                clock = clock,
                scope = backgroundScope,
                discardPartial = { holder.discarded += it },
                publicCopy =
                    if (withCopy) {
                        com.musicverse.shared.domain.download.finish.PublicCopyPort { _, name, _ ->
                            holder.copied += name
                            null
                        }
                    } else {
                        null
                    },
            )
        holder = Rig(repo, executor, controller)
        return holder
    }

    private fun track(title: String): Track = sampleTrack(title = title)

    private fun key(title: String): String = downloadKeyOf(track(title))

    @Test
    fun startRestoresSavedQueuePaused() =
        runTest {
            val repo = InMemoryDownloadRepository()
            repo.saveQueue(
                SavedDownloadQueue(
                    queue = listOf(track("A"), track("B")),
                    failed = listOf(FailedDownload(track("C"), "Gagal dulu.")),
                ),
            )
            val rig = rig(repo)
            rig.controller.start()
            runCurrent()
            val s = rig.controller.state.value
            assertEquals(listOf(key("A"), key("B")), s.queue.map { it.key })
            assertTrue(s.paused)
            assertEquals(2, s.restored)
            assertEquals("Gagal dulu.", s.transfers[key("C")]?.message)
            assertTrue(rig.executor.calls.isEmpty())
            assertFalse(s.isActive)
        }

    @Test
    fun startIsIdempotent() =
        runTest {
            val repo = InMemoryDownloadRepository()
            repo.saveQueue(SavedDownloadQueue(listOf(track("A")), emptyList()))
            val rig = rig(repo)
            rig.controller.start()
            rig.controller.start()
            runCurrent()
            assertEquals(1, rig.controller.state.value.queue.size)
        }

    @Test
    fun startSkipsAlreadyDownloadedAndAppliesSettings() =
        runTest {
            val repo = InMemoryDownloadRepository()
            repo.saveDownload(download(key("A")))
            repo.setSettings(DownloadSettings(exportMusic = true))
            repo.saveQueue(SavedDownloadQueue(listOf(track("A"), track("B")), emptyList()))
            val rig = rig(repo)
            rig.controller.start()
            runCurrent()
            val s = rig.controller.state.value
            assertEquals(listOf(key("B")), s.queue.map { it.key })
            assertTrue(s.settings.exportMusic)
            assertTrue(key("A") in s.downloadedKeys)
        }

    @Test
    fun enqueueStartsJobNotifiesAndAsksPermissionOnce() =
        runTest {
            val rig = rig()
            rig.controller.start()
            val reply = rig.controller.dispatch(QueueAction.Enqueue(track("A")))
            runCurrent()
            assertEquals(QueueReply.Enqueued(EnqueueResult.Queued), reply)
            assertEquals(key("A"), rig.executor.calls.single().job.key)
            assertEquals(key("A"), rig.controller.state.value.current?.key)
            assertTrue(rig.notes.isNotEmpty())
            rig.controller.dispatch(QueueAction.Enqueue(track("B")))
            runCurrent()
            assertEquals(1, rig.permissionAsks)
            // Satu lagu berjalan sekaligus.
            assertEquals(1, rig.executor.calls.size)
            assertEquals(listOf(key("B")), rig.controller.state.value.queue.map { it.key })
        }

    @Test
    fun finishedJobRunsNextThenClosesSessionAndClearsPersistedQueue() =
        runTest {
            val rig = rig()
            rig.controller.start()
            rig.controller.dispatch(QueueAction.EnqueueAll(listOf(track("A"), track("B"))))
            runCurrent()
            val first = rig.executor.calls[0]
            first.result.complete(JobResult.Done(download(key("A"))))
            runCurrent()
            assertEquals(2, rig.executor.calls.size)
            assertEquals(key("B"), rig.executor.calls[1].job.key)
            rig.executor.calls[1].result.complete(JobResult.Done(download(key("B"))))
            runCurrent()
            val s = rig.controller.state.value
            assertNull(s.current)
            assertTrue(s.queue.isEmpty())
            assertEquals(setOf(key("A"), key("B")), s.downloadedKeys)
            assertEquals(listOf(key("A"), key("B")), rig.lyrics)
            val last = rig.notes.last()
            assertEquals("Downloads finished", last.title)
            assertTrue(last.done)
            assertEquals(SavedDownloadQueue(emptyList(), emptyList()), rig.repo.loadQueue())
            assertFalse(s.isActive)
        }

    @Test
    fun failedJobIsKeptWithMessageAndPersisted() =
        runTest {
            val rig = rig()
            rig.controller.start()
            rig.controller.dispatch(QueueAction.Enqueue(track("A")))
            runCurrent()
            rig.executor.calls.single().result.complete(JobResult.Failed("Sinyal jelek."))
            runCurrent()
            val s = rig.controller.state.value
            assertEquals(TransferStatus.Error, s.transfers[key("A")]?.status)
            assertEquals("Sinyal jelek.", s.transfers[key("A")]?.message)
            val saved = rig.repo.loadQueue()
            assertEquals("Sinyal jelek.", saved.failed.single().message)
            assertTrue(saved.queue.isEmpty())
        }

    @Test
    fun retryRequeuesFailedJobAndRunsIt() =
        runTest {
            val rig = rig()
            rig.controller.start()
            rig.controller.dispatch(QueueAction.Enqueue(track("A")))
            runCurrent()
            rig.executor.calls[0].result.complete(JobResult.Failed("gagal"))
            runCurrent()
            val reply = rig.controller.dispatch(QueueAction.Retry(key("A")))
            runCurrent()
            assertEquals(QueueReply.Accepted(true), reply)
            assertEquals(2, rig.executor.calls.size)
        }

    @Test
    fun executorCrashBecomesGenericFailure() =
        runTest {
            val rig = rig()
            rig.executor.crash = IllegalStateException("rahasia?")
            rig.controller.start()
            rig.controller.dispatch(QueueAction.Enqueue(track("A")))
            runCurrent()
            assertEquals(DEFAULT_FAILURE_TEXT, rig.controller.state.value.transfers[key("A")]?.message)
        }

    @Test
    fun pauseInterruptsRunningJobBackToFrontWithoutStartingNext() =
        runTest {
            val rig = rig()
            rig.controller.start()
            rig.controller.dispatch(QueueAction.EnqueueAll(listOf(track("A"), track("B"))))
            runCurrent()
            val call = rig.executor.calls.single()
            assertFalse(call.shouldInterrupt())
            rig.controller.dispatch(QueueAction.Pause)
            runCurrent()
            assertTrue(call.shouldInterrupt())
            call.result.complete(JobResult.Interrupted)
            runCurrent()
            val s = rig.controller.state.value
            assertNull(s.current)
            assertEquals(listOf(key("A"), key("B")), s.queue.map { it.key })
            assertTrue(s.paused)
            assertEquals(1, rig.executor.calls.size)
            assertFalse(s.isActive)
            val note = rig.notes.last()
            assertEquals("Downloads paused", note.title)
        }

    @Test
    fun cancelRunningJobAbortsItDiscardsPartAndStartsNext() =
        runTest {
            val rig = rig()
            rig.controller.start()
            rig.controller.dispatch(QueueAction.EnqueueAll(listOf(track("A"), track("B"))))
            runCurrent()
            val call = rig.executor.calls.single()
            assertFalse(call.shouldAbort())
            rig.controller.dispatch(QueueAction.Cancel(key("A")))
            runCurrent()
            assertTrue(call.shouldAbort())
            call.result.complete(JobResult.Interrupted)
            runCurrent()
            assertEquals(listOf(key("A")), rig.discarded)
            val s = rig.controller.state.value
            assertEquals(key("B"), s.current?.key)
            assertNull(s.transfers[key("A")])
            assertEquals(2, rig.executor.calls.size)
        }

    @Test
    fun holdRunningJobAbortsItAndKeepsPart() =
        runTest {
            val rig = rig()
            rig.controller.start()
            rig.controller.dispatch(QueueAction.Enqueue(track("A")))
            runCurrent()
            val call = rig.executor.calls.single()
            rig.controller.dispatch(QueueAction.Hold(key("A")))
            runCurrent()
            assertTrue(call.shouldAbort())
            call.result.complete(JobResult.Interrupted)
            runCurrent()
            assertTrue(rig.discarded.isEmpty())
            val s = rig.controller.state.value
            assertNull(s.current)
            assertTrue(s.queue.single().held)
        }

    @Test
    fun resumeAfterPauseRunsAgain() =
        runTest {
            val rig = rig()
            rig.controller.start()
            rig.controller.dispatch(QueueAction.EnqueueAll(listOf(track("A"), track("B"))))
            runCurrent()
            rig.controller.dispatch(QueueAction.Pause)
            rig.executor.calls[0].result.complete(JobResult.Interrupted)
            runCurrent()
            rig.controller.dispatch(QueueAction.Resume)
            runCurrent()
            assertEquals(2, rig.executor.calls.size)
            assertEquals(key("A"), rig.executor.calls[1].job.key)
        }

    @Test
    fun progressReportsFlowIntoState() =
        runTest {
            val rig = rig()
            rig.controller.start()
            rig.controller.dispatch(QueueAction.Enqueue(track("A")))
            runCurrent()
            rig.executor.calls.single().report(JobEvent.Progress(key("A"), 500L, 1_000L))
            runCurrent()
            val t = rig.controller.state.value.transfers[key("A")]
            assertEquals(50, t?.percent)
            assertEquals(TransferStatus.Downloading, t?.status)
        }

    @Test
    fun wifiOnlyOnCellularDoesNotStartThenStartsWhenWifiReturns() =
        runTest {
            val rig = rig()
            rig.cellular = true
            rig.controller.start()
            rig.controller.updateSettings(DownloadSettings(wifiOnly = true))
            runCurrent()
            rig.controller.dispatch(QueueAction.Enqueue(track("A")))
            runCurrent()
            assertTrue(rig.executor.calls.isEmpty())
            assertTrue(rig.controller.state.value.isActive)
            assertTrue(rig.notes.last().waiting)
            assertEquals("Waiting for Wi-Fi", rig.notes.last().title)
            rig.cellular = false
            advanceTimeBy(4_100)
            runCurrent()
            assertEquals(key("A"), rig.executor.calls.single().job.key)
        }

    @Test
    fun downloadNowOverridesUnmetConditions() =
        runTest {
            val rig = rig()
            rig.cellular = true
            rig.controller.start()
            rig.controller.updateSettings(DownloadSettings(wifiOnly = true))
            runCurrent()
            rig.controller.dispatch(QueueAction.Enqueue(track("A")))
            runCurrent()
            val reply = rig.controller.dispatch(QueueAction.DownloadNow(key("A")))
            runCurrent()
            assertEquals(QueueReply.Accepted(true), reply)
            assertEquals(1, rig.executor.calls.size)
            assertTrue(rig.executor.calls.single().job.forced)
            assertFalse(rig.executor.calls.single().shouldInterrupt())
        }

    @Test
    fun settingsArePersistedAndReachRunningJobs() =
        runTest {
            val rig = rig()
            rig.controller.start()
            rig.controller.updateSettings(DownloadSettings(exportMusic = true))
            runCurrent()
            assertTrue(rig.repo.settings().exportMusic)
            rig.controller.dispatch(QueueAction.Enqueue(track("A")))
            runCurrent()
            assertTrue(rig.executor.calls.single().settings.exportMusic)
        }

    @Test
    fun enablingExportCopiesExistingDownloadsOnce() =
        runTest {
            val repo = InMemoryDownloadRepository()
            repo.saveDownload(download("k1"))
            repo.saveDownload(download("k2"))
            val rig = rig(repo, withCopy = true)
            rig.controller.start()
            runCurrent()
            rig.controller.updateSettings(DownloadSettings(exportMusic = true))
            runCurrent()
            assertEquals(2, rig.copied.size)
            rig.controller.updateSettings(DownloadSettings(exportMusic = true, quality = DownloadSettings().quality))
            runCurrent()
            assertEquals(2, rig.copied.size)
        }

    @Test
    fun activityFlowTracksRunningAndIdle() =
        runTest {
            val rig = rig()
            val seen = ArrayList<Boolean>()
            backgroundScope.launch { rig.controller.activity.toList(seen) }
            rig.controller.start()
            runCurrent()
            rig.controller.dispatch(QueueAction.Enqueue(track("A")))
            runCurrent()
            rig.executor.calls.single().result.complete(JobResult.Done(download(key("A"))))
            runCurrent()
            assertEquals(listOf(false, true, false), seen)
        }

    @Test
    fun refreshDownloadedKeysFollowsRepository() =
        runTest {
            val repo = InMemoryDownloadRepository()
            val rig = rig(repo)
            rig.controller.start()
            runCurrent()
            repo.saveDownload(download(key("A")))
            rig.controller.refreshDownloadedKeys()
            runCurrent()
            assertTrue(key("A") in rig.controller.state.value.downloadedKeys)
            val reply = rig.controller.dispatch(QueueAction.Enqueue(track("A")))
            assertEquals(QueueReply.Enqueued(EnqueueResult.Already), reply)
        }

    @Test
    fun enqueueAfterRemovalAndRefreshQueuesAgain() =
        runTest {
            val repo = InMemoryDownloadRepository()
            repo.saveDownload(download(key("A")))
            val rig = rig(repo)
            rig.controller.start()
            runCurrent()
            assertEquals(
                QueueReply.Enqueued(EnqueueResult.Already),
                rig.controller.dispatch(QueueAction.Enqueue(track("A"))),
            )
            // Pengguna menghapus unduhan: repositori berubah, lalu antrean disegarkan (seperti penghapus di aplikasi).
            repo.removeDownloads(setOf(key("A")))
            rig.controller.refreshDownloadedKeys()
            runCurrent()
            assertTrue(key("A") !in rig.controller.state.value.downloadedKeys)
            assertEquals(
                QueueReply.Enqueued(EnqueueResult.Queued),
                rig.controller.dispatch(QueueAction.Enqueue(track("A"))),
            )
        }

    @Test
    fun removalWithoutRefreshKeepsAnsweringAlready() =
        runTest {
            val repo = InMemoryDownloadRepository()
            repo.saveDownload(download(key("A")))
            val rig = rig(repo)
            rig.controller.start()
            runCurrent()
            repo.removeDownloads(setOf(key("A")))
            runCurrent()
            // Mendokumentasikan akar bug: tanpa refreshDownloadedKeys, antrean masih mengira lagunya ada.
            assertEquals(
                QueueReply.Enqueued(EnqueueResult.Already),
                rig.controller.dispatch(QueueAction.Enqueue(track("A"))),
            )
        }
}
