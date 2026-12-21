package com.musicverse.shared.domain.player

import com.musicverse.shared.data.storage.InMemoryKeyValueStore
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SkipSilenceTest {
    @Test
    fun readDefaultsOffAndOnlyTrueEnables() {
        assertFalse(readSkipSilence(null))
        assertFalse(readSkipSilence("yes"))
        assertFalse(readSkipSilence("1"))
        assertTrue(readSkipSilence("true"))
        assertTrue(readSkipSilence(" true "))
    }

    @Test
    fun restoreAppliesSavedValue() =
        runTest {
            val store = InMemoryKeyValueStore()
            store.set(SKIP_SILENCE_KEY, "true")
            val applied = mutableListOf<Boolean>()
            val c = SkipSilenceController(store) { applied += it }
            c.restore()
            assertTrue(c.enabled.value)
            assertEquals(listOf(true), applied)
        }

    @Test
    fun setPersistsAppliesAndIgnoresSameValue() =
        runTest {
            val store = InMemoryKeyValueStore()
            val applied = mutableListOf<Boolean>()
            val c = SkipSilenceController(store) { applied += it }
            c.set(false) // sama dengan awal
            assertEquals(emptyList(), applied)
            c.set(true)
            assertEquals(listOf(true), applied)
            assertEquals("true", store.get(SKIP_SILENCE_KEY))
            c.set(false)
            assertEquals("false", store.get(SKIP_SILENCE_KEY))
        }
}
