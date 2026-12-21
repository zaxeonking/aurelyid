package com.musicverse.shared.data.storage

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.error.StorageError
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.result.getOrNull
import com.musicverse.shared.domain.download.DownloadQuality
import com.musicverse.shared.domain.download.DownloadSettings
import com.musicverse.shared.domain.download.FailedDownload
import com.musicverse.shared.domain.download.SavedDownloadQueue
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Menjaga kontrak `DownloadRepository` lewat implementasi memori (aturan sama dengan SQL). */
class InMemoryDownloadRepositoryTest {
    private fun track(n: String) = Track(TrackId("id-$n"), "T$n", "A", "Al", 100, null, "https://x.test/$n", "ISRC$n")

    @Test
    fun saveInvalidDownloadIsRejectedAndNothingWritten() =
        runTest {
            val repo = InMemoryDownloadRepository()
            val result = repo.saveDownload(download("a", fileName = "../a.mp3"))
            assertEquals(Outcome.Err(MvError.Storage(StorageError.Invalid)), result)
            assertTrue(repo.downloads().first().isEmpty())
        }

    @Test
    fun saveReplacesSameKeyAndKeepsOrder() =
        runTest {
            val repo = InMemoryDownloadRepository()
            repo.saveDownload(download("a"))
            repo.saveDownload(download("b"))
            repo.saveDownload(download("a", bytes = 7))
            val list = repo.downloads().first()
            assertEquals(listOf("a", "b"), list.map { it.key })
            assertEquals(7L, list[0].bytes)
            assertEquals(setOf("a", "b"), repo.downloadedKeys())
        }

    @Test
    fun removeReturnsExactlyWhatWasRemoved() =
        runTest {
            val repo = InMemoryDownloadRepository()
            repo.replaceDownloads(listOf(download("a"), download("b"), download("a", bytes = 2)))
            val removed = repo.removeDownloads(setOf("a", "zzz")).getOrNull()
            assertEquals(listOf("a", "a"), removed?.map { it.key })
            assertEquals(listOf("b"), repo.downloads().first().map { it.key })
            assertEquals(emptyList(), repo.removeDownloads(emptySet()).getOrNull())
        }

    @Test
    fun replaceDropsInvalidAndKeepsOrder() =
        runTest {
            val repo = InMemoryDownloadRepository()
            repo.saveDownload(download("old"))
            repo.replaceDownloads(listOf(download("b"), download("bad key"), download("a")))
            assertEquals(listOf("b", "a"), repo.downloads().first().map { it.key })
        }

    @Test
    fun addMissingIsIdempotent() =
        runTest {
            val repo = InMemoryDownloadRepository()
            val batch = listOf(download("a"), download("b"))
            assertEquals(2, repo.addMissingDownloads(batch).getOrNull())
            assertEquals(0, repo.addMissingDownloads(batch).getOrNull())
            assertEquals(2, repo.downloads().first().size)
        }

    @Test
    fun queueRoundTripsAndEmptyClears() =
        runTest {
            val repo = InMemoryDownloadRepository()
            assertEquals(SavedDownloadQueue(emptyList(), emptyList()), repo.loadQueue())
            val saved = SavedDownloadQueue(listOf(track("1"), track("2")), listOf(FailedDownload(track("3"), "Gagal")))
            repo.saveQueue(saved)
            assertEquals(saved, repo.loadQueue())
            repo.saveQueue(SavedDownloadQueue(emptyList(), emptyList()))
            assertEquals(SavedDownloadQueue(emptyList(), emptyList()), repo.loadQueue())
        }

    @Test
    fun settingsDefaultThenRoundTrip() =
        runTest {
            val repo = InMemoryDownloadRepository()
            assertEquals(DownloadSettings(), repo.settings())
            val custom = DownloadSettings(true, true, true, DownloadQuality.Low, true)
            repo.setSettings(custom)
            assertEquals(custom, repo.settings())
        }
}
