package com.musicverse.shared.core.policy

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class TimeoutPolicyTest {
    @Test
    fun acceptsLyricsLikeBudget() {
        // Angka contoh = legacy lirik: 4 dtk per permintaan, 7 dtk total.
        assertEquals(7_000L, TimeoutPolicy(perRequestMs = 4_000, totalMs = 7_000).totalMs)
    }

    @Test
    fun rejectsInvalidBudgets() {
        assertFailsWith<IllegalArgumentException> { TimeoutPolicy(perRequestMs = 0, totalMs = 1_000) }
        assertFailsWith<IllegalArgumentException> { TimeoutPolicy(perRequestMs = 5_000, totalMs = 4_000) }
    }
}
