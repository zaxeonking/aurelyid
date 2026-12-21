package com.musicverse.shared.domain.download

import kotlin.test.Test
import kotlin.test.assertEquals

/** Ekspektasi dari `formatBytes` legacy (`utils/formatTime.ts`) yang dijalankan di Node [V]. */
class ByteTextTest {
    @Test
    fun belowOneMebibyteIsRoundedKilobytesWithMinimumOne() {
        val expected =
            mapOf(
                0L to "1 KB",
                1L to "1 KB",
                511L to "1 KB",
                512L to "1 KB",
                513L to "1 KB",
                1023L to "1 KB",
                1024L to "1 KB",
                1536L to "2 KB",
                2560L to "3 KB",
                1_048_575L to "1024 KB",
            )
        for ((bytes, text) in expected) assertEquals(text, formatBytes(bytes), "bytes=$bytes")
    }

    @Test
    fun fromOneMebibyteIsOneDecimalMegabytesHalfUp() {
        val expected =
            mapOf(
                1_048_576L to "1.0 MB",
                1_048_577L to "1.0 MB",
                1_310_720L to "1.3 MB",
                1_363_148L to "1.3 MB",
                1_415_578L to "1.4 MB",
                5_242_880L to "5.0 MB",
                5_767_168L to "5.5 MB",
                10_485_760L to "10.0 MB",
                104_857_600L to "100.0 MB",
                1_073_741_824L to "1024.0 MB",
            )
        for ((bytes, text) in expected) assertEquals(text, formatBytes(bytes), "bytes=$bytes")
    }

    @Test
    fun negativeSizesFollowTheKilobyteBranchLikeLegacy() {
        assertEquals("1 KB", formatBytes(-5))
        assertEquals("1 KB", formatBytes(-1000))
    }
}
