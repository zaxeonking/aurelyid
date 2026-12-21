package com.musicverse.app.designsystem

import android.content.Context
import java.io.IOException

/**
 * Font bawaan yang DISEDIAKAN aplikasi untuk menu Font > Custom (berkas di `assets/fonts`, semuanya SIL OFL 1.1;
 * teks lisensi di `assets/licenses/<id>-OFL.txt`). Dipilih lewat jalur impor yang sama dengan berkas pilihan pengguna
 * (`CustomFontManager.importFont`), jadi pemeriksaan, penyalinan, dan "atur ulang" tidak berbeda.
 *
 * [family] = awalan nama keluarga di tabel nama font, dipakai menandai preset yang sedang aktif.
 */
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

/** Membaca font bawaan dari `assets`. Blokir: panggil dari `Dispatchers.IO`. null = berkas tidak ada/tak terbaca. */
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
