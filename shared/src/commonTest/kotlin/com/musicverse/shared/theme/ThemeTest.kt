package com.musicverse.shared.theme

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private fun rgb(
    r: Int,
    g: Int,
    b: Int,
) = (r shl 16) or (g shl 8) or b

private class MemStorage(val map: MutableMap<String, String> = mutableMapOf()) : ThemeStorage {
    override fun read(key: String): String? = map[key]

    override fun write(
        key: String,
        value: String,
    ) {
        map[key] = value
    }
}

/** Nilai emas dihitung dengan `utils/theme.ts` legacy (node) lalu disalin; belum dijalankan di perangkat. */
class ThemeTest {
    @Test
    fun tokensMatchLegacyDark() {
        val t = deriveTokens("#8B5CF6", "#0B0B10", ResolvedMode.Dark)
        assertEquals(rgb(11, 11, 16), t.bg)
        assertEquals(rgb(17, 17, 22), t.card)
        assertEquals(rgb(30, 30, 34), t.raised)
        assertEquals(rgb(165, 165, 167), t.inkMuted)
        assertEquals(rgb(156, 116, 247), t.accentSoft)
        assertEquals(rgb(111, 74, 197), t.accentDeep)
        assertEquals(rgb(0, 0, 0), t.onAccent)
        assertEquals("#0B0B10", t.bgHex)
    }

    @Test
    fun tokensMatchLegacyLight() {
        val t = deriveTokens("#6D3FE0", "#EEEDF5", ResolvedMode.Light)
        assertEquals(rgb(245, 244, 249), t.card)
        assertEquals(rgb(30, 35, 33), t.ink)
        assertEquals(rgb(84, 88, 88), t.inkMuted)
        assertEquals(rgb(109, 63, 224), t.accent)
        assertEquals(rgb(255, 255, 255), t.onAccent)
        assertEquals(rgb(0, 0, 0), t.veil)
    }

    @Test
    fun clampBgKeepsReadableRange() {
        assertEquals("#3D1414", clampBg("#FF0000", ResolvedMode.Dark))
        assertEquals("#C6F1C6", clampBg("#00FF00", ResolvedMode.Light))
        assertEquals("#0B0B10", clampBg("#0b0b10", ResolvedMode.Dark))
    }

    @Test
    fun codesInteroperateWithLegacy() {
        val defaultCode =
            "MVT1.eyJtIjoiZGFyayIsInAiOiJoaWphdSIsImEiOiIjOEI1Q0Y2IiwiZCI6IiMwQjBCMTAiLCJsIjoiI0VDRUZFQSIsInIiOiJub3JtYWwiLCJ5IjpmYWxzZSwiZyI6dHJ1ZSwidiI6InNlZGFuZyIsInMiOiJrYWNhIiwidCI6ImJlc2FyIn0"
        assertEquals(defaultCode, encodeTheme(ThemeState.Default))
        assertEquals(ThemeState.Default, decodeTheme(defaultCode))
        val odd =
            ThemeState(
                mode = ThemeMode.Auto, preset = CUSTOM_PRESET_ID, customAccent = "#12AB9F", customBgDark = "#101820", customBgLight = "#EAF0F5",
                radius = RadiusStyle.Bulat, dynamicAccent = true, glow = true, glowLevel = GlowLevel.Kuat, surface = SurfaceStyle.Kaca, textScale = TextScale.Besar,
            )
        val legacyOdd =
            "MVT1.eyJtIjoiYXV0byIsInAiOiJrdXN0b20iLCJhIjoiIzEyQUI5RiIsImQiOiIjMTAxODIwIiwibCI6IiNFQUYwRjUiLCJyIjoiYnVsYXQiLCJ5Ijp0cnVlLCJnIjp0cnVlLCJ2Ijoia3VhdCIsInMiOiJrYWNhIiwidCI6ImJlc2FyIn0"
        assertEquals(legacyOdd, encodeTheme(odd))
        assertEquals(odd, decodeTheme("  $legacyOdd  "))
    }

    @Test
    fun badCodesAreRejected() {
        assertNull(decodeTheme(""))
        assertNull(decodeTheme("hello"))
        assertNull(decodeTheme("MVT1.@@@@"))
        assertNull(decodeTheme("MVT1.AAAA"))
        assertNull(decodeTheme("MVT1." + base64UrlEncode("[1,2]".encodeToByteArray())))
        assertNull(decodeTheme("MVT1." + base64UrlEncode("[".repeat(100).encodeToByteArray())))
    }

