package com.musicverse.shared.domain.download.transfer

import com.musicverse.shared.core.network.AssumeOnline
import com.musicverse.shared.core.network.NetworkStatus
import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.domain.player.proxy.Behavior
import com.musicverse.shared.domain.player.proxy.FakeUpstream
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest

/** Berkas sementara di memori. [failWrites] = tulis gagal; [onWrite] dipanggil sesudah tiap tulis. */
class MemoryPartFile(
    initial: ByteArray = ByteArray(0),
    var total: Long = -1L,
    private val failWrites: Boolean = false,
    private val onWrite: () -> Unit = {},
) : PartFile {
    private var data = initial
    var opened = 0
        private set
    var closedCount = 0
        private set

    fun content(): ByteArray = data

    override suspend fun length(): Long = data.size.toLong()

    override suspend fun truncate(): Long {
        data = ByteArray(0)
        return 0L
    }

    override suspend fun openAppend(): PartSink {
        opened++
        return object : PartSink {
            override suspend fun write(
                buffer: ByteArray,
                count: Int,
            ) {
                if (failWrites) throw PartFileException("disk penuh")
                data += buffer.copyOf(count)
                onWrite()
            }

            override suspend fun close() {
                closedCount++
            }
        }
    }

    override suspend fun readTotal(): Long = total

    override suspend fun writeTotal(total: Long) {
        this.total = total
    }

    override suspend fun clearTotal() {
        total = -1L
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class RangeDownloaderTest {
    private val chunk = RangeTuning.RANGE_CHUNK
    private val small = ByteArray(300_000) { ((it * 31 + 7) % 251).toByte() }
    private val big = ByteArray((2 * chunk + 12_345).toInt()) { ((it * 17 + 3) % 253).toByte() }

    private fun TestScope.clock() =
        object : Clock {
            override fun nowMs(): Long = testScheduler.currentTime
        }

    private fun TestScope.downloader(
        up: FakeUpstream,
        part: PartFile,
        net: NetworkStatus = AssumeOnline,
    ) = RangeDownloader(up, part, net, clock())

    @Test
    fun freshDownloadInOneChunk() =
        runTest {
            val up = FakeUpstream(small)
            val part = MemoryPartFile()
            val result = downloader(up, part).download()
            assertEquals(RangeDownloadResult.Done(300_000, 300_000, resumed = false), result)
            assertContentEquals(small, part.content())
            assertEquals(-1L, part.total)
            assertEquals(listOf(0L to chunk - 1), up.calls)
            assertEquals(part.opened, part.closedCount)
        }

    @Test
    fun largeFileIsFetchedInRangeChunks() =
        runTest {
            val up = FakeUpstream(big)
            val part = MemoryPartFile()
            val result = downloader(up, part).download()
            assertEquals(RangeDownloadResult.Done(big.size.toLong(), big.size.toLong(), resumed = false), result)
            assertContentEquals(big, part.content())
            // Setelah potongan pertama total diketahui, potongan terakhir dipotong di total - 1.
            assertEquals(
                listOf(0L to chunk - 1, chunk to 2 * chunk - 1, 2 * chunk to big.size - 1L),
                up.calls,
            )
        }

    @Test
    fun resumesFromPartWhenTotalMatches() =
        runTest {
            val up = FakeUpstream(small)
            val part = MemoryPartFile(small.copyOf(100_000), total = 300_000L)
            val result = downloader(up, part).download()
            assertEquals(RangeDownloadResult.Done(300_000, 300_000, resumed = true), result)
            assertContentEquals(small, part.content())
            assertEquals(listOf(100_000L to 299_999L), up.calls)
        }

    @Test
    fun partWithoutTotalNoteStartsOver() =
        runTest {
            val up = FakeUpstream(small)
            val part = MemoryPartFile(ByteArray(50_000) { 9 })
            val result = downloader(up, part).download()
            assertEquals(RangeDownloadResult.Done(300_000, 300_000, resumed = false), result)
            assertContentEquals(small, part.content())
            assertEquals(0L, up.calls.first().first)
        }

    @Test
    fun partLargerThanNoteStartsOver() =
        runTest {
            val up = FakeUpstream(small)
            val part = MemoryPartFile(ByteArray(400_000) { 9 }, total = 300_000L)
            val result = downloader(up, part).download()
            assertEquals(RangeDownloadResult.Done(300_000, 300_000, resumed = false), result)
            assertContentEquals(small, part.content())
        }

    @Test
    fun alreadyCompletePartMakesNoRequest() =
        runTest {
            val up = FakeUpstream(small)
            val part = MemoryPartFile(small.copyOf(), total = 300_000L)
            val result = downloader(up, part).download()
            assertEquals(RangeDownloadResult.Done(300_000, 300_000, resumed = true), result)
            assertTrue(up.calls.isEmpty())
        }

    @Test
    fun dropMidwayResumesFromLastByte() =
        runTest {
            val up =
                FakeUpstream(small) { i, _, _ -> if (i == 0) Behavior.Ok(cutAfter = 50_000) else Behavior.Ok() }
            val part = MemoryPartFile()
            val result = downloader(up, part).download()
            assertEquals(RangeDownloadResult.Done(300_000, 300_000, resumed = false), result)
            assertContentEquals(small, part.content())
            assertEquals(listOf(0L to chunk - 1, 50_000L to 299_999L), up.calls)
        }

    @Test
    fun throttledThenOk() =
        runTest {
            val statuses = listOf(429, 503)
            val up =
                FakeUpstream(small) { i, _, _ -> statuses.getOrNull(i)?.let { Behavior.Status(it) } ?: Behavior.Ok() }
            val part = MemoryPartFile()
            val result = downloader(up, part).download()
            assertIs<RangeDownloadResult.Done>(result)
            assertEquals(3, up.calls.size)
            // jeda: 500 ms lalu 1000 ms (naik linear)
            assertEquals(1_500L, testScheduler.currentTime)
        }

    @Test
    fun rejectedStatusFailsAtOnceAndKeepsPart() =
        runTest {
            for (status in listOf(401, 403, 404, 410)) {
                val up = FakeUpstream(small) { _, _, _ -> Behavior.Status(status) }
                val result = downloader(up, MemoryPartFile()).download()
                val failure = (result as RangeDownloadResult.Failed).failure
                assertEquals(RangeFailure.Http(status, "The source rejected the download (HTTP $status)."), failure)
                assertTrue(failure.isSourceRejected)
                assertTrue(failure.keepsPartFile)
                assertEquals(1, up.calls.size)
            }
        }

    @Test
    fun otherClientErrorFailsAndDropsPart() =
        runTest {
            val up = FakeUpstream(small) { _, _, _ -> Behavior.Status(400) }
            val failure = (downloader(up, MemoryPartFile()).download() as RangeDownloadResult.Failed).failure
            assertIs<RangeFailure.Http>(failure)
            assertFalse(failure.isSourceRejected)
            assertFalse(failure.keepsPartFile)
        }

    @Test
    fun endlessServerErrorsGiveNetworkFailureAfterTenRetries() =
        runTest {
            val up = FakeUpstream(small) { _, _, _ -> Behavior.Status(500) }
            val failure = (downloader(up, MemoryPartFile()).download() as RangeDownloadResult.Failed).failure
            assertIs<RangeFailure.Network>(failure)
            assertTrue(failure.keepsPartFile)
            assertEquals(RangeTuning.MAX_FAILS + 1, up.calls.size)
        }

    @Test
    fun progressResetsTheFailureCount() =
        runTest {
            // Tiap percobaan menambah 1000 byte lalu putus: tidak pernah dianggap gagal berturut-turut.
            val up =
                FakeUpstream(small) { _, from, _ ->
                    if (from + 1_000 < small.size) Behavior.Ok(cutAfter = 1_000) else Behavior.Ok()
                }
            val part = MemoryPartFile()
            val result = downloader(up, part).download()
            assertIs<RangeDownloadResult.Done>(result)
            assertContentEquals(small, part.content())
            assertEquals(300, up.calls.size)
        }

    @Test
    fun noNetworkGivesUpAfterFiveMinutes() =
        runTest {
            val offline =
                object : NetworkStatus {
                    override fun isOnline(): Boolean = false
                }
            val up = FakeUpstream(small) { _, _, _ -> Behavior.IoFail }
            val result = downloader(up, MemoryPartFile(), offline).download()
            assertEquals(RangeDownloadResult.Failed(RangeFailure.Network("No network connection.")), result)
            assertEquals(RangeTuning.NET_WAIT_MS, testScheduler.currentTime)
            assertEquals(1, up.calls.size)
        }

    @Test
    fun sourceIgnoringRangeRewritesFromStart() =
        runTest {
            val up = FakeUpstream(small, honorRange = false)
            val part = MemoryPartFile(small.copyOf(100_000), total = 300_000L)
            val result = downloader(up, part).download()
            assertEquals(RangeDownloadResult.Done(300_000, 300_000, resumed = true), result)
            assertContentEquals(small, part.content())
            assertEquals(1, up.calls.size)
        }

    @Test
    fun unknownLengthEndsWhenSourceEnds() =
        runTest {
            val up = FakeUpstream(small, honorRange = false, knownLength = false)
            val part = MemoryPartFile()
            val result = downloader(up, part).download()
            assertEquals(RangeDownloadResult.Done(300_000, 300_000, resumed = false), result)
            assertContentEquals(small, part.content())
        }

    @Test
    fun truncated200IsRetried() =
        runTest {
            val up =
                FakeUpstream(small, honorRange = false) { i, _, _ ->
                    if (i == 0) Behavior.Ok(cutAfter = 120_000) else Behavior.Ok()
                }
            val part = MemoryPartFile()
            val result = downloader(up, part).download()
            assertEquals(RangeDownloadResult.Done(300_000, 300_000, resumed = false), result)
            assertContentEquals(small, part.content())
            assertEquals(2, up.calls.size)
        }

    @Test
    fun rangeNotSatisfiableResetsOnceThenFails() =
        runTest {
            val once = FakeUpstream(small) { i, _, _ -> if (i == 0) Behavior.Status(416) else Behavior.Ok() }
            assertIs<RangeDownloadResult.Done>(downloader(once, MemoryPartFile()).download())
            val twice = FakeUpstream(small) { _, _, _ -> Behavior.Status(416) }
            val failure = (downloader(twice, MemoryPartFile()).download() as RangeDownloadResult.Failed).failure
            assertEquals(RangeFailure.Http(416, "The source rejected the range request."), failure)
            assertEquals(2, twice.calls.size)
        }

    @Test
    fun sourceSizeChangeRestartsOnce() =
        runTest {
            val up = FakeUpstream(small)
            val part = MemoryPartFile(ByteArray(100_000) { 9 }, total = 500_000L)
            val result = downloader(up, part).download()
            assertEquals(RangeDownloadResult.Done(300_000, 300_000, resumed = true), result)
            assertContentEquals(small, part.content())
            assertEquals(100_000L, up.calls[0].first)
            assertEquals(0L, up.calls[1].first)
        }

    @Test
    fun writeFailureIsIoFailure() =
        runTest {
            val result = downloader(FakeUpstream(small), MemoryPartFile(failWrites = true)).download()
            assertEquals(RangeDownloadResult.Failed(RangeFailure.Io("disk penuh")), result)
        }

    @Test
    fun cancellationKeepsPartAndNote() =
        runTest {
            lateinit var job: Job
            val part = MemoryPartFile(onWrite = { job.cancel() })
            val up = FakeUpstream(small)
            job = launch(start = CoroutineStart.LAZY) { downloader(up, part).download() }
            job.start()
            job.join()
            assertTrue(job.isCancelled)
            assertTrue(part.content().isNotEmpty())
            assertEquals(300_000L, part.total)
            assertEquals(part.opened, part.closedCount)
        }

    @Test
    fun reportsProgressAtStartOfResumeAndAtEnd() =
        runTest {
            val up = FakeUpstream(small)
            val part = MemoryPartFile(small.copyOf(100_000), total = 300_000L)
            val seen = mutableListOf<Pair<Long, Long>>()
            downloader(up, part).download(RangeProgress { bytes, total -> seen += bytes to total })
            assertEquals(100_000L to 300_000L, seen.first())
            assertEquals(300_000L to 300_000L, seen.last())
            assertTrue(seen.zipWithNext().all { (a, b) -> a.first <= b.first })
        }
}
