package com.musicverse.shared.theme

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private class AppearanceMemStorage(val map: MutableMap<String, String> = mutableMapOf()) : ThemeStorage {
    override fun read(key: String): String? = map[key]

    override fun write(
        key: String,
        value: String,
    ) {
        map[key] = value
    }
}

/**
 * Nilai emas dihasilkan dari `splashColorsFor`/`iconIdFor` legacy (`native/appearance.ts` + `utils/theme.ts`, dijalankan
 * di node): 16 preset x gelap/terang + 8 tema Kustom x gelap/terang untuk splash, 8 aksen Kustom + 16 preset untuk ikon.
 * Belum dijalankan di Gradle/perangkat.
 */
class AppearanceTest {
    @Test
    fun splashColorsMatchLegacy() {
        val cases =
            listOf(
            Triple(ThemeState(mode = ThemeMode.Dark, preset = "verse"), false, SplashColors("#0B0B10", "#8B5CF6", "#FFFFFF")),
            Triple(ThemeState(mode = ThemeMode.Light, preset = "verse"), false, SplashColors("#EEEDF5", "#6D3FE0", "#1E2321")),
            Triple(ThemeState(mode = ThemeMode.Dark, preset = "hijau"), false, SplashColors("#121212", "#1DB954", "#FFFFFF")),
            Triple(ThemeState(mode = ThemeMode.Light, preset = "hijau"), false, SplashColors("#ECEFEA", "#148A3F", "#1E2321")),
            Triple(ThemeState(mode = ThemeMode.Dark, preset = "biru"), false, SplashColors("#0E1420", "#4F8CFF", "#FFFFFF")),
            Triple(ThemeState(mode = ThemeMode.Light, preset = "biru"), false, SplashColors("#EAEEF6", "#2F6FED", "#1E2321")),
            Triple(ThemeState(mode = ThemeMode.Dark, preset = "ungu"), false, SplashColors("#15111F", "#A78BFA", "#FFFFFF")),
            Triple(ThemeState(mode = ThemeMode.Light, preset = "ungu"), false, SplashColors("#EFEDF7", "#7048E8", "#1E2321")),
            Triple(ThemeState(mode = ThemeMode.Dark, preset = "mawar"), false, SplashColors("#1A1115", "#FF5C8A", "#FFFFFF")),
            Triple(ThemeState(mode = ThemeMode.Light, preset = "mawar"), false, SplashColors("#F6ECEF", "#C52D5D", "#1E2321")),
            Triple(ThemeState(mode = ThemeMode.Dark, preset = "oranye"), false, SplashColors("#17120D", "#FF9A3C", "#FFFFFF")),
            Triple(ThemeState(mode = ThemeMode.Light, preset = "oranye"), false, SplashColors("#F5EFE6", "#BF590A", "#1E2321")),
            Triple(ThemeState(mode = ThemeMode.Dark, preset = "laut"), false, SplashColors("#0B1618", "#22D3EE", "#FFFFFF")),
            Triple(ThemeState(mode = ThemeMode.Light, preset = "laut"), false, SplashColors("#E6F0F3", "#07809D", "#1E2321")),
            Triple(ThemeState(mode = ThemeMode.Dark, preset = "merah"), false, SplashColors("#160F0F", "#EF4444", "#FFFFFF")),
            Triple(ThemeState(mode = ThemeMode.Light, preset = "merah"), false, SplashColors("#F6ECEC", "#D32F2F", "#1E2321")),
            Triple(ThemeState(mode = ThemeMode.Dark, preset = "hutan"), false, SplashColors("#10150E", "#9BC53D", "#FFFFFF")),
            Triple(ThemeState(mode = ThemeMode.Light, preset = "hutan"), false, SplashColors("#EDF1E4", "#5C7F0F", "#1E2321")),
            Triple(ThemeState(mode = ThemeMode.Dark, preset = "sakura"), false, SplashColors("#1A1217", "#F9A8D4", "#FFFFFF")),
            Triple(ThemeState(mode = ThemeMode.Light, preset = "sakura"), false, SplashColors("#F7EDF1", "#C2417A", "#1E2321")),
            Triple(ThemeState(mode = ThemeMode.Dark, preset = "kopi"), false, SplashColors("#16110D", "#D4A373", "#FFFFFF")),
            Triple(ThemeState(mode = ThemeMode.Light, preset = "kopi"), false, SplashColors("#F1EAE2", "#8A5A2B", "#1E2321")),
            Triple(ThemeState(mode = ThemeMode.Dark, preset = "neon"), false, SplashColors("#120A18", "#D946EF", "#FFFFFF")),
            Triple(ThemeState(mode = ThemeMode.Light, preset = "neon"), false, SplashColors("#F3EAF6", "#A21CAF", "#1E2321")),
            Triple(ThemeState(mode = ThemeMode.Dark, preset = "emas"), false, SplashColors("#14120A", "#F5C542", "#FFFFFF")),
            Triple(ThemeState(mode = ThemeMode.Light, preset = "emas"), false, SplashColors("#F4EFDF", "#9A6B00", "#1E2321")),
            Triple(ThemeState(mode = ThemeMode.Dark, preset = "malam"), false, SplashColors("#0C0E1C", "#818CF8", "#FFFFFF")),
            Triple(ThemeState(mode = ThemeMode.Light, preset = "malam"), false, SplashColors("#EBECF7", "#4F46E5", "#1E2321")),
            Triple(ThemeState(mode = ThemeMode.Dark, preset = "batu"), false, SplashColors("#0F1215", "#94A3B8", "#FFFFFF")),
            Triple(ThemeState(mode = ThemeMode.Light, preset = "batu"), false, SplashColors("#E9ECEF", "#475569", "#1E2321")),
            Triple(ThemeState(mode = ThemeMode.Dark, preset = "amoled"), false, SplashColors("#000000", "#FFFFFF", "#FFFFFF")),
            Triple(ThemeState(mode = ThemeMode.Light, preset = "amoled"), false, SplashColors("#EEEEEE", "#111111", "#1E2321")),
            Triple(ThemeState(mode = ThemeMode.Dark, preset = CUSTOM_PRESET_ID, customAccent = "#1DB954", customBgDark = "#121212", customBgLight = "#ECEFEA"), false, SplashColors("#121212", "#1DB954", "#FFFFFF")),
            Triple(ThemeState(mode = ThemeMode.Light, preset = CUSTOM_PRESET_ID, customAccent = "#1DB954", customBgDark = "#121212", customBgLight = "#ECEFEA"), false, SplashColors("#ECEFEA", "#147E39", "#1E2321")),
            Triple(ThemeState(mode = ThemeMode.Dark, preset = CUSTOM_PRESET_ID, customAccent = "#FF0000", customBgDark = "#200000", customBgLight = "#FFEEEE"), false, SplashColors("#180808", "#FF0000", "#FFFFFF")),
            Triple(ThemeState(mode = ThemeMode.Light, preset = CUSTOM_PRESET_ID, customAccent = "#FF0000", customBgDark = "#200000", customBgLight = "#FFEEEE"), false, SplashColors("#FAEBEB", "#E00000", "#1E2321")),
            Triple(ThemeState(mode = ThemeMode.Dark, preset = CUSTOM_PRESET_ID, customAccent = "#00FFFF", customBgDark = "#001111", customBgLight = "#EEFFFF"), false, SplashColors("#040D0D", "#00FFFF", "#FFFFFF")),
            Triple(ThemeState(mode = ThemeMode.Light, preset = CUSTOM_PRESET_ID, customAccent = "#00FFFF", customBgDark = "#001111", customBgLight = "#EEFFFF"), false, SplashColors("#EBFAFA", "#008787", "#1E2321")),
            Triple(ThemeState(mode = ThemeMode.Dark, preset = CUSTOM_PRESET_ID, customAccent = "#FFFFFF", customBgDark = "#000000", customBgLight = "#FFFFFF"), false, SplashColors("#000000", "#FFFFFF", "#FFFFFF")),
            Triple(ThemeState(mode = ThemeMode.Light, preset = CUSTOM_PRESET_ID, customAccent = "#FFFFFF", customBgDark = "#000000", customBgLight = "#FFFFFF"), false, SplashColors("#F2F2F2", "#767676", "#1E2321")),
            Triple(ThemeState(mode = ThemeMode.Dark, preset = CUSTOM_PRESET_ID, customAccent = "#123456", customBgDark = "#0A0A20", customBgLight = "#E0E0F0"), false, SplashColors("#0A0A20", "#47627C", "#FFFFFF")),
            Triple(ThemeState(mode = ThemeMode.Light, preset = CUSTOM_PRESET_ID, customAccent = "#123456", customBgDark = "#0A0A20", customBgLight = "#E0E0F0"), false, SplashColors("#E0E0F0", "#123456", "#1E2321")),
            Triple(ThemeState(mode = ThemeMode.Dark, preset = CUSTOM_PRESET_ID, customAccent = "#F5C542", customBgDark = "#14120A", customBgLight = "#F4EFDF"), false, SplashColors("#14120A", "#F5C542", "#FFFFFF")),
            Triple(ThemeState(mode = ThemeMode.Light, preset = CUSTOM_PRESET_ID, customAccent = "#F5C542", customBgDark = "#14120A", customBgLight = "#F4EFDF"), false, SplashColors("#F4EFDF", "#816823", "#1E2321")),
            Triple(ThemeState(mode = ThemeMode.Dark, preset = CUSTOM_PRESET_ID, customAccent = "#808080", customBgDark = "#101010", customBgLight = "#F0F0F0"), false, SplashColors("#101010", "#808080", "#FFFFFF")),
            Triple(ThemeState(mode = ThemeMode.Light, preset = CUSTOM_PRESET_ID, customAccent = "#808080", customBgDark = "#101010", customBgLight = "#F0F0F0"), false, SplashColors("#F0F0F0", "#717171", "#1E2321")),
            Triple(ThemeState(mode = ThemeMode.Dark, preset = CUSTOM_PRESET_ID, customAccent = "#FF00FF", customBgDark = "#110011", customBgLight = "#FFEEFF"), false, SplashColors("#0D040D", "#FF00FF", "#FFFFFF")),
            Triple(ThemeState(mode = ThemeMode.Light, preset = CUSTOM_PRESET_ID, customAccent = "#FF00FF", customBgDark = "#110011", customBgLight = "#FFEEFF"), false, SplashColors("#FAEBFA", "#C500C5", "#1E2321")),
            )
        for ((state, systemLight, want) in cases) {
            assertEquals(want, splashColorsFor(state, systemLight), "splash untuk $state")
        }
    }

