package com.musicverse.shared.designsystem

/** Mode tema pilihan pengguna (legacy `ThemeMode`). `Auto` mengikuti pengaturan gelap/terang sistem. */
enum class ThemeMode { Dark, Light, Auto }

/** Bentuk sudut (legacy `RadiusStyle`). [factor] = pengali radius (03 §4). `full` tidak ikut berubah. */
enum class RadiusStyle(val id: String, val factor: Float) {
    Sharp("tajam", 0.3f),
    Normal("normal", 1f),
    Round("bulat", 1.6f),
}

/** Gaya permukaan kartu/kolom (legacy `SurfaceStyle`, 03 §5). */
enum class SurfaceStyle(val id: String) {
    Solid("solid"),
    Glass("kaca"),
    Outline("garis"),
}

/** Skala seluruh UI (keputusan K1). [percent] dari legacy `TEXT_SCALE_PERCENT`. */
enum class TextScale(val id: String, val percent: Double) {
    Small("kecil", 93.75),
    Normal("normal", 100.0),
    Large("besar", 112.5),
    ;

    /** Pengali terhadap ukuran normal (0,9375 / 1 / 1,125). */
    val factor: Float get() = (percent / 100.0).toFloat()
}

/** Kekuatan cahaya latar; [alphaDark]/[alphaLight] dari legacy `GLOW_ALPHA`. */
enum class GlowLevel(val id: String, val alphaDark: Float, val alphaLight: Float) {
    Soft("lembut", 0.14f, 0.09f),
    Medium("sedang", 0.24f, 0.16f),
    Strong("kuat", 0.38f, 0.26f),
    ;

    fun alpha(mode: ResolvedMode): Float = if (mode == ResolvedMode.Light) alphaLight else alphaDark
}

/** Satu preset tema (legacy `ThemePreset`, 03 §2.3). Id lama (mis. `amoled`) dipertahankan agar data lama berlaku. */
data class ThemePreset(
    val id: String,
    val label: String,
    val accent: String,
    val accentLight: String,
    val bgDark: String,
    val bgLight: String,
)

const val CUSTOM_PRESET_ID = "kustom"

/** 16 preset legacy, urutan sama. `verse` = bawaan. */
val ThemePresets: List<ThemePreset> =
    listOf(
        ThemePreset("verse", "Verse", "#8B5CF6", "#6D3FE0", "#0B0B10", "#EEEDF5"),
        ThemePreset("hijau", "Green", "#1DB954", "#148A3F", "#121212", "#ECEFEA"),
        ThemePreset("biru", "Blue", "#4F8CFF", "#2F6FED", "#0E1420", "#EAEEF6"),
        ThemePreset("ungu", "Purple", "#A78BFA", "#7048E8", "#15111F", "#EFEDF7"),
        ThemePreset("mawar", "Rose", "#FF5C8A", "#E0336A", "#1A1115", "#F6ECEF"),
        ThemePreset("oranye", "Orange", "#FF9A3C", "#D9650B", "#17120D", "#F5EFE6"),
        ThemePreset("laut", "Ocean", "#22D3EE", "#0891B2", "#0B1618", "#E6F0F3"),
        ThemePreset("merah", "Crimson", "#762F43", "#783247", "#17151B", "#F1EDEF"),
        ThemePreset("hutan", "Forest", "#9BC53D", "#5C7F0F", "#10150E", "#EDF1E4"),
        ThemePreset("sakura", "Sakura", "#F9A8D4", "#C2417A", "#1A1217", "#F7EDF1"),
        ThemePreset("kopi", "Coffee", "#D4A373", "#8A5A2B", "#16110D", "#F1EAE2"),
        ThemePreset("neon", "Neon", "#D946EF", "#A21CAF", "#120A18", "#F3EAF6"),
        ThemePreset("emas", "Gold", "#F5C542", "#9A6B00", "#14120A", "#F4EFDF"),
        ThemePreset("malam", "Night", "#818CF8", "#4F46E5", "#0C0E1C", "#EBECF7"),
        ThemePreset("batu", "Stone", "#94A3B8", "#475569", "#0F1215", "#E9ECEF"),
        ThemePreset("amoled", "Mono", "#FFFFFF", "#111111", "#000000", "#EEEEEE"),
    )

/** Pengaturan tema (legacy `ThemeState`). Bawaan = `DEFAULT_STATE` legacy (03 §13.13). */
data class ThemeSettings(
    val mode: ThemeMode = ThemeMode.Dark,
    val preset: String = "amoled",
    val customAccent: String = "#762F43",
    val customBgDark: String = "#17151B",
    val customBgLight: String = "#F1EDEF",
    val radius: RadiusStyle = RadiusStyle.Normal,
    val dynamicAccent: Boolean = false,
    val glow: Boolean = true,
    val glowLevel: GlowLevel = GlowLevel.Strong,
    val surface: SurfaceStyle = SurfaceStyle.Solid,
    val textScale: TextScale = TextScale.Large,
)

/** Aksen dan latar dasar untuk pengaturan dan mode ini (legacy `resolveColors`). Preset tak dikenal = `verse`. */
fun resolveBaseColors(settings: ThemeSettings, mode: ResolvedMode): Pair<String, String> {
    if (settings.preset == CUSTOM_PRESET_ID) {
        val bg = if (mode == ResolvedMode.Light) settings.customBgLight else settings.customBgDark
        return settings.customAccent to bg
    }
    val p = ThemePresets.firstOrNull { it.id == settings.preset } ?: ThemePresets[0]
    return if (mode == ResolvedMode.Light) p.accentLight to p.bgLight else p.accent to p.bgDark
}

/**
 * Token final. [dynamicAccentHex] = warna sampul lagu aktif (bila ada); dipakai hanya bila
 * `settings.dynamicAccent` menyala, seperti `applyTheme` legacy.
 */
fun resolveTokens(settings: ThemeSettings, mode: ResolvedMode, dynamicAccentHex: String? = null): ThemeTokens {
    val (baseAccent, bg) = resolveBaseColors(settings, mode)
    val accent = if (settings.dynamicAccent && dynamicAccentHex != null) dynamicAccentHex else baseAccent
    return deriveTokens(accent, bg, mode)
}

/** Target sentuh dasar (dp fisik) di legacy: `h-11`/`w-11` = 2,75rem = 44 px pada skala normal (03 §7). */
const val BASE_TOUCH_TARGET_DP = 44f

/**
 * Keputusan D19-2 (menutup K1/03 §13.8): seluruh UI diskalakan lewat `Density` (kecil 0,9375 / normal 1 / besar
 * 1,125), jadi 44 dp "terskala" menyusut jadi 41,25 dp fisik pada skala Kecil. Agar target sentuh tidak pernah di
 * bawah [BASE_TOUCH_TARGET_DP] dp FISIK, ukuran minimum dalam dp terskala = 44 / min(1, faktor).
 * Skala Normal dan Besar tetap 44 dp terskala (46,5 dan 49,5 dp fisik, sama seperti legacy).
 */
fun minTouchTargetScaledDp(textScaleFactor: Float): Float {
    require(textScaleFactor > 0f) { "scale factor must be positive" }
    return BASE_TOUCH_TARGET_DP / if (textScaleFactor < 1f) textScaleFactor else 1f
}
