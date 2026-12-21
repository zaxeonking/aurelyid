package com.musicverse.shared.playerui

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AmbientModeTest {
    @Test
    fun batteryPercentRoundsAndRejectsUnknown() {
        assertEquals(69, batteryPercent(69, 100))
        assertEquals(50, batteryPercent(127, 254))
        assertEquals(100, batteryPercent(300, 100)) // dikunci
        assertNull(batteryPercent(-1, 100))
        assertNull(batteryPercent(50, 0))
    }

    @Test
    fun batteryToneChargingWinsThenThresholds() {
        assertEquals(BatteryTone.Charging, batteryTone(5, charging = true))
        assertEquals(BatteryTone.Critical, batteryTone(10, charging = false))
        assertEquals(BatteryTone.Low, batteryTone(11, charging = false))
        assertEquals(BatteryTone.Low, batteryTone(20, charging = false))
        assertEquals(BatteryTone.Normal, batteryTone(21, charging = false))
    }

    @Test
    fun volumeMappingRoundTripsEveryStep() {
        val max = 15
        for (i in 0..max) assertEquals(i, volumeIndexAt(volumeFraction(i, max), max))
        assertEquals(0, volumeIndexAt(-0.3f, max))
        assertEquals(max, volumeIndexAt(1.7f, max))
        // max <= 0 dianggap 1: tidak membagi nol.
        assertEquals(1f, volumeFraction(3, 0))
        assertEquals(0, volumeIndexAt(0.2f, 0))
    }

    @Test
    fun volumeLevelBuckets() {
        assertEquals(VolumeLevel.Muted, volumeLevel(0f))
        assertEquals(VolumeLevel.Low, volumeLevel(0.49f))
        assertEquals(VolumeLevel.High, volumeLevel(0.5f))
        assertEquals(45, volumePercent(0.45f))
    }

    @Test
    fun clockFormats() {
        assertEquals("3:57 PM", formatAmbientClock(15, 57, is24Hour = false))
        assertEquals("12:00 AM", formatAmbientClock(0, 0, is24Hour = false))
        assertEquals("12:05 PM", formatAmbientClock(12, 5, is24Hour = false))
        assertEquals("9:07 AM", formatAmbientClock(9, 7, is24Hour = false))
        assertEquals("15:57", formatAmbientClock(15, 57, is24Hour = true))
        assertEquals("00:05", formatAmbientClock(0, 5, is24Hour = true))
    }

    @Test
    fun driftStaysInBoundsAndCycles() {
        for (t in -20L..40L) {
            val (x, y) = ambientDrift(t)
            assertTrue(abs(x) <= AMBIENT_DRIFT_DP && abs(y) <= AMBIENT_DRIFT_DP)
        }
        assertEquals(ambientDrift(3), ambientDrift(11))
        assertEquals(0 to 0, ambientDrift(0))
    }
}
