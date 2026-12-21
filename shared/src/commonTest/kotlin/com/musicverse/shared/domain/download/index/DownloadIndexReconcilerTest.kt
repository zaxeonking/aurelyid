package com.musicverse.shared.domain.download.index

import com.musicverse.shared.data.storage.download
import com.musicverse.shared.domain.download.Download
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

class DownloadIndexReconcilerTest {
    private val big = 3_000_000L
    private val now = 1_800_000_000_000L
    private val noMeta: suspend (String) -> Download? = { null }

    @Test
    fun unreadableFolderKeepsEverything() =
        runTest {
            val loaded = listOf(download("sp-a"), download("sp-b"))
            val r = reconcileDownloadIndex(loaded, null, noMeta, now)
            assertEquals(loaded, r.items)
            assertFalse(r.changed)
        }

    @Test
    fun matchingFilesWithSameSizeChangeNothing() =
        runTest {
            val loaded = listOf(download("sp-a", bytes = big))
            val r = reconcileDownloadIndex(loaded, mapOf("sp-a.mp3" to big), noMeta, now)
            assertFalse(r.changed)
            assertEquals(0, r.recovered)
        }

    @Test
    fun sizeFromFolderReplacesStoredBytes() =
        runTest {
            val r = reconcileDownloadIndex(listOf(download("sp-a", bytes = 1)), mapOf("sp-a.mp3" to big), noMeta, now)
            assertEquals(big, r.items.single().bytes)
            assertTrue(r.changed)
        }

    @Test
    fun missingFileDropsEntryButUnknownSizeKeepsIt() =
        runTest {
            val loaded = listOf(download("sp-a"), download("sp-b"))
            val r = reconcileDownloadIndex(loaded, mapOf("sp-b.mp3" to null), noMeta, now)
            assertEquals(listOf("sp-b"), r.items.map { it.key })
            assertEquals(loaded[1], r.items.single()) // ukuran tak diketahui: entri tak berubah
            assertTrue(r.changed)
        }

    @Test
    fun tinyFileDropsEntry() =
        runTest {
            val r = reconcileDownloadIndex(listOf(download("sp-a")), mapOf("sp-a.mp3" to 1_000L), noMeta, now)
            assertEquals(emptyList(), r.items)
            assertTrue(r.changed)
        }

    @Test
    fun entryFollowsFileWithOtherExtensionFirstMatchWins() =
        runTest {
            val loaded = listOf(download("sp-a", fileName = "sp-a.mp3"))
            val files = mapOf("sp-a.flac" to big, "sp-a.m4a" to big + 5)
            val r = reconcileDownloadIndex(loaded, files, noMeta, now)
            val item = r.items.single()
            assertEquals("sp-a.m4a", item.fileName) // m4a mendahului flac pada daftar ekstensi
            assertEquals(big + 5, item.bytes)
            assertEquals(0, r.recovered) // kunci dikenal: berkas lain dengan kunci sama tidak dipulihkan
        }

    @Test
    fun droppedEntryKeyStaysKnownSoItsStrayTinyFileIsNotRecovered() =
        runTest {
            val files = mapOf("sp-a.mp3" to 10L, "sp-a.wav" to big)
            val r = reconcileDownloadIndex(listOf(download("sp-a")), files, noMeta, now)
            // sp-a.mp3 ada tetapi kecil: entri dibuang TANPA mencari ekstensi lain; kuncinya tetap dikenal
            assertEquals(0, r.recovered)
        }

    @Test
    fun unindexedFileIsRecoveredFromMetaWithRealFileNameAndSize() =
        runTest {
            val meta = download("sp-z", title = "Dari meta", fileName = "sp-z.mp3", bytes = 5)
            val readMeta: suspend (String) -> Download? = { if (it == "sp-z") meta else null }
            val r = reconcileDownloadIndex(emptyList(), mapOf("sp-z.m4a" to big), readMeta, now)
            val item = r.items.single()
            assertEquals("Dari meta", item.track.title)
            assertEquals("sp-z.m4a", item.fileName)
            assertEquals(big, item.bytes)
            assertEquals(1, r.recovered)
        }

    @Test
    fun unindexedFileWithoutMetaBecomesPlaceholder() =
        runTest {
            val r = reconcileDownloadIndex(emptyList(), mapOf("sp-xyz.mp3" to big, "tt-1a.mp3" to null), noMeta, now)
            val sp = r.items.first { it.key == "sp-xyz" }
            assertEquals(RECOVERED_DOWNLOAD_TITLE, sp.track.title)
            assertEquals("https://open.spotify.com/track/xyz", sp.track.externalUrl)
            assertEquals(now, sp.savedAt)
            assertEquals(big, sp.bytes)
            assertFalse(sp.tagged)
            val tt = r.items.first { it.key == "tt-1a" }
            assertNull(tt.track.externalUrl)
            assertEquals(0L, tt.bytes)
        }

    @Test
    fun tinyOrNonAudioFilesAreNotRecovered() =
        runTest {
            val files = mapOf("sp-a.mp3" to 10L, "sp-b.part.mp3" to big, "notes.txt" to big, "sp-c.jpg" to big)
            val r = reconcileDownloadIndex(emptyList(), files, noMeta, now)
            // "sp-b.part.mp3": nama dasar "sp-b.part" mengandung titik -> bukan nama audio polos
            assertEquals(emptyList(), r.items)
            assertFalse(r.changed)
        }

    @Test
    fun twoFilesSameKeyRecoverOnlyTheFirstByName() =
        runTest {
            val r = reconcileDownloadIndex(emptyList(), mapOf("sp-a.m4a" to big, "sp-a.mp3" to big), noMeta, now)
            assertEquals(listOf("sp-a.m4a"), r.items.map { it.fileName })
            assertEquals(1, r.recovered)
        }

    @Test
    fun recoveredItemsComeAfterSurvivors() =
        runTest {
            val loaded = listOf(download("sp-b"), download("sp-a"))
            val files = mapOf("sp-a.mp3" to big, "sp-b.mp3" to big, "sp-0.mp3" to big)
            val r = reconcileDownloadIndex(loaded, files, noMeta, now)
            assertEquals(listOf("sp-b", "sp-a", "sp-0"), r.items.map { it.key })
        }
}