    @Test
    fun splashFollowsSystemOnlyInAutoMode() {
        val auto = ThemeState(mode = ThemeMode.Auto, preset = "hijau")
        assertEquals(splashColorsFor(ThemeState(mode = ThemeMode.Light, preset = "hijau"), false), splashColorsFor(auto, true))
        assertEquals(splashColorsFor(ThemeState(mode = ThemeMode.Dark, preset = "hijau"), false), splashColorsFor(auto, false))
        // Mode tetap tidak peduli sistem.
        val dark = ThemeState(mode = ThemeMode.Dark, preset = "hijau")
        assertEquals(splashColorsFor(dark, false), splashColorsFor(dark, true))
    }

    @Test
    fun splashIgnoresDynamicAccent() {
        val plain = ThemeState(preset = "biru")
        val dynamic = plain.copy(dynamicAccent = true)
        assertEquals(splashColorsFor(plain, false), splashColorsFor(dynamic, false))
    }

    @Test
    fun iconIdMatchesLegacy() {
        val cases =
            listOf(
            ThemeState(preset = CUSTOM_PRESET_ID, customAccent = "#1DB954") to "hijau",
            ThemeState(preset = CUSTOM_PRESET_ID, customAccent = "#FF0000") to "merah",
            ThemeState(preset = CUSTOM_PRESET_ID, customAccent = "#00FFFF") to "laut",
            ThemeState(preset = CUSTOM_PRESET_ID, customAccent = "#FFFFFF") to "amoled",
            ThemeState(preset = CUSTOM_PRESET_ID, customAccent = "#123456") to "hijau",
            ThemeState(preset = CUSTOM_PRESET_ID, customAccent = "#F5C542") to "emas",
            ThemeState(preset = CUSTOM_PRESET_ID, customAccent = "#808080") to "batu",
            ThemeState(preset = CUSTOM_PRESET_ID, customAccent = "#FF00FF") to "neon",
            ThemeState(preset = "verse") to "verse",
            ThemeState(preset = "hijau") to "hijau",
            ThemeState(preset = "biru") to "biru",
            ThemeState(preset = "ungu") to "ungu",
            ThemeState(preset = "mawar") to "mawar",
            ThemeState(preset = "oranye") to "oranye",
            ThemeState(preset = "laut") to "laut",
            ThemeState(preset = "merah") to "merah",
            ThemeState(preset = "hutan") to "hutan",
            ThemeState(preset = "sakura") to "sakura",
            ThemeState(preset = "kopi") to "kopi",
            ThemeState(preset = "neon") to "neon",
            ThemeState(preset = "emas") to "emas",
            ThemeState(preset = "malam") to "malam",
            ThemeState(preset = "batu") to "batu",
            ThemeState(preset = "amoled") to "amoled",
            )
        for ((state, want) in cases) {
            assertEquals(want, iconIdFor(state), "ikon untuk $state")
        }
    }

