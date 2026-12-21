package com.musicverse.shared.domain.download.index

import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.data.stored.buildDownloadMetaJson
import com.musicverse.shared.data.storage.InMemoryDownloadRepository
import com.musicverse.shared.data.storage.download
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest

class DownloadIndexSyncTest {
    private class FakeFiles(
        var listing: Map<String, Long?>?,
        val metas: MutableMap<String, String> = HashMap(),
        var writeOk: Boolean = true,
    ) : DownloadFilesPort {
        override suspend fun listAudioFiles() = listing

        override suspend fun readMeta(key: String) = metas[key]

        override suspend fun writeMeta(
            key: String,
            json: String,
        ): Boolean {
            if (writeOk) metas[key] = json
            return writeOk
        }
    }

    private val clock =
        object : Clock {
            override fun nowMs() = 1_800_000_000_000L
        }

    @Test
    fun unreadableFolderLeavesRepositoryUntouched() =
        runTest {
            val repo = InMemoryDownloadRepository().apply { saveDownload(download("sp-a")) }
            val report = DownloadIndexSync(repo, FakeFiles(null), clock).reconcile()
            assertFalse(report.folderRead)
            assertEquals(1, repo.downloads().first().size)
        }

    @Test
    fun dropsMissingAndRecoversUnindexedAndWritesOnce() =
        runTest {
            val repo =
                InMemoryDownloadRepository().apply {
                    saveDownload(download("sp-a"))
                    saveDownload(download("sp-gone"))
                }
            val saved = download("sp-new", title = "Dari jurnal")
            val files =
                FakeFiles(
                    listing = mapOf("sp-a.mp3" to 3_000_000L, "sp-new.mp3" to 4_000_000L),
                    metas = mutableMapOf("sp-new" to buildDownloadMetaJson(saved)),
                )
            val report = DownloadIndexSync(repo, files, clock).reconcile()
            assertEquals(ReconcileReport(true, kept = 1, dropped = 1, recovered = 1, written = true), report)
            val items = repo.downloads().first()
            assertEquals(listOf("sp-a", "sp-new"), items.map { it.key })
            assertEquals("Dari jurnal", items[1].track.title)
            assertEquals(4_000_000L, items[1].bytes)
        }

    @Test
    fun corruptMetaFallsBackToPlaceholder() =
        runTest {
            val repo = InMemoryDownloadRepository()
            val files = FakeFiles(mapOf("sp-x.mp3" to 3_000_000L), mutableMapOf("sp-x" to "{bukan json"))
            DownloadIndexSync(repo, files, clock).reconcile()
            assertEquals(RECOVERED_DOWNLOAD_TITLE, repo.downloads().first().single().track.title)
        }

    @Test
    fun metaForOtherKeyIsIgnored() =
        runTest {
            val repo = InMemoryDownloadRepository()
            val otherMeta = buildDownloadMetaJson(download("sp-y"))
            val files = FakeFiles(mapOf("sp-x.mp3" to 3_000_000L), mutableMapOf("sp-x" to otherMeta))
            DownloadIndexSync(repo, files, clock).reconcile()
            assertEquals(RECOVERED_DOWNLOAD_TITLE, repo.downloads().first().single().track.title)
        }

    @Test
    fun alreadyConsistentIndexIsNotRewritten() =
        runTest {
            val repo = InMemoryDownloadRepository().apply { saveDownload(download("sp-a")) }
            val report = DownloadIndexSync(repo, FakeFiles(mapOf("sp-a.mp3" to 3_000_000L)), clock).reconcile()
            assertFalse(report.written)
            assertEquals(0, report.recovered)
        }

    @Test
    fun backfillWritesOnlyMissingOrInvalidJournals() =
        runTest {
            val repo =
                InMemoryDownloadRepository().apply {
                    saveDownload(download("sp-a"))
                    saveDownload(download("sp-b"))
                    saveDownload(download("sp-c"))
                }
            val files =
                FakeFiles(
                    listing = emptyMap(),
                    metas = mutableMapOf("sp-a" to buildDownloadMetaJson(download("sp-a")), "sp-b" to "rusak"),
                )
            val written = DownloadIndexSync(repo, files, clock).backfillMeta()
            assertEquals(2, written) // sp-b (rusak) dan sp-c (tak ada)
            assertTrue("sp-c" in files.metas)
            assertEquals(buildDownloadMetaJson(download("sp-b")), files.metas["sp-b"])
        }

    @Test
    fun backfillCountsOnlySuccessfulWrites() =
        runTest {
            val repo = InMemoryDownloadRepository().apply { saveDownload(download("sp-a")) }
            val files = FakeFiles(emptyMap(), writeOk = false)
            assertEquals(0, DownloadIndexSync(repo, files, clock).backfillMeta())
        }
}