    @Test
    fun unknownValuesFallBackToDefaults() {
        val s = ThemeState.fromRaw(mapOf("mode" to "pelangi", "preset" to "nggak-ada", "customAccent" to "merah", "glow" to "ya", "customBg" to "#101010"))
        assertEquals(ThemeMode.Dark, s.mode)
        assertEquals("amoled", s.preset)
        assertEquals("#8B5CF6", s.customAccent)
        assertTrue(s.glow) // bukan boolean -> bawaan (menyala)
        assertEquals("#101010", s.customBgDark) // kunci v1
    }

    @Test
    fun autoModeFollowsSystem() {
        val auto = ThemeState(mode = ThemeMode.Auto)
        assertEquals(ResolvedMode.Light, resolveMode(auto, systemLight = true))
        assertEquals(ResolvedMode.Dark, resolveMode(auto, systemLight = false))
        assertEquals(ResolvedMode.Dark, resolveMode(ThemeState(mode = ThemeMode.Dark), systemLight = true))
    }

    @Test
    fun dynamicAccentOnlyWhenEnabled() {
        val off = resolveTheme(ThemeState(), systemLight = false, coverAccentHex = "#FF0000")
        val on = resolveTheme(ThemeState(dynamicAccent = true), systemLight = false, coverAccentHex = "#FF0000")
        assertEquals(deriveTokens("#1DB954", "#121212").accent, off.tokens.accent)
        assertEquals(deriveTokens("#FF0000", "#0B0B10").accent, on.tokens.accent)
    }

    @Test
    fun randomThemeIsCustomAndWithinLimits() {
        val random = Random(7)
        repeat(200) {
            val s = ThemeState().withRandomColors(random)
            assertTrue(s.isCustom)
            assertEquals(s.customBgDark, clampBg(s.customBgDark, ResolvedMode.Dark))
            assertEquals(s.customBgLight, clampBg(s.customBgLight, ResolvedMode.Light))
            assertEquals(s, s.normalized())
        }
    }

    @Test
    fun storePersistsAndReloads() {
        val mem = MemStorage()
        val store = ThemeStore(mem)
        store.update { it.copy(preset = "laut", radius = RadiusStyle.Bulat, customAccent = "#abcdef") }
        store.setReduceMotion(true)
        val again = ThemeStore(mem)
        assertEquals("laut", again.state.preset)
        assertEquals(RadiusStyle.Bulat, again.state.radius)
        assertEquals("#ABCDEF", again.state.customAccent)
        assertTrue(again.reduceMotion)
    }

    @Test
    fun legacyV1IsRead() {
        val mem = MemStorage(mutableMapOf("musicverse:theme:v1" to """{"mode":"light","preset":"biru","customBg":"#112233"}"""))
        val s = ThemeStore(mem).state
        assertEquals(ThemeMode.Light, s.mode)
        assertEquals("biru", s.preset)
        assertEquals("#112233", s.customBgDark)
    }

    @Test
    fun savedThemesDedupeCapAndDelete() {
        val store = ThemeStore(MemStorage())
        store.update { it.copy(preset = "biru") }
        store.saveCurrent()
        store.saveCurrent()
        assertEquals(1, store.saved.size)
        listOf("hijau", "mawar", "oranye", "laut", "merah").forEach { id ->
            store.update { it.copy(preset = id) }
            store.saveCurrent()
        }
        assertEquals(MAX_SAVED_THEMES, store.saved.size)
        assertEquals("merah", store.saved.first().preset)
        store.update { it.copy(preset = "kopi") }
        assertFalse(store.canSave)
        store.update { it.copy(preset = "laut") }
        assertTrue(store.canSave)
        store.saveCurrent() // sudah ada: dipindah ke depan
        assertEquals("laut", store.saved.first().preset)
        assertEquals(MAX_SAVED_THEMES, store.saved.size)
        store.deleteSaved(0)
        assertEquals(MAX_SAVED_THEMES - 1, store.saved.size)
        assertEquals(MAX_SAVED_THEMES - 1, ThemeStore(MemStorage(mutableMapOf("musicverse:theme:saved:v1" to MiniJson.stringify(store.saved.map(::encodeTheme))))).saved.size)
    }

    @Test
    fun applyCodeAndReset() {
        val store = ThemeStore(MemStorage())
        assertFalse(store.applyCode("MVT1.xx"))
        val code = encodeTheme(ThemeState(preset = "sakura", surface = SurfaceStyle.Garis))
        assertTrue(store.applyCode(code))
        assertEquals("sakura", store.state.preset)
        assertEquals(SurfaceStyle.Garis, store.state.surface)
        assertNotNull(store.currentCode())
        store.reset()
        assertEquals(ThemeState.Default, store.state)
    }
}
