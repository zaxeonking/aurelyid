package com.musicverse.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.DrawableCompat
import com.musicverse.app.appearance.AppearancePrefs
import android.net.Uri
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat

/**
 * Menu tahan-lama pada ikon aplikasi di peluncur (App Shortcuts): "Library" dan "Search".
 *
 * Dinamis (bukan `shortcuts.xml` statis) karena shortcut statis butuh `targetPackage` literal, sedangkan build debug/dev memakai
 * `applicationIdSuffix = ".dev"`; di sini paket diambil dari [Context] jadi selalu cocok. Dipublikasikan ulang tiap proses mulai,
 * supaya label ikut bahasa terbaru. Tujuan = tautan dalam `musicverse://...` yang sudah ditangani `MainActivity.linkFrom`
 * (singleTask: app yang sudah berjalan menerimanya lewat `onNewIntent`). Rute hanya memilih layar.
 *
 * Warna ikon = tema AMOLED seperti ikon aplikasi bawaan: latar hitam, glif putih. Bitmap adaptif, jadi bentuk (bulat/squircle) mengikuti peluncur.
 */
internal object AppShortcuts {
    private const val ID_LIBRARY = "mv_library"
    private const val ID_SEARCH = "mv_search"

    fun publish(context: Context) {
        runCatching {
            val library = build(context, ID_LIBRARY, context.getString(R.string.shortcut_library), "musicverse://library", R.drawable.ic_shortcut_library)
            val search = build(context, ID_SEARCH, context.getString(R.string.shortcut_search), "musicverse://search", R.drawable.ic_shortcut_search)
            // Urutan di menu: rank kecil = paling dekat ikon. Batas sistem >= 4, jadi 2 aman.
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

    /** Latar penuh (108 dp) + glif di zona aman tengah, diwarnai seperti ikon aplikasi. */
    private fun adaptiveIcon(
        context: Context,
        glyph: Int,
    ): IconCompat {
        val size = 432 // 108 dp pada 4x
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(AppearancePrefs.AMOLED_BG)
        val drawable = ContextCompat.getDrawable(context, glyph)?.mutate()
        if (drawable != null) {
            DrawableCompat.setTint(drawable, AppearancePrefs.notificationColor(context))
            val half = size * 30 / 108 // glif 60 dp di tengah (zona aman 66 dp)
            drawable.setBounds(size / 2 - half, size / 2 - half, size / 2 + half, size / 2 + half)
            drawable.draw(canvas)
        }
        return IconCompat.createWithAdaptiveBitmap(bitmap)
    }
}
