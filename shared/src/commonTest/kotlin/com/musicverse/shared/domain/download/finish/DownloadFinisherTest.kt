package com.musicverse.shared.domain.download.finish

import com.musicverse.shared.domain.download.MIN_VALID_DOWNLOAD_BYTES
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

private class FakeFiles(
    var container: AudioContainer? = AudioContainer("m4a", "audio/mp4"),
    var size: Long = 3_600_000L,
    var duration: Double? = 240.0,
) : AudioFilePort {
    val deleted = mutableListOf<String>()

    override suspend fun sniff(path: String) = container

    override suspend fun sizeOf(path: String) = size

    override suspend fun probeDurationSeconds(path: String) = duration

    override suspend fun deletePartFiles(path: String) {
        deleted += path
    }
}

private class FakeCovers(
    var ok: Boolean = true,
) : CoverPort {
    val saved = mutableListOf<Pair<String, String>>()

    override suspend fun save(
        url: String,
        path: String,
    ): Boolean {
        saved += url to path
        return ok
    }
}

private class FakeFinalizer(
    var outcome: FinalizeOutcome =
        FinalizeOutcome.Done(3_600_100L, tagged = true, exported = false, exportError = null),
) : AudioFinalizerPort {
    var last: FinalizeRequest? = null

    override suspend fun finalize(request: FinalizeRequest): FinalizeOutcome {
        last = request
        return outcome
    }
}

class DownloadFinisherTest {
    private val track =
        Track(
            id = TrackId("tt-1x"),
            title = "Judul",
            artistText = "Artis",
            album = "Album",
            durationSeconds = 240,
            coverUrl = "https://img.example/c.jpg",
            externalUrl = null,
            isrc = null,
        )

    private fun request(
        coverUrl: String? = track.coverUrl,
        exportMusic: Boolean = false,
        declared: Long = 3_600_000L,
        build: ((String, String?, Long) -> String)? = null,
    ) = FinishRequest(
        track = track,
        key = "tt-1x",
        expectedSeconds = 240,
        remoteSeconds = 240.0,
        declaredBytes = declared,
        coverUrl = coverUrl,
        exportMusic = exportMusic,
        buildMetaJson = build,
    )

    private fun make(
        files: FakeFiles = FakeFiles(),
        covers: FakeCovers = FakeCovers(),
        finalizer: FakeFinalizer = FakeFinalizer(),
    ) = Triple(DownloadFinisher(files, covers, finalizer), files, finalizer)

    @Test
    fun happyPathBuildsNamesAndRequest() =
        runTest {
            val covers = FakeCovers()
            val (finisher, _, finalizer) = make(covers = covers)
            val done =
                finisher.finish(request(build = { name, cover, bytes -> "$name|$cover|$bytes" }))
            assertEquals(
                FinishOutcome.Done(
                    fileName = "tt-1x.m4a",
                    coverFileName = "tt-1x.jpg",
                    bytes = 3_600_100L,
                    container = AudioContainer("m4a", "audio/mp4"),
                    tagged = true,
                    exported = false,
                    exportError = null,
                ),
                done,
            )
            val sent = finalizer.last!!
            assertEquals("download/tt-1x.part.mp3", sent.partPath)
            assertEquals("download/tt-1x.m4a", sent.finalPath)
            assertEquals("download/covers/tt-1x.jpg", sent.coverPath)
            assertEquals("download/meta/tt-1x.json", sent.metaPath)
            assertEquals("tt-1x.m4a|tt-1x.jpg|3600000", sent.metaJson)
            assertEquals("Judul", sent.tags.title)
            assertEquals("Artis", sent.tags.artist)
            assertEquals("Album", sent.tags.album)
            assertNull(sent.exportName)
            assertEquals(listOf("https://img.example/c.jpg" to "download/covers/tt-1x.jpg"), covers.saved)
        }

