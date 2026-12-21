package com.musicverse.shared.home

import kotlin.test.Test
import kotlin.test.assertEquals

class NumberFormatTest {
    /** Ekspektasi dari `new Intl.NumberFormat('id-ID').format(n)` di Node 22. */
    @Test
    fun idNumberFormatMatchesIntl() {
        val cases =
            mapOf(
                0L to "0",
                5L to "5",
                999L to "999",
                1000L to "1.000",
                1234L to "1.234",
                12345L to "12.345",
                1234567L to "1.234.567",
                1234567890L to "1.234.567.890",
            )
        for ((n, text) in cases) assertEquals(text, formatIdNumber(n))
    }
}
