package id.my.aurely.app.designsystem

import android.content.Context
import java.io.IOException

internal class FontPreset(
    val id: String,
    val label: String,
    val family: String,
) {
    val assetPath: String get() = "fonts/$id.ttf"
}

internal val FONT_PRESETS: List<FontPreset> =
    listOf(
        FontPreset("montserrat", "Montserrat", "Montserrat"),
        FontPreset("outfit", "Outfit", "Outfit"),
        FontPreset("instrument_sans", "Instrument Sans", "Instrument Sans"),
        FontPreset("bitter", "Bitter", "Bitter"),
        FontPreset("gelasio", "Gelasio", "Gelasio"),
        FontPreset("lora", "Lora", "Lora"),
        FontPreset("crimson_text", "Crimson Text", "Crimson Text"),
        FontPreset("jetbrains_mono", "JetBrains Mono", "JetBrains Mono"),
        FontPreset("comic_relief", "Comic Relief", "Comic Relief"),
    )

internal class AssetFontReader(context: Context) {
    private val assets = context.applicationContext.assets

    fun read(preset: FontPreset): FontPick? =
        try {
            val bytes = assets.open(preset.assetPath).use { it.readBytes() }
            if (bytes.isEmpty()) null else FontPick(bytes, preset.label)
        } catch (e: IOException) {
            null
        }
}
