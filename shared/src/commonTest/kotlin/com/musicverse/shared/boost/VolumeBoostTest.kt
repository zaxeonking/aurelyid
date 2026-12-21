package com.musicverse.shared.boost

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class VolumeBoostTest {
    @Test
    fun clampKeepsRange() {
        assertEquals(0, clampBoostDb(-5))
        assertEquals(5, clampBoostDb(5))
        assertEquals(BOOST_MAX_DB, clampBoostDb(99))
    }

    @Test
    fun gainIsMillibels() {
        assertEquals(0, boostGainMb(0))
        assertEquals(600, boostGainMb(6))
        assertEquals(BOOST_MAX_DB * 100, boostGainMb(1000))
    }

    @Test
    fun readHandlesBadInput() {
        assertEquals(0, readBoostDb(null))
        assertEquals(0, readBoostDb(""))
        assertEquals(0, readBoostDb("abc"))
        assertEquals(0, readBoostDb("NaN"))
        assertEquals(4, readBoostDb("4"))
        assertEquals(4, readBoostDb(" 3.6 "))
        assertEquals(BOOST_MAX_DB, readBoostDb("500"))
        assertEquals(0, readBoostDb("-3"))
    }

    @Test
    fun textRoundTrips() {
        for (db in 0..BOOST_MAX_DB) assertEquals(db, readBoostDb(boostText(db)))
    }

    @Test
    fun fractionMapping() {
        assertEquals(0, boostDbFromFraction(0f))
        assertEquals(BOOST_MAX_DB, boostDbFromFraction(1f))
        assertEquals(BOOST_MAX_DB, boostDbFromFraction(2f))
        assertEquals(0, boostDbFromFraction(-1f))
        for (db in 0..BOOST_MAX_DB) assertEquals(db, boostDbFromFraction(boostFractionOf(db)))
    }

    @Test
    fun highBoostThreshold() {
        assertFalse(isHighBoost(BOOST_HIGH_DB - 1))
        assertTrue(isHighBoost(BOOST_HIGH_DB))
    }
}
