package com.musicverse.shared.data.storage

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.error.StorageError
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.result.getOrNull
import com.musicverse.shared.data.stored.DOWNLOAD_SETTINGS_KEY
import com.musicverse.shared.domain.download.Download
import com.musicverse.shared.domain.download.DownloadQuality
import com.musicverse.shared.domain.download.DownloadSettings
import com.musicverse.shared.domain.download.SavedDownloadQueue
import com.musicverse.shared.domain.download.downloadKeyOf
import com.musicverse.shared.domain.repository.DownloadRepository
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** Fixture SINTETIS: bentuk `downloads:v1`, `download-queue:v1`, `download-settings:v1` (pembaca Fase 8/16.1). */
class LegacyDownloadImporterTest {
    private val dupKey = downloadKeyOf("Dup", "D", "")

    private val settingsJson = """{"wifiOnly":true,"downloadQuality":"low"}"""

    private val indexJson =
        """{"version":1,"items":[""" +
            """{"key":"sp-a","title":"Satu","artists":"A","album":"Al","duration":"3:20","cover":"","url":"",""" +
            """"fileName":"sp-a.mp3","coverFileName":"sp-a.jpg","bytes":3000000,""" +
            """"savedAt":1700000000000,"tagged":true},""" +
            """{"key":"tt-x","title":"Dua","artists":"B","fileName":"tt-x.m4a","bytes":2000000},""" +
            """{"key":"$dupKey","title":"Dup","artists":"D","fileName":"$dupKey.mp3","bytes":1000000},""" +
            """{"key":"bad/key","fileName":"x.mp3"}]}"""

    private val queueJson =
        """{"version":1,"queue":[""" +
            """{"id":"q1","title":"Antre","artists":"C","album":"","duration":"","cover":"","url":""},""" +
            """{"id":"q2","title":"Dup","artists":"D","url":""}],""" +
            """"failed":[{"track":{"id":"f1","title":"Gagal","artists":"E","url":""},"message":"Sinyal"}]}"""

    private suspend fun fullStore(): InMemoryKeyValueStore {
        val store = InMemoryKeyValueStore()
        store.set(DOWNLOAD_SETTINGS_KEY, settingsJson)
        store.set(LegacyKeys.DOWNLOADS, indexJson)
        store.set(LegacyKeys.DOWNLOAD_QUEUE, queueJson)
        return store
    }

    @Test
    fun nothingToImportLeavesNoMarker() =
        runTest {
            val store = InMemoryKeyValueStore()
            val result = importLegacyDownloadData(store, InMemoryDownloadRepository())
            assertEquals(Outcome.Ok(LegacyDownloadImport.NothingToImport), result)
            assertNull(store.get(DOWNLOAD_IMPORT_MARKER_KEY))
        }

    @Test
    fun importsSettingsIndexAndRestoredQueue() =
        runTest {
            val store = fullStore()
            val repo = InMemoryDownloadRepository()
            val result = importLegacyDownloadData(store, repo)

            assertEquals(Outcome.Ok(LegacyDownloadImport.Imported(3, 1, 1, true)), result)
            assertEquals(DownloadSettings(wifiOnly = true, quality = DownloadQuality.Low), repo.settings())
            assertEquals(listOf("sp-a", "tt-x", dupKey), repo.downloads().first().map { it.key })

            val queue = repo.loadQueue()
            // "Dup" sudah diunduh, jadi dibuang dari antrean oleh restoreDownloadQueue.
            assertEquals(listOf("q1"), queue.queue.map { it.id.value })
            assertEquals(listOf("Gagal"), queue.failed.map { it.track.title })
            assertEquals(listOf("Sinyal"), queue.failed.map { it.message })
            assertNotNull(store.get(DOWNLOAD_IMPORT_MARKER_KEY))
            assertNotNull(store.get(LegacyKeys.DOWNLOADS)) // kunci mentah tidak dihapus
        }

    @Test
    fun secondRunDoesNothing() =
        runTest {
            val store = fullStore()
            val repo = InMemoryDownloadRepository()
            importLegacyDownloadData(store, repo)
            repo.removeDownloads(setOf("sp-a"))

            val again = importLegacyDownloadData(store, repo)
            assertEquals(Outcome.Ok(LegacyDownloadImport.AlreadyImported), again)
            assertEquals(listOf("tt-x", dupKey), repo.downloads().first().map { it.key })
        }

    @Test
    fun unparsableTextReadsAsEmptyAndStillMarks() =
        runTest {
            val store = InMemoryKeyValueStore()
            store.set(DOWNLOAD_SETTINGS_KEY, "bukan json")
            store.set(LegacyKeys.DOWNLOADS, "{")
            store.set(LegacyKeys.DOWNLOAD_QUEUE, "")
            val repo = InMemoryDownloadRepository()

            val result = importLegacyDownloadData(store, repo)
            assertEquals(Outcome.Ok(LegacyDownloadImport.Imported(0, 0, 0, true)), result)
            assertEquals(DownloadSettings(), repo.settings())
            assertNotNull(store.get(DOWNLOAD_IMPORT_MARKER_KEY))
        }

    @Test
    fun onlySettingsPresent() =
        runTest {
            val store = InMemoryKeyValueStore()
            store.set(DOWNLOAD_SETTINGS_KEY, settingsJson)
            val repo = InMemoryDownloadRepository()
            val result = importLegacyDownloadData(store, repo)
            assertEquals(Outcome.Ok(LegacyDownloadImport.Imported(0, 0, 0, true)), result)
            assertEquals(DownloadQuality.Low, repo.settings().quality)
        }

    @Test
    fun storedQueueIsNotOverwritten() =
        runTest {
            val store = fullStore()
            val repo = InMemoryDownloadRepository()
            val ada = Track(TrackId("e"), "Ada", "A", "", null, null, null, null)
            val existing = SavedDownloadQueue(listOf(ada), emptyList())
            repo.saveQueue(existing)

            val result = importLegacyDownloadData(store, repo)
            assertEquals(Outcome.Ok(LegacyDownloadImport.Imported(3, 0, 0, true)), result)
            assertEquals(existing, repo.loadQueue())
        }

    @Test
    fun failedWriteLeavesNoMarkerAndRetryCompletes() =
        runTest {
            val store = fullStore()
            val failing = FailingIndexRepository()
            val first = importLegacyDownloadData(store, failing)
            assertEquals(Outcome.Err(MvError.Storage(StorageError.Limit)), first)
            assertNull(store.get(DOWNLOAD_IMPORT_MARKER_KEY))

            val repo = InMemoryDownloadRepository()
            val retry = importLegacyDownloadData(store, repo)
            assertEquals(3, (retry.getOrNull() as LegacyDownloadImport.Imported).downloads)
            assertNotNull(store.get(DOWNLOAD_IMPORT_MARKER_KEY))
        }

    /** Gagal saat menambah indeks; selebihnya memori. */
    private class FailingIndexRepository(
        private val inner: DownloadRepository = InMemoryDownloadRepository(),
    ) : DownloadRepository by inner {
        override suspend fun addMissingDownloads(downloads: List<Download>): AppResult<Int> =
            Outcome.Err(MvError.Storage(StorageError.Limit))
    }
}
