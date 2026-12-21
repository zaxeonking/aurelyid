package com.musicverse.shared.core.network

import kotlin.test.Test
import kotlin.test.assertTrue

class NetworkStatusTest {
    @Test
    fun assumeOnlineIsFailOpen() {
        assertTrue(AssumeOnline.isOnline())
    }
}
