package com.musicverse.shared.data.stored

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Ekspektasi dari `engineSettings.ts` (`autoResume !== false`), dibaca dari kode legacy **[K]**; belum dijalankan. */
class StoredEngineSettingsTest {
    @Test
    fun keyMatchesLegacy() {
        assertEquals("musicverse:engine:v1", ENGINE_SETTINGS_KEY)
    }

    @Test
    fun defaultsToOnWhenMissingOrUnreadable() {
        assertTrue(readAutoResume(null))
        assertTrue(readAutoResume(""))
        assertTrue(readAutoResume("oops"))
        assertTrue(readAutoResume("{\"autoResume\":"))
        assertTrue(readAutoResume("null"))
        assertTrue(readAutoResume("[]"))
        assertTrue(readAutoResume("42"))
        assertTrue(readAutoResume("{}"))
    }

    @Test
    fun onlyJsonFalseTurnsItOff() {
        assertFalse(readAutoResume("{\"direct\":true,\"autoResume\":false}"))
        assertFalse(readAutoResume("{\"autoResume\":false}"))
        assertTrue(readAutoResume("{\"autoResume\":true}"))
        assertTrue(readAutoResume("{\"autoResume\":\"false\"}"))
        assertTrue(readAutoResume("{\"autoResume\":0}"))
        assertTrue(readAutoResume("{\"autoResume\":null}"))
    }

    @Test
    fun writeKeepsOtherFieldsAndRoundTrips() {
        val written = engineSettingsWithAutoResume("{\"direct\":true,\"autoResume\":true}", false)
        assertFalse(readAutoResume(written))
        assertTrue(written.contains("\"direct\":true"))
        assertTrue(readAutoResume(engineSettingsWithAutoResume(written, true)))
    }

    @Test
    fun writeFromMissingOrBrokenStartsFromLegacyDefault() {
        for (raw in listOf(null, "", "oops", "[]", "42")) {
            val written = engineSettingsWithAutoResume(raw, false)
            assertEquals("{\"direct\":false,\"autoResume\":false}", written)
        }
    }

    @Test
    fun radioAndShuffleTextRoundTrip() {
        assertTrue(readRadioAuto(radioAutoText(true)))
        assertFalse(readRadioAuto(radioAutoText(false)))
        assertTrue(readSmartShuffle(smartShuffleText(true)))
        assertFalse(readSmartShuffle(smartShuffleText(false)))
    }
}
