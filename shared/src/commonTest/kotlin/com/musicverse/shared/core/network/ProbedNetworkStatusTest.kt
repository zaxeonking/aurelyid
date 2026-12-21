package com.musicverse.shared.core.network

import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ProbedNetworkStatusTest {
    @Test
    fun onlineReadingIsOnline() {
        assertTrue(ProbedNetworkStatus { NetworkReading.Online }.isOnline())
    }

    @Test
    fun offlineReadingIsOffline() {
        assertFalse(ProbedNetworkStatus { NetworkReading.Offline }.isOnline())
    }

    @Test
    fun unknownReadingIsFailOpen() {
        assertTrue(ProbedNetworkStatus { NetworkReading.Unknown }.isOnline())
    }

    @Test
    fun runtimeExceptionIsFailOpen() {
        assertTrue(ProbedNetworkStatus { throw IllegalStateException("tanpa izin") }.isOnline())
    }

    @Test
    fun errorIsNotSwallowed() {
        assertFailsWith<Error> { ProbedNetworkStatus { throw Error("bug") }.isOnline() }
    }

    @Test
    fun readsFreshValueOnEveryCall() {
        var reading = NetworkReading.Offline
        val status = ProbedNetworkStatus { reading }
        assertFalse(status.isOnline())
        reading = NetworkReading.Online
        assertTrue(status.isOnline())
    }
}
