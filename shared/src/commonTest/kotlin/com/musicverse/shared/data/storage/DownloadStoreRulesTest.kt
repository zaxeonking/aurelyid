package com.musicverse.shared.data.storage

import com.musicverse.shared.domain.track.TrackId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DownloadStoreRulesTest {
    @Test
    fun storableNeedsValidKeyFileNameCoverAndMatchingTrackId() {
        assertTrue(isStorableDownload(download("sp-abc")))
        assertTrue(isStorableDownload(download("sp-abc", coverFileName = null)))
        assertFalse(isStorableDownload(download("sp abc")))
        assertFalse(isStorableDownload(download("")))
        assertFalse(isStorableDownload(download("a", fileName = "../a.mp3")))
        assertFalse(isStorableDownload(download("a", fileName = "a.exe")))
        assertFalse(isStorableDownload(download("a", fileName = "A.MP3")))
        assertFalse(isStorableDownload(download("a", coverFileName = "../a.jpg")))
        assertFalse(isStorableDownload(download("a", coverFileName = "a.png")))
    }

    @Test
    fun storableRejectsTrackIdThatDiffersFromKey() {
        val d = download("a")
        assertFalse(isStorableDownload(d.copy(track = d.track.copy(id = TrackId("b")))))
    }

    @Test
    fun fileNameNeedNotStartWithTheKey() {
        // Legacy: ekstensi/nama berkas bisa berubah setelah penyelesaian; hanya bentuk nama yang diperiksa.
        assertTrue(isStorableDownload(download("a", fileName = "lain.m4a")))
    }

    @Test
    fun upsertAppendsNewKey() {
        val list = listOf(download("a"), download("b"))
        assertEquals(listOf("a", "b", "c"), upsertDownload(list, download("c")).map { it.key })
    }

    @Test
    fun upsertReplacesInPlaceAndDropsLaterDuplicates() {
        val list = listOf(download("a"), download("b", bytes = 1), download("c"), download("b", bytes = 2))
        val out = upsertDownload(list, download("b", bytes = 9))
        assertEquals(listOf("a", "b", "c"), out.map { it.key })
        assertEquals(9L, out[1].bytes)
    }

    @Test
    fun mergeAddsOnlyMissingStorableFirstWins() {
        val existing = listOf(download("a"), download("b"))
        val incoming =
            listOf(
                download("a", bytes = 5),
                download("c", bytes = 1),
                download("c", bytes = 2),
                download("bad key"),
                download("d"),
            )
        val merge = mergeMissingDownloads(existing, incoming)
        assertEquals(2, merge.added)
        assertEquals(listOf("a", "b", "c", "d"), merge.list.map { it.key })
        assertEquals(3_000_000L, merge.list[0].bytes)
        assertEquals(1L, merge.list[2].bytes)
    }

    @Test
    fun mergeKeepsDuplicateKeysAlreadyStored() {
        val existing = listOf(download("a", bytes = 1), download("a", bytes = 2))
        val merge = mergeMissingDownloads(existing, listOf(download("a"), download("z")))
        assertEquals(1, merge.added)
        assertEquals(listOf("a", "a", "z"), merge.list.map { it.key })
    }
}