    @Test
    fun exportNameUsesArtistAndTitle() =
        runTest {
            val (finisher, _, finalizer) = make()
            finisher.finish(request(exportMusic = true))
            assertEquals("Artis - Judul.m4a", finalizer.last!!.exportName)
        }

    @Test
    fun htmlPageIsRejectedAndPartDeleted() =
        runTest {
            val (finisher, files, finalizer) = make(files = FakeFiles(container = null))
            assertEquals(FinishOutcome.NotAudio, finisher.finish(request()))
            assertEquals(listOf("download/tt-1x.part.mp3"), files.deleted)
            assertNull(finalizer.last)
        }

    @Test
    fun tooSmallFileIsRejectedAndPartDeleted() =
        runTest {
            val (finisher, files, finalizer) = make(files = FakeFiles(size = MIN_VALID_DOWNLOAD_BYTES - 1))
            val out = finisher.finish(request(declared = -1))
            val rejected = assertIs<FinishOutcome.Rejected>(out)
            assertEquals("The downloaded file is invalid (too small).", rejected.problem.reason)
            assertEquals(1, files.deleted.size)
            assertNull(finalizer.last)
        }

    @Test
    fun truncatedDownloadAsksToRetrySameSource() =
        runTest {
            val (finisher, _, _) = make(files = FakeFiles(size = 2_000_000L))
            val rejected = assertIs<FinishOutcome.Rejected>(finisher.finish(request(declared = 3_600_000L)))
            assertTrue(rejected.problem.retrySame)
        }

    @Test
    fun unreadableDurationFallsBackToExpected() =
        runTest {
            // Tanpa durasi terbaca: 3,6 MB / 240 dtk = 15.000 B/dtk, masih wajar.
            val (finisher, _, _) = make(files = FakeFiles(duration = null))
            assertIs<FinishOutcome.Done>(finisher.finish(request()))
        }

    @Test
    fun coverFailureOrUnsafeUrlMeansNoCover() =
        runTest {
            val failing = FakeCovers(ok = false)
            val (a, _, fa) = make(covers = failing)
            val done = assertIs<FinishOutcome.Done>(a.finish(request()))
            assertNull(done.coverFileName)
            assertNull(fa.last!!.coverPath)

            val covers = FakeCovers()
            val (b, _, fb) = make(covers = covers)
            val other = assertIs<FinishOutcome.Done>(b.finish(request(coverUrl = "file:///etc/passwd")))
            assertNull(other.coverFileName)
            assertTrue(covers.saved.isEmpty())
            assertNull(fb.last!!.coverPath)
        }

    @Test
    fun finalizerResultsAreMapped() =
        runTest {
            val (a, filesA, _) = make(finalizer = FakeFinalizer(FinalizeOutcome.NotAudio))
            assertEquals(FinishOutcome.NotAudio, a.finish(request()))
            assertEquals(1, filesA.deleted.size)

            val (b, filesB, _) = make(finalizer = FakeFinalizer(FinalizeOutcome.Failed("rename gagal")))
            assertEquals(FinishOutcome.Failed("rename gagal"), b.finish(request()))
            assertTrue(filesB.deleted.isEmpty()) // gagal selesai: .part dibiarkan
        }

    @Test
    fun zeroBytesFromFinalizerFallsBackToMeasuredSize() =
        runTest {
            val out = FinalizeOutcome.Done(0L, tagged = false, exported = false, exportError = null)
            val (finisher, _, _) = make(finalizer = FakeFinalizer(out))
            val done = assertIs<FinishOutcome.Done>(finisher.finish(request()))
            assertEquals(3_600_000L, done.bytes)
            assertEquals(false, done.tagged)
        }

    @Test
    fun invalidKeyFailsBeforeTouchingFiles() =
        runTest {
            val (finisher, files, _) = make()
            val bad = FinishRequest(track, "../x", 240, 240.0, 0, coverUrl = null, exportMusic = false)
            assertIs<FinishOutcome.Failed>(finisher.finish(bad))
            assertTrue(files.deleted.isEmpty())
        }
}
