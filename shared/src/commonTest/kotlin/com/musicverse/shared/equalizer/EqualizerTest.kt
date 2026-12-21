package com.musicverse.shared.equalizer

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

private fun d(vararg v: Int) = v.map { it.toDouble() }

/** Ekspektasi dari `services/equalizer.ts` dan `PlaybackService.gainAt` legacy **[K]**; belum dijalankan. */
class EqualizerTest {
    @Test fun keysAndBuiltIns() {
        assertEquals("musicverse:eq:v1", EQ_KEY)
        assertEquals("musicverse:eq:presets:v1", EQ_PRESETS_KEY)
        assertEquals(listOf("Flat", "Bass Boost", "Bass Reducer", "Treble Boost", "Vocal", "Pop", "Rock", "Electronic", "Klasik"), EQ_BUILT_IN.map { it.name })
        assertEquals(d(0, 0, 0, 0, 0, 0, -2, -2, -2, -4), EQ_BUILT_IN.last().gains)
    }

    @Test fun clampRoundsToHalfAndLimits() {
        assertEquals(1.5, clampGain(1.4))
        assertEquals(1.5, clampGain(1.25))
        assertEquals(1.0, clampGain(1.24))
        assertEquals(12.0, clampGain(99.0))
        assertEquals(-12.0, clampGain(-99.0))
        assertEquals(0.0, clampGain(Double.NaN))
    }

    @Test fun defaultsWhenMissingOrBad() {
        for (raw in listOf(null, "", "x", "[]", "42", "{\"enabled\":")) assertEquals(EqState(), readEq(raw))
        assertEquals(EqState(false, "Custom", EQ_FLAT), readEq("{\"preset\":5,\"gains\":[1,2]}").copy(preset = "Custom"))
        assertEquals(EQ_FLAT, readEq("{\"gains\":[1,2,3]}").gains)
    }

    @Test fun readRules() {
        val s = readEq("{\"enabled\":true,\"preset\":\"Rock\",\"gains\":[4,3,2,0,-1,-1,1,3,4,99]}")
        assertEquals(EqState(true, "Rock", d(4, 3, 2, 0, -1, -1, 1, 3, 4, 12)), s)
        assertEquals(false, readEq("{\"enabled\":\"true\"}").enabled)
        assertEquals("Custom", readEq("{\"enabled\":true}").preset)
    }

    @Test fun writeIsJsLike() {
        val s = EqState(true, "Custom", listOf(1.5, 0.0, -2.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 12.0))
        assertEquals("{\"enabled\":true,\"preset\":\"Custom\",\"gains\":[1.5,0,-2,0,0,0,0,0,0,12]}", eqText(s))
        assertEquals(s, readEq(eqText(s)))
    }

    @Test fun matchOnlyBuiltIn() {
        assertEquals("Pop", matchBuiltinPreset(EQ_BUILT_IN[5].gains))
        assertEquals(EQ_CUSTOM, matchBuiltinPreset(d(1, 0, 0, 0, 0, 0, 0, 0, 0, 0)))
    }

    @Test fun saveRules() {
        assertIs<SaveResult.EmptyName>(savePreset(emptyList(), "   ", EQ_FLAT))
        assertIs<SaveResult.BuiltInName>(savePreset(emptyList(), "rock", EQ_FLAT))
        assertIs<SaveResult.BuiltInName>(savePreset(emptyList(), " CUSTOM ", EQ_FLAT))
        assertEquals("a b", (savePreset(emptyList(), "  a   b ", EQ_FLAT) as SaveResult.Saved).name)
        var list = emptyList<EqPreset>()
        repeat(10) { list = (savePreset(list, "p$it", EQ_FLAT) as SaveResult.Saved).presets }
        assertIs<SaveResult.Full>(savePreset(list, "baru", EQ_FLAT))
        val over = savePreset(list, "p3", d(1, 1, 1, 1, 1, 1, 1, 1, 1, 1)) as SaveResult.Saved
        assertEquals(10, over.presets.size)
        assertEquals(1.0, over.presets[3].gains[0])
        // peka huruf: "P3" dianggap nama baru, jadi penuh
        assertIs<SaveResult.Full>(savePreset(list, "P3", EQ_FLAT))
        assertEquals(20, (savePreset(emptyList(), "a".repeat(40), EQ_FLAT) as SaveResult.Saved).name.length)
    }

    @Test fun userPresetsLoadRules() {
        val l = listOf(EqPreset("A \"q\"", EQ_FLAT), EqPreset("B", List(10) { 2.5 }))
        assertEquals(l, readUserPresets(userPresetsText(l)))
        val raw = "[{\"name\":\"Rock\",\"gains\":[0,0,0,0,0,0,0,0,0,0]},{\"name\":\"X\",\"gains\":[0]}," +
            "{\"name\":\"Z\",\"gains\":[0,0,0,0,0,0,0,0,0,0]},{\"name\":\"Z\",\"gains\":[1,1,1,1,1,1,1,1,1,1]}]"
        assertEquals(listOf("Z"), readUserPresets(raw).map { it.name })
        assertEquals(emptyList(), readUserPresets("{\"x\":1}"))
    }

    @Test fun deviceMappingMatchesNative() {
        assertEquals(listOf(0, 0, 0, 0, 0), deviceLevelsMb(EQ_FLAT, listOf(60, 230, 910, 3600, 14000), -1500, 1500))
        assertEquals(listOf(600, 600, 600), deviceLevelsMb(List(10) { 6.0 }, listOf(60, 910, 14000), -1500, 1500))
        assertEquals(listOf(1200, 1200), deviceLevelsMb(listOf(12.0) + List(8) { 0.0 } + 12.0, listOf(20, 20000), -1000, 1500))
        assertEquals(listOf(-500), deviceLevelsMb(List(10) { -12.0 }, listOf(1000), -500, 500))
        // di tengah antara 500 Hz (0 dB) dan 1 kHz (6 dB) pada skala log (~707 Hz): 3 dB = 300 mB
        assertEquals(listOf(300), deviceLevelsMb(d(0, 0, 0, 0, 0, 6, 6, 6, 6, 6), listOf(707), -1500, 1500))
    }
}
