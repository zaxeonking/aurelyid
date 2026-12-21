package com.musicverse.shared.sync

import kotlin.test.Test
import kotlin.test.assertEquals

class RemoteSummaryTest {
    @Test
    fun formatJamMenitDetik() {
        assertEquals("1:16:48", formatTotalTime(4608))
        assertEquals("3:05", formatTotalTime(185))
    }
}
