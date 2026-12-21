@file:Suppress("ktlint:standard:max-line-length")

package com.musicverse.shared.data.source

import com.musicverse.shared.data.storage.InMemoryDownloadRepository
import com.musicverse.shared.domain.download.Download
import com.musicverse.shared.domain.download.LocalTrack
import com.musicverse.shared.domain.download.MIN_VALID_DOWNLOAD_BYTES
import com.musicverse.shared.domain.download.downloadKeyOf
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DeviceStoredAudioTest {
    private class FakeFiles(
        var state: StoredFileState = StoredFileState.Present("file:///data/download/a.mp3", 3_000_000L),
        var localUri: String? = "content://media/external/audio/media/42",
    ) : DeviceFiles {
        val asked = mutableListOf<String>()

        override suspend fun downloadedAudio(fileName: String): StoredFileState {
            asked += fileName
            return state
        }

        override fun localAudioUri(id: String): String? = localUri
    }

    private val track =
        Track(TrackId("t1"), "Lagu", "Artis", "Album", 200, null, "https://open.spotify.com/track/abc123", null)
    private val key = downloadKeyOf(track)

    private fun downloadOf(bytes: Long = 3_000_000L) =
        Download(
            key = key,
            track = track.copy(id = TrackId(key), durationSeconds = 200),
            fileName = "$key.mp3",
            coverFileName = null,
            bytes = bytes,
            savedAt = 1L,
            tagged = true,
        )

    private suspend fun repo(vararg items: Download): InMemoryDownloadRepository =
        InMemoryDownloadRepository().also { r -> items.forEach { r.saveDownload(it) } }

    private fun stored(
        repo: InMemoryDownloadRepository,
        files: FakeFiles,
        local: Map<String, LocalTrack> = emptyMap(),
        discarded: MutableList<Download> = mutableListOf(),
    ) = DeviceStoredAudio(repo, files, { local[it] }, { discarded += it })

    private fun localTrack(id: String) = LocalTrack(id, "L", "A", "", 100, 5_000_000L, 1L)

    private fun localSong(id: String) = track.copy(externalUrl = "local:$id")

    @Test
    fun noDownloadMeansNull() =
        runTest {
            val files = FakeFiles()
            assertNull(stored(repo(), files).downloaded(track))
            assertTrue(files.asked.isEmpty())
        }

    @Test
    fun healthyDownloadPlaysFromFileWithoutSource() =
        runTest {
            val files = FakeFiles()
            val audio = assertNotNull(stored(repo(downloadOf()), files).downloaded(track))
            assertEquals("file:///data/download/a.mp3", audio.streamUrl)
            assertNull(audio.source)
            assertNull(audio.handoff)
            assertFalse(audio.manualPick)
            assertEquals(listOf("$key.mp3"), files.asked)
        }

    @Test
    fun missingFileDropsTheIndexEntryOnly() =
        runTest {
            val repo = repo(downloadOf())
            val discarded = mutableListOf<Download>()
            val files = FakeFiles(state = StoredFileState.Missing)

            assertNull(stored(repo, files, discarded = discarded).downloaded(track))

            assertTrue(repo.downloads().first().isEmpty())
            assertTrue(discarded.isEmpty())
        }

    @Test
    fun transientFailureKeepsEverything() =
        runTest {
            val repo = repo(downloadOf())
            val discarded = mutableListOf<Download>()
            val files = FakeFiles(state = StoredFileState.Unavailable)

            assertNull(stored(repo, files, discarded = discarded).downloaded(track))

            assertEquals(1, repo.downloads().first().size)
            assertTrue(discarded.isEmpty())
        }

    @Test
    fun tinyFileIsRemovedFromIndexAndFilesAreDiscarded() =
        runTest {
            val repo = repo(downloadOf())
            val discarded = mutableListOf<Download>()
            val files = FakeFiles(state = StoredFileState.Present("file:///x", MIN_VALID_DOWNLOAD_BYTES - 1))

            assertNull(stored(repo, files, discarded = discarded).downloaded(track))

            assertTrue(repo.downloads().first().isEmpty())
            assertEquals(listOf(key), discarded.map { it.key })
        }

    @Test
    fun fileTooSmallForTheRequestedDurationIsCorrupt() =
        runTest {
            val repo = repo(downloadOf())
            // 200 dtk x 5000 B/dtk = 1.000.000 B minimum; 500 KB jelas cuplikan.
            val files = FakeFiles(state = StoredFileState.Present("file:///x", 500_000L))
            assertNull(stored(repo, files).downloaded(track))
            assertTrue(repo.downloads().first().isEmpty())
        }

    @Test
    fun expectedDurationFallsBackToTheStoredOne() =
        runTest {
            val repo = repo(downloadOf())
            val files = FakeFiles(state = StoredFileState.Present("file:///x", 500_000L))
            // Lagu diminta tanpa durasi: pakai 200 dtk milik unduhan -> tetap dinilai cuplikan.
            assertNull(stored(repo, files).downloaded(track.copy(durationSeconds = null)))
        }

    @Test
    fun localTrackResolvesToItsUriWhenFound() =
        runTest {
            val files = FakeFiles()
            val s = stored(repo(), files, local = mapOf("42" to localTrack("42")))
            val audio = assertNotNull(s.local(localSong("42")))
            assertEquals("content://media/external/audio/media/42", audio.streamUrl)
            assertNull(audio.source)
        }

    @Test
    fun localTrackMissingOrNotLocalIsNull() =
        runTest {
            val s = stored(repo(), FakeFiles(), local = mapOf("42" to localTrack("42")))
            assertNull(s.local(localSong("99")))
            assertNull(s.local(track))
            assertNull(stored(repo(), FakeFiles(localUri = null), local = mapOf("42" to localTrack("42"))).local(localSong("42")))
        }
}
