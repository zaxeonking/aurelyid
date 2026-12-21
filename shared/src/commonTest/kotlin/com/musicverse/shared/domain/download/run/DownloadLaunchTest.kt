package com.musicverse.shared.domain.download.run

import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.data.storage.InMemoryDownloadRepository
import com.musicverse.shared.data.storage.download
import com.musicverse.shared.domain.download.SavedDownloadQueue
import com.musicverse.shared.domain.download.index.DownloadFilesPort
import com.musicverse.shared.domain.download.index.DownloadIndexSync
import com.musicverse.shared.domain.repository.DownloadRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest

class DownloadLaunchTest {
    private class RecordingRepo(
        private val events: MutableList<String>,
        private val inner: DownloadRepository,
    ) : DownloadRepository by inner {
        override suspend fun loadQueue(): SavedDownloadQueue {
            events += "start"
            return inner.loadQueue()
        }
    }

    private class RecordingFiles(
        private val events: MutableList<String>,
        private val listing: Map<String, Long?>? = emptyMap(),
    ) : DownloadFilesPort {
        override suspend fun listAudioFiles(): Map<String, Long?>? {
            events += "reconcile"
            return listing
        }

        override suspend fun readMeta(key: String): String? = null

        override suspend fun writeMeta(
            key: String,
            json: String,
        ): Boolean = true
    }

    private fun TestScope.launch(
        events: MutableList<String>,
        legacy: suspend () -> Boolean = {
            events += "legacy"
            true
        },
        downloads: suspend () -> Boolean = {
            events += "downloads"
            true
        },
        files: DownloadFilesPort = RecordingFiles(events),
        store: InMemoryDownloadRepository = InMemoryDownloadRepository(),
    ): DownloadLaunch {
        val repo = RecordingRepo(events, store)
        val clock =
            object : Clock {
                override fun nowMs(): Long = 1_700_000_000_000L
            }
        val controller =
            DownloadQueueController(
                repository = repo,
                executor = { _, _, _, _, _ -> JobResult.Interrupted },
                conditions = { DownloadConditions(cellular = false, unplugged = false) },
                notifier = { },
                permission = { },
                lyrics = NoDownloadLyrics,
                clock = clock,
                scope = backgroundScope,
            )
        return DownloadLaunch(legacy, downloads, DownloadIndexSync(repo, files, clock), controller)
    }

    @Test
    fun stepsRunInTheAgreedOrder() =
        runTest {
            val events = ArrayList<String>()
            val report = launch(events).run()
            assertEquals(listOf("legacy", "downloads", "reconcile", "start"), events)
            assertTrue(report.legacyImportOk)
            assertTrue(report.downloadImportOk)
            assertNotNull(report.reconcile)
            assertTrue(report.controllerStarted)
        }

    @Test
    fun aFailingStepDoesNotStopTheOthers() =
        runTest {
            val events = ArrayList<String>()
            val report =
                launch(
                    events,
                    legacy = { error("impor rusak") },
                    downloads = { false },
                ).run()
            assertEquals(listOf("reconcile", "start"), events)
            assertFalse(report.legacyImportOk)
            assertFalse(report.downloadImportOk)
            assertNotNull(report.reconcile)
            assertTrue(report.controllerStarted)
        }

    @Test
    fun unreadableFolderStillStartsTheController() =
        runTest {
            val events = ArrayList<String>()
            val report = launch(events, files = RecordingFiles(events, listing = null)).run()
            assertEquals(false, report.reconcile?.folderRead)
            assertTrue(report.controllerStarted)
        }

    @Test
    fun backfillSwallowsFailures() =
        runTest {
            val events = ArrayList<String>()
            val failing =
                object : DownloadFilesPort {
                    override suspend fun listAudioFiles(): Map<String, Long?>? = emptyMap()

                    override suspend fun readMeta(key: String): String? = error("boom")

                    override suspend fun writeMeta(
                        key: String,
                        json: String,
                    ): Boolean = false
                }
            val store = InMemoryDownloadRepository()
            store.saveDownload(download("k1"))
            assertEquals(0, launch(events, files = failing, store = store).backfillInBackground())
        }
}
