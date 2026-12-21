package com.musicverse.app.appearance

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color

/**
 * Tampilan native yang ikut tema (legacy `MainActivity.APPEARANCE_PREFS`): warna latar jendela terakhir dan ikon
 * peluncur yang sedang menyala. Dibaca SEBELUM Compose siap (latar jendela, layar "memulai ulang"), jadi cukup
 * SharedPreferences biasa, bukan penyimpanan tema.
 */
object AppearancePrefs {
    const val NAME = "musicverse_appearance"
    const val BG = "bg"
    const val ICON = "icon"

    /** Ikon yang sudah diminta tema tetapi belum dipasang (menunggu aplikasi ke latar belakang, lihat `LauncherIcons.schedule`). */
    const val ICON_PENDING = "icon_pending"
    const val ACCENT = "accent"

    /** Tema AMOLED (Mono): logo putih di atas hitam murni, sama dengan ikon aplikasi bawaan (`ic_launcher_amoled`). */
    const val AMOLED_FG = 0xFFFFFFFF.toInt()
    const val AMOLED_BG = 0xFF000000.toInt()

    /** Warna notifikasi + glif menu tahan-lama: selalu putih AMOLED (tidak ikut aksen tema), bukan abu-abu sistem. */
    @Suppress("UNUSED_PARAMETER")
    fun notificationColor(context: Context): Int = AMOLED_FG

    /** Latar bawaan = latar `Theme.MusicVerse` (`mv_icon_bg` #121212). */
    const val DEFAULT_BG = 0xFF121212.toInt()

    fun of(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    /** Warna latar tersimpan, atau null bila belum pernah ditulis (pembukaan pertama). */
    fun savedBg(context: Context): Int? {
        val prefs = of(context)
        return if (prefs.contains(BG)) prefs.getInt(BG, DEFAULT_BG) else null
    }

    /** [hex] = `#RRGGBB`; selain itu diabaikan. */
    fun saveBg(
        context: Context,
        hex: String,
    ) {
        val color = parseHex(hex) ?: return
        if (savedBg(context) == color) return
        of(context).edit().putInt(BG, color).apply()
    }

    /** Warna aksen tema terakhir (untuk warna notifikasi), atau null bila belum pernah ditulis. */
    fun savedAccent(context: Context): Int? {
        val prefs = of(context)
        return if (prefs.contains(ACCENT)) prefs.getInt(ACCENT, 0) else null
    }

    /** [hex] = `#RRGGBB`; selain itu diabaikan. */
    fun saveAccent(
        context: Context,
        hex: String,
    ) {
        val color = parseHex(hex) ?: return
        if (savedAccent(context) == color) return
        of(context).edit().putInt(ACCENT, color).apply()
    }

    internal fun parseHex(hex: String): Int? =
        if (HEX.matches(hex)) Color.parseColor(hex) else null

    private val HEX = Regex("^#[0-9a-fA-F]{6}$")
}
