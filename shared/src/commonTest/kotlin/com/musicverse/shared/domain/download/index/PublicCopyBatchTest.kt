package com.musicverse.shared.domain.download.index

import com.musicverse.shared.data.storage.download
import com.musicverse.shared.domain.download.finish.PublicCopyPort
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

class PublicCopyBatchTest {
    private class Recorder(
        val failFor: Set<String> = emptySet(),
    ) : PublicCopyPort {
        val calls = ArrayList<Triple<String, String, String>>()

        override suspend fun copy(
            path: String,
            displayName: String,
            mime: String,
        ): String? {
            calls += Triple(path, displayName, mime)
            return if (path in failFor) "gagal $path" else null
        }
    }

    @Test
    fun copiesEachItemWithDisplayNameAndMime() =
        runTest {
            val items = listOf(download("sp-a", fileName = "sp-a.m4a"), download("sp-b", fileName = "sp-b.mp3"))
            val rec = Recorder()
            val summary = copyDownloadsToPublicFolder(items, { true }, rec)
            assertEquals(2, summary.copied)
            assertEquals(
                listOf(
                    Triple("download/sp-a.m4a", "Artis - Judul sp-a.m4a", "audio/mp4"),
                    Triple("download/sp-b.mp3", "Artis - Judul sp-b.mp3", "audio/mpeg"),
                ),
                rec.calls,
            )
        }

    @Test
    fun oneFailureDoesNotStopTheRest() =
        runTest {
            val items = listOf(download("sp-a"), download("sp-b"), download("sp-c"))
            val summary = copyDownloadsToPublicFolder(items, { true }, Recorder(failFor = setOf("download/sp-b.mp3")))
            assertEquals(2, summary.copied)
            assertEquals(1, summary.failed)
            assertEquals("gagal download/sp-b.mp3", summary.firstError)
            assertEquals(false, summary.interrupted)
        }

    @Test
    fun stopsWhenSwitchTurnedOffMidway() =
        runTest {
            val items = listOf(download("sp-a"), download("sp-b"), download("sp-c"))
            var checks = 0
            val rec = Recorder()
            val summary = copyDownloadsToPublicFolder(items, { ++checks <= 1 }, rec)
            assertEquals(1, rec.calls.size)
            assertTrue(summary.interrupted)
            assertEquals(1, summary.copied)
        }

    @Test
    fun emptyListIsNoOp() =
        runTest {
            val summary = copyDownloadsToPublicFolder(emptyList(), { true }, Recorder())
            assertEquals(0, summary.copied)
            assertNull(summary.firstError)
        }
}
