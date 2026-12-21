package com.musicverse.shared.theme

/** Id preset untuk "Kustom": memakai warna pilihan sendiri (legacy `CUSTOM_ID`). */
const val CUSTOM_PRESET_ID: String = "kustom"

enum class ThemeMode(val id: String) { Dark("dark"), Light("light"), Auto("auto") }

/** Mode yang benar-benar berlaku ('Auto' sudah diselesaikan terhadap pengaturan sistem). */
enum class ResolvedMode { Dark, Light }

/** Faktor pengali radius sudut (legacy `RADIUS_FACTOR`). */
enum class RadiusStyle(val id: String, val factor: Double) {
    Tajam("tajam", 0.3),
    Normal("normal", 1.0),
    Bulat("bulat", 1.6),
}

/** Gaya permukaan kartu/kolom: solid (bawaan), kaca (tembus pandang + garis cahaya), garis (kerangka tipis). */
enum class SurfaceStyle(val id: String) { Solid("solid"), Kaca("kaca"), Garis("garis") }

/** Ukuran teks seluruh aplikasi, dalam persen terhadap ukuran normal (legacy `TEXT_SCALE_PERCENT`). */
enum class TextScale(val id: String, val percent: Double) {
    Kecil("kecil", 93.75),
    Normal("normal", 100.0),
    Besar("besar", 112.5),
}

/** Kekuatan cahaya latar; opasitas per tingkat untuk mode gelap dan terang (legacy `GLOW_ALPHA`). */
enum class GlowLevel(val id: String, val alphaDark: Double, val alphaLight: Double) {
    Lembut("lembut", 0.14, 0.09),
    Sedang("sedang", 0.24, 0.16),
    Kuat("kuat", 0.38, 0.26),
}

data class ThemePreset(
    val id: String,
    val label: String,
    /** Aksen di mode gelap. */
    val accent: String,
    /** Aksen di mode terang (lebih pekat supaya kontrasnya cukup di atas latar terang). */
    val accentLight: String,
    val bgDark: String,
    val bgLight: String,
)

/** Salinan `THEME_PRESETS` legacy (urutan dan nilai sama). Id 'amoled' (label Mono) dipertahankan agar pilihan lama tetap berlaku. */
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

/** Warna aksen cepat untuk tema Kustom (legacy `QUICK_ACCENTS`). */
val QuickAccents: List<String> =
    listOf("#762F43", "#1DB954", "#22D3EE", "#4F8CFF", "#6366F1", "#A78BFA", "#E879F9", "#FF5C8A", "#EF4444", "#FF9A3C", "#FACC15", "#A3E635", "#14B8A6")

const val MAX_SAVED_THEMES: Int = 6

/** Padanan `ThemeState` legacy. Selalu bernilai sah: bangun dari data luar lewat [ThemeState.fromRaw]. */
data class ThemeState(
    val mode: ThemeMode = ThemeMode.Dark,
    /** Id preset, atau [CUSTOM_PRESET_ID]. */
    val preset: String = "amoled",
    val customAccent: String = "#762F43",
    val customBgDark: String = "#17151B",
    val customBgLight: String = "#F1EDEF",
    val radius: RadiusStyle = RadiusStyle.Normal,
    /** Aksen aplikasi mengikuti warna sampul lagu yang sedang diputar. */
    val dynamicAccent: Boolean = false,
    /** Cahaya lembut warna aksen di bagian atas latar. */
    val glow: Boolean = true,
    val glowLevel: GlowLevel = GlowLevel.Kuat,
    val surface: SurfaceStyle = SurfaceStyle.Solid,
    val textScale: TextScale = TextScale.Besar,
) {
    val isCustom: Boolean get() = preset == CUSTOM_PRESET_ID

    fun toRaw(): Map<String, Any?> =
        linkedMapOf(
            "mode" to mode.id,
            "preset" to preset,
            "customAccent" to customAccent,
            "customBgDark" to customBgDark,
            "customBgLight" to customBgLight,
            "radius" to radius.id,
            "dynamicAccent" to dynamicAccent,
            "glow" to glow,
            "glowLevel" to glowLevel.id,
            "surface" to surface.id,
            "textScale" to textScale.id,
        )

    /** Menormalkan nilai (hex jadi huruf besar dan sah, id dikenal). */
    fun normalized(): ThemeState = fromRaw(toRaw())

    companion object {
        val Default = ThemeState()

        private val HEX = Regex("^#[0-9a-fA-F]{6}$")

        private fun hexOr(
            v: Any?,
            fallback: String,
        ): String = if (v is String && HEX.matches(v)) v.uppercase() else fallback

        /** Padanan `sanitize` legacy: nilai tak dikenal jatuh ke bawaan; kunci `customBg` (v1) dibaca sebagai latar gelap. */
        fun fromRaw(raw: Map<String, Any?>): ThemeState {
            val presetRaw = raw["preset"]
            val preset =
                if (presetRaw is String && (presetRaw == CUSTOM_PRESET_ID || ThemePresets.any { it.id == presetRaw })) presetRaw else Default.preset
            return ThemeState(
                mode = ThemeMode.entries.firstOrNull { it.id == raw["mode"] } ?: ThemeMode.Dark,
                preset = preset,
                customAccent = hexOr(raw["customAccent"], Default.customAccent),
                customBgDark = hexOr(raw["customBgDark"] ?: raw["customBg"], Default.customBgDark),
                customBgLight = hexOr(raw["customBgLight"], Default.customBgLight),
                radius = RadiusStyle.entries.firstOrNull { it.id == raw["radius"] } ?: RadiusStyle.Normal,
                dynamicAccent = raw["dynamicAccent"] == true,
                glow = raw["glow"] as? Boolean ?: Default.glow,
                glowLevel = GlowLevel.entries.firstOrNull { it.id == raw["glowLevel"] } ?: GlowLevel.Kuat,
                surface = SurfaceStyle.entries.firstOrNull { it.id == raw["surface"] } ?: Default.surface,
                textScale = TextScale.entries.firstOrNull { it.id == raw["textScale"] } ?: Default.textScale,
            )
        }
    }
}
