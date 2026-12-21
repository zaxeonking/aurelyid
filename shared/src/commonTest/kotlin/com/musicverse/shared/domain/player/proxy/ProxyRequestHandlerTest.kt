package com.musicverse.shared.domain.player.proxy

import com.musicverse.shared.core.network.NetworkStatus
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest

/**
 * Skenario dan angkanya dicocokkan dengan cermin Python (`/tmp/mirror/mirror.py`, 14 skenario) yang menjalankan
 * logika yang sama berurutan dengan waktu virtual. Kotlin sendiri BELUM dikompilasi/dijalankan.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ProxyRequestHandlerTest {
    private val chunk = 1024 * 1024
    private val data = ByteArray(2 * chunk + 12_345) { ((it * 31 + 7) % 251).toByte() }
    private val source = ProxySource("https://example.test/a", "UA", 0)

    private class Net(
        private val scope: TestScope,
        private val onlineFromMs: Long = 0,
        private val alwaysOffline: Boolean = false,
    ) : NetworkStatus {
        override fun isOnline(): Boolean = !alwaysOffline && scope.testScheduler.currentTime >= onlineFromMs
    }

    private fun handler(
        up: FakeUpstream,
        net: NetworkStatus,
    ) = ProxyRequestHandler({ if (it == "tok") source else null }, { up }, net)

    private suspend fun TestScope.serve(
        up: FakeUpstream,
        range: String? = null,
        line: String = "GET /s/tok HTTP/1.1",
        net: NetworkStatus = Net(this),
    ): RecordingWriter {
        val w = RecordingWriter()
        handler(up, net).handle(line, range, w)
        return w
    }

    @Test
    fun wholeFileInThreeChunks() =
        runTest {
            val up = FakeUpstream(data)
            val w = serve(up)
            assertEquals(200, w.head?.status)
            assertTrue("Content-Length: ${data.size}" in w.head!!.headers)
            assertContentEquals(data, w.body.toByteArray())
            assertEquals(listOf(0L to 1_048_575L, 1_048_576L to 2_097_151L, 2_097_152L to 2_109_496L), up.calls)
        }

    @Test
    fun rangeFromMiddleIsPartialContent() =
        runTest {
            val up = FakeUpstream(data)
            val w = serve(up, range = "bytes=1000-")
            assertEquals(206, w.head?.status)
            assertTrue("Content-Range: bytes 1000-2109496/2109497" in w.head!!.headers)
            assertContentEquals(data.copyOfRange(1000, data.size), w.body.toByteArray())
            assertEquals(1000L to 1_049_575L, up.calls.first())
        }

    @Test
    fun resumesFromLastByteAfterMidChunkCut() =
        runTest {
            val up = FakeUpstream(data) { i, _, _ -> if (i == 1) Behavior.Ok(cutAfter = 5000) else Behavior.Ok() }
            val w = serve(up)
            assertContentEquals(data, w.body.toByteArray())
            assertEquals(
                listOf(0L to 1_048_575L, 1_048_576L to 2_097_151L, 1_053_576L to 2_102_151L, 2_102_152L to 2_109_496L),
                up.calls,
            )
            assertEquals(0L, currentTime) // ada kemajuan: tanpa jeda
        }

    @Test
    fun retriesServerErrorsWithBackoff() =
        runTest {
            val up = FakeUpstream(data) { i, _, _ -> if (i < 2) Behavior.Status(503) else Behavior.Ok() }
            val w = serve(up)
            assertContentEquals(data, w.body.toByteArray())
            assertEquals(3, up.calls.count { it.first == 0L })
            assertEquals(1_500L, currentTime) // 500 + 1000
        }

    @Test
    fun rejectedFirstChunkIsForwardedAsIs() =
        runTest {
            val up = FakeUpstream(data) { _, _, _ -> Behavior.Status(403) }
            val w = serve(up)
            assertEquals(403, w.head?.status)
            assertEquals("Upstream Error", w.head?.reason)
            assertEquals(0, w.body.size())
            assertEquals(1, up.calls.size)
        }

    @Test
    fun rejectedLaterChunkTruncatesAndFails() =
        runTest {
            val up = FakeUpstream(data) { i, _, _ -> if (i == 1) Behavior.Status(403) else Behavior.Ok() }
            val w = RecordingWriter()
            assertFailsWith<UpstreamStatusException> { handler(up, Net(this)).handle("GET /s/tok HTTP/1.1", null, w) }
            assertEquals(chunk, w.body.size()) // potongan pertama sempat terkirim
        }

    @Test
    fun waitsForNetworkThenResumes() =
        runTest {
            val up = FakeUpstream(data) { i, _, _ -> if (i == 1) Behavior.IoFail else Behavior.Ok() }
            val w = serve(up, net = Net(this, onlineFromMs = 5_000))
            assertContentEquals(data, w.body.toByteArray())
            assertEquals(5_500L, currentTime) // tunggu sampai 5000, lalu jeda 500
        }

    @Test
    fun givesUpAfterEightFailuresWithoutProgress() =
        runTest {
            val up = FakeUpstream(data) { _, _, _ -> Behavior.Ok(cutAfter = 0) }
            val w = RecordingWriter()
            assertFailsWith<UpstreamIoException> { handler(up, Net(this)).handle("GET /s/tok HTTP/1.1", null, w) }
            assertEquals(0, w.body.size())
            assertEquals(9, up.calls.size)
            assertEquals(18_000L, currentTime) // 500+1000+...+4000
        }

    @Test
    fun unreachableWhileOfflineIsBadGateway() =
        runTest {
            val up = FakeUpstream(data) { _, _, _ -> Behavior.IoFail }
            val w = serve(up, net = Net(this, alwaysOffline = true))
            assertEquals(502, w.head?.status)
            assertEquals(1, up.calls.size)
            assertEquals(90_000L, currentTime)
        }

    @Test
    fun unknownLengthIsPassedThrough() =
        runTest {
            val up = FakeUpstream(data, honorRange = false, knownLength = false)
            val w = serve(up)
            assertEquals(200, w.head?.status)
            assertTrue("Accept-Ranges: none" in w.head!!.headers)
            assertContentEquals(data, w.body.toByteArray())
            assertEquals(1, up.calls.size)
        }

    @Test
    fun sourceIgnoringRangeIsSkippedForward() =
        runTest {
            val up = FakeUpstream(data, honorRange = false)
            val w = serve(up, range = "bytes=1000-")
            assertEquals(206, w.head?.status)
            assertContentEquals(data.copyOfRange(1000, data.size), w.body.toByteArray())
            assertEquals(1, up.calls.size)
        }

    @Test
    fun startBeyondEndIs416() =
        runTest {
            val up = FakeUpstream(data, honorRange = false)
            val w = serve(up, range = "bytes=5000000-")
            assertEquals(416, w.head?.status)
            assertTrue("Content-Range: bytes */${data.size}" in w.head!!.headers)
            assertEquals(0, w.body.size())
        }

    @Test
    fun headRequestSendsOnlyTheHead() =
        runTest {
            val up = FakeUpstream(data)
            val w = serve(up, line = "HEAD /s/tok HTTP/1.1")
            assertEquals(200, w.head?.status)
            assertEquals(0, w.body.size())
            assertEquals(1, up.calls.size)
        }

    @Test
    fun unknownTokenIs404WithoutTouchingTheSource() =
        runTest {
            val up = FakeUpstream(data)
            val w = serve(up, line = "GET /s/zzz HTTP/1.1")
            assertEquals(404, w.head?.status)
            assertEquals(0, up.calls.size)
        }
}
