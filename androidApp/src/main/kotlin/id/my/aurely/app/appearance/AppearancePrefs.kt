package id.my.aurely.app.appearance

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color

object AppearancePrefs {
    const val NAME = "aurely_appearance"
    const val BG = "bg"
    const val ICON = "icon"

    const val ICON_PENDING = "icon_pending"
    const val ACCENT = "accent"

    const val AMOLED_FG = 0xFFFFFFFF.toInt()
    const val AMOLED_BG = 0xFF000000.toInt()

    @Suppress("UNUSED_PARAMETER")
    fun notificationColor(context: Context): Int = AMOLED_FG

    const val DEFAULT_BG = 0xFF121212.toInt()

    fun of(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    fun savedBg(context: Context): Int? {
        val prefs = of(context)
        return if (prefs.contains(BG)) prefs.getInt(BG, DEFAULT_BG) else null
    }

    fun saveBg(
        context: Context,
        hex: String,
    ) {
        val color = parseHex(hex) ?: return
        if (savedBg(context) == color) return
        of(context).edit().putInt(BG, color).apply()
    }

    fun savedAccent(context: Context): Int? {
        val prefs = of(context)
        return if (prefs.contains(ACCENT)) prefs.getInt(ACCENT, 0) else null
    }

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
