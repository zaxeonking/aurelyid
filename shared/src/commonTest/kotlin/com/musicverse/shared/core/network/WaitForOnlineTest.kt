package com.musicverse.shared.core.network

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class WaitForOnlineTest {
    private class FakeNetwork(
        var online: Boolean,
    ) : NetworkStatus {
        override fun isOnline(): Boolean = online
    }

    @Test
    fun returnsImmediatelyWhenAlreadyOnline() =
        runTest {
            assertTrue(FakeNetwork(online = true).waitForOnline(timeoutMs = 10_000, pollIntervalMs = 1_000))
            assertEquals(0L, currentTime)
        }

    @Test
    fun returnsTrueOnceNetworkComesBack() =
        runTest {
            val network = FakeNetwork(online = false)
            launch {
                delay(2_500)
                network.online = true
            }
            assertTrue(network.waitForOnline(timeoutMs = 10_000, pollIntervalMs = 1_000))
            assertEquals(3_000L, currentTime) // pemeriksaan di 0, 1000, 2000, 3000
        }

    @Test
    fun returnsFalseWhenTimeoutElapses() =
        runTest {
            assertFalse(FakeNetwork(online = false).waitForOnline(timeoutMs = 5_000, pollIntervalMs = 1_000))
            assertEquals(5_000L, currentTime)
        }

    @Test
    fun rejectsInvalidArguments() =
        runTest {
            val network = FakeNetwork(online = false)
            assertFailsWith<IllegalArgumentException> { network.waitForOnline(timeoutMs = -1, pollIntervalMs = 1) }
            assertFailsWith<IllegalArgumentException> { network.waitForOnline(timeoutMs = 1, pollIntervalMs = 0) }
        }
}