    @Test
    fun launcherIconsAreAllPresetsExceptVerse() {
        // K3 / D25-6: 16 preset -> 15 id; `verse` tidak punya ikon.
        assertEquals(15, LauncherIconIds.size)
        assertEquals(ThemePresets.map { it.id }.filter { it != "verse" }, LauncherIconIds)
        assertFalse("verse" in LauncherIconIds)
        assertTrue(ICON_DEFAULT_ID in LauncherIconIds)
        for (p in ThemePresets) assertEquals(p.id, iconIdFor(ThemeState(preset = p.id)))
    }

    @Test
    fun targetIconIsDefaultWhenNotFollowing() {
        val biru = ThemeState(preset = "biru")
        assertEquals(ICON_DEFAULT_ID, targetIconId(biru, follows = false))
        assertEquals("biru", targetIconId(biru, follows = true))
    }

    @Test
    fun iconPreferenceIsStoredApartFromTheme() {
        val mem = AppearanceMemStorage()
        val store = ThemeStore(mem)
        assertTrue(store.iconFollowsTheme) // bawaan: menyala
        store.setIconFollowsTheme(true)
        assertTrue(store.iconFollowsTheme)
        assertEquals("{\"icon\":true}", mem.map["musicverse:appearance:v1"])
        // Kunci tema tidak tersentuh: kode tema yang dibagikan tidak boleh menimpa pilihan ikon.
        assertFalse(mem.map.containsKey("musicverse:theme:v2"))
        assertTrue(ThemeStore(mem).iconFollowsTheme)
        store.applyCode(store.currentCode())
        assertTrue(store.iconFollowsTheme)
        store.setIconFollowsTheme(false)
        assertFalse(ThemeStore(mem).iconFollowsTheme)
    }

    @Test
    fun brokenIconPreferenceFallsBackToOff() {
        for (raw in listOf("", "bukan json", "[]", "{\"icon\":\"ya\"}", "{\"icon\":1}")) {
            val store = ThemeStore(AppearanceMemStorage(mutableMapOf("musicverse:appearance:v1" to raw)))
            assertFalse(store.iconFollowsTheme, raw)
        }
    }
}
