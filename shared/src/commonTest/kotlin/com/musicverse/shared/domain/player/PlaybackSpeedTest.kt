package com.musicverse.shared.domain.player

import com.musicverse.shared.data.storage.InMemoryKeyValueStore
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class PlaybackSpeedTest {
    @Test
    fun labelsDropTrailingZeros() {
        val expected = listOf("0.75x", "0.9x", "1x", "1.1x", "1.25x", "1.5x", "2x")
        assertEquals(expected, SPEED_OPTIONS.map(::speedLabel))
    }

    @Test
    fun clampKeepsRangeAndFallsBackToNormal() {
        assertEquals(2f, clampSpeed(3f))
        assertEquals(0.5f, clampSpeed(0.1f))
        assertEquals(1.25f, clampSpeed(1.25f))
        assertEquals(1f, clampSpeed(Float.NaN))
        assertEquals(1f, clampSpeed(Float.POSITIVE_INFINITY))
    }

    @Test
    fun restoreReadsClampsAndAppliesToEngine() =
        runTest {
            val cases = listOf(null to 1f, "1.5" to 1.5f, "9" to 2f, "abc" to 1f, "0.2" to 0.5f)
            for ((saved, expected) in cases) {
                val store = InMemoryKeyValueStore()
                if (saved != null) store.set(SPEED_KEY, saved)
                val applied = mutableListOf<Float>()
                val controller = PlaybackSpeedController(store) { applied += it }
                controller.restore()
                assertEquals(expected, controller.speed.value, "saved=$saved")
                assertEquals(listOf(expected), applied, "saved=$saved")
            }
        }

    @Test
    fun setPersistsAppliesAndIgnoresSameValue() =
        runTest {
            val store = InMemoryKeyValueStore()
            val applied = mutableListOf<Float>()
            val controller = PlaybackSpeedController(store) { applied += it }
            controller.set(1.25f)
            controller.set(1.25f)
            assertEquals(listOf(1.25f), applied)
            assertEquals(1.25f, store.get(SPEED_KEY)?.toFloat())
            controller.set(5f)
            assertEquals(2f, controller.speed.value)
        }
}
