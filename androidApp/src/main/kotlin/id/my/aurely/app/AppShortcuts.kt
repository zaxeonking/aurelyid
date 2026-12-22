package id.my.aurely.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.DrawableCompat
import id.my.aurely.app.appearance.AppearancePrefs
import android.net.Uri
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat

internal object AppShortcuts {
    private const val ID_LIBRARY = "mv_library"
    private const val ID_SEARCH = "mv_search"

    fun publish(context: Context) {
        runCatching {
            val library = build(context, ID_LIBRARY, context.getString(R.string.shortcut_library), "aurely://library", R.drawable.ic_shortcut_library)
            val search = build(context, ID_SEARCH, context.getString(R.string.shortcut_search), "aurely://search", R.drawable.ic_shortcut_search)
            ShortcutManagerCompat.setDynamicShortcuts(context, listOf(library, search))
        }
    }

    private fun build(
        context: Context,
        id: String,
        label: String,
        link: String,
        icon: Int,
    ): ShortcutInfoCompat {
        val intent =
            Intent(Intent.ACTION_VIEW, Uri.parse(link))
                .setClass(context, MainActivity::class.java)
        return ShortcutInfoCompat.Builder(context, id)
            .setShortLabel(label)
            .setLongLabel(label)
            .setIcon(adaptiveIcon(context, icon))
            .setIntent(intent)
            .setRank(if (id == ID_LIBRARY) 0 else 1)
            .build()
    }

    private fun adaptiveIcon(
        context: Context,
        glyph: Int,
    ): IconCompat {
        val size = 432
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(AppearancePrefs.AMOLED_BG)
        val drawable = ContextCompat.getDrawable(context, glyph)?.mutate()
        if (drawable != null) {
            DrawableCompat.setTint(drawable, AppearancePrefs.notificationColor(context))
            val half = size * 30 / 108
            drawable.setBounds(size / 2 - half, size / 2 - half, size / 2 + half, size / 2 + half)
            drawable.draw(canvas)
        }
        return IconCompat.createWithAdaptiveBitmap(bitmap)
    }
}
