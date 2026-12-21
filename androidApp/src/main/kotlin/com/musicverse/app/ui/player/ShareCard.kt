package com.musicverse.app.ui.player

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.content.FileProvider
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.home.fallbackCover
import com.musicverse.shared.playerui.CARD_BG_BLUR_RADIUS
import com.musicverse.shared.playerui.CARD_BG_ZOOM
import com.musicverse.shared.playerui.CARD_COVER
import com.musicverse.shared.playerui.CARD_COVER_X
import com.musicverse.shared.playerui.CARD_PANEL_RADIUS
import com.musicverse.shared.playerui.CARD_PANEL_W
import com.musicverse.shared.playerui.CARD_PANEL_X
import com.musicverse.shared.playerui.CARD_PANEL_Y
import com.musicverse.shared.playerui.CARD_COVER_RADIUS
import com.musicverse.shared.playerui.CARD_COVER_TIMEOUT_MS
import com.musicverse.shared.playerui.CARD_COVER_Y
import com.musicverse.shared.playerui.CARD_H
import com.musicverse.shared.playerui.CARD_W
import com.musicverse.shared.playerui.TextMeasure
import com.musicverse.shared.playerui.cardFileName
import com.musicverse.shared.playerui.isSafeCoverUrl
import com.musicverse.shared.playerui.layoutCardText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Kartu "Sedang diputar" (Fase 23.6, `shareCard.ts`): PNG 9:16 digambar di perangkat. Susunan dan pemecahan teks ada di
 * `shared/playerui/ShareCardLayout.kt` (dites); di sini hanya Canvas, pemuatan sampul, dan lembar bagikan.
 * Desain (Nov 2026): latar = sampul diperbesar + diburamkan, panel kaca berisi sampul + judul/artis rata kiri, merek di
 * bawah. Aksen = warna rata-rata sampul; font = Typeface sistem (font runtime Bricolage/DM Sans tidak dimuat di Canvas).
 */
suspend fun shareNowPlayingCard(
    context: Context,
    track: Track,
    title: String,
    chooserTitle: String,
    brand: String,
    label: String,
): Boolean =
    shareCardImage(
        context = context,
        cardTitle = track.title,
        cardSubtitle = track.artistText,
        seed = "${track.title}${track.album}",
        coverUrl = track.coverUrl,
        shareTitle = title,
        chooserTitle = chooserTitle,
        brand = brand,
        label = label,
    )

/** Gambar kartu (poster) untuk pratinjau di sheet bagikan: desain yang sama dengan yang dikirim. */
suspend fun buildCardBitmap(
    cardTitle: String,
    cardSubtitle: String,
    seed: String,
    coverUrl: String?,
    label: String,
    brand: String,
): Bitmap =
    withContext(Dispatchers.IO) {
        renderCard(cardTitle, cardSubtitle, seed, loadCover(coverUrl), label, brand)
    }

/** Render lalu bagikan kartu lewat menu bagikan sistem (lagu dan playlist memakai desain yang sama). */
suspend fun shareCardImage(
    context: Context,
    cardTitle: String,
    cardSubtitle: String,
    seed: String,
    coverUrl: String?,
    shareTitle: String,
    chooserTitle: String,
    brand: String,
    label: String,
    /** Teks yang ikut terkirim bersama gambar (biasanya pesan + tautan bagikan); null = gambar saja. */
    caption: String? = null,
): Boolean =
    withContext(Dispatchers.IO) {
        runCatching {
            val cover = loadCover(coverUrl)
            val bitmap = renderCard(cardTitle, cardSubtitle, seed, cover, label, brand)
            val dir = File(context.cacheDir, "share").apply { mkdirs() }
            // Berkas lama dibuang: tanpa itu cache bisa membengkak, dan nama unik mencegah gambar lama muncul.
            dir.listFiles()?.forEach { it.delete() }
            val file = File(dir, cardFileName(System.currentTimeMillis()))
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.share", file)
            val send =
                Intent(Intent.ACTION_SEND).apply {
                    type = "image/png"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_TITLE, shareTitle)
                    // Poster + tautan sekaligus: aplikasi tujuan yang mendukung akan memakai keterangan ini bersama gambar.
                    if (!caption.isNullOrBlank()) putExtra(Intent.EXTRA_TEXT, caption)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            val chooser = Intent.createChooser(send, chooserTitle).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            withContext(Dispatchers.Main) {
                context.startActivity(chooser)
            }
            true
        }.getOrDefault(false)
    }

internal fun loadCover(url: String?): Bitmap? {
    if (!isSafeCoverUrl(url)) return null
    return runCatching {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = CARD_COVER_TIMEOUT_MS
        conn.readTimeout = CARD_COVER_TIMEOUT_MS
        conn.inputStream.use { BitmapFactory.decodeStream(it) }
    }.getOrNull()
}

internal fun averageColor(b: Bitmap): Int {
    val s = Bitmap.createScaledBitmap(b, 1, 1, true)
    val c = s.getPixel(0, 0)
    s.recycle()
    return c
}

/** Box blur 3 lintasan (mendekati Gaussian) pada bitmap kecil; murni CPU supaya jalan di minSdk 23 (tanpa RenderEffect). */
private fun boxBlur(
    bmp: Bitmap,
    radius: Int,
) {
    val w = bmp.width
    val h = bmp.height
    var src = IntArray(w * h).also { bmp.getPixels(it, 0, w, 0, 0, w, h) }
    var dst = IntArray(w * h)
    val span = radius * 2 + 1

    fun pass(
        horizontal: Boolean,
    ) {
        val lines = if (horizontal) h else w
        val len = if (horizontal) w else h
        for (l in 0 until lines) {
            fun idx(i: Int) = if (horizontal) l * w + i.coerceIn(0, len - 1) else i.coerceIn(0, len - 1) * w + l
            var a = 0
            var r = 0
            var g = 0
            var b = 0
            for (i in -radius..radius) {
                val c = src[idx(i)]
                a += c ushr 24; r += (c shr 16) and 255; g += (c shr 8) and 255; b += c and 255
            }
            for (i in 0 until len) {
                val o = if (horizontal) l * w + i else i * w + l
                dst[o] = ((a / span) shl 24) or ((r / span) shl 16) or ((g / span) shl 8) or (b / span)
                val add = src[idx(i + radius + 1)]
                val sub = src[idx(i - radius)]
                a += (add ushr 24) - (sub ushr 24)
                r += ((add shr 16) and 255) - ((sub shr 16) and 255)
                g += ((add shr 8) and 255) - ((sub shr 8) and 255)
                b += (add and 255) - (sub and 255)
            }
        }
        val t = src; src = dst; dst = t
    }
    repeat(3) {
        pass(true)
        pass(false)
    }
    bmp.setPixels(src, 0, w, 0, 0, w, h)
}

/**
 * Latar kartu: sampul dipotong-tengah ke rasio kartu, diperbesar [CARD_BG_ZOOM], disaturasi sedikit, diburamkan di
 * resolusi 1/10 lalu direntangkan penuh (blur murah tapi halus). Tanpa sampul: gradien warna cadangan.
 */
internal fun backdrop(
    cover: Bitmap?,
    fromColor: Int,
    toColor: Int,
    outW: Int = CARD_W,
    outH: Int = CARD_H,
): Bitmap {
    val w = (outW / 10).coerceAtLeast(1)
    val h = (outH / 10).coerceAtLeast(1)
    val small = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val sc = Canvas(small)
    if (cover != null) {
        val scale = maxOf(w / cover.width.toFloat(), h / cover.height.toFloat()) * CARD_BG_ZOOM
        val sw = (w / scale).toInt().coerceAtLeast(1)
        val sh = (h / scale).toInt().coerceAtLeast(1)
        val left = ((cover.width - sw) / 2).coerceAtLeast(0)
        val top = ((cover.height - sh) / 2).coerceAtLeast(0)
        val paint =
            Paint(Paint.FILTER_BITMAP_FLAG).apply {
                colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(1.3f) })
            }
        sc.drawBitmap(cover, Rect(left, top, minOf(left + sw, cover.width), minOf(top + sh, cover.height)), Rect(0, 0, w, h), paint)
    } else {
        val g = Paint().apply { shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), fromColor, toColor, Shader.TileMode.CLAMP) }
        sc.drawRect(0f, 0f, w.toFloat(), h.toFloat(), g)
    }
    boxBlur(small, CARD_BG_BLUR_RADIUS)
    val full = Bitmap.createScaledBitmap(small, outW, outH, true)
    small.recycle()
    return full
}

private fun renderCard(
    cardTitle: String,
    cardSubtitle: String,
    seed: String,
    cover: Bitmap?,
    label: String,
    brand: String,
): Bitmap {
    val fb = fallbackCover(seed)
    val accent = cover?.let(::averageColor) ?: fb.from.toInt()
    val bmp = Bitmap.createBitmap(CARD_W, CARD_H, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val bg = backdrop(cover, fb.from.toInt(), fb.to.toInt())
    c.drawBitmap(bg, 0f, 0f, null)
    bg.recycle()
    // Peredam: lapisan gelap rata + gradien ke bawah, supaya teks putih selalu terbaca di sampul terang.
    c.drawColor(Color.argb(70, 0, 0, 0))
    c.drawRect(
        0f, 0f, CARD_W.toFloat(), CARD_H.toFloat(),
        Paint().apply {
            shader =
                LinearGradient(
                    0f, 0f, 0f, CARD_H.toFloat(),
                    intArrayOf(Color.argb(0, 0, 0, 0), Color.argb(0, 0, 0, 0), Color.argb(150, 0, 0, 0)),
                    floatArrayOf(0f, 0.45f, 1f),
                    Shader.TileMode.CLAMP,
                )
        },
    )

    fun text(
        size: Float,
        weight: String,
        color: Int,
        spacing: Float = 0f,
    ) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        typeface = Typeface.create(weight, Typeface.NORMAL)
        this.color = color
        letterSpacing = spacing
        textAlign = Paint.Align.LEFT
    }

    val titlePaint = text(84f, "sans-serif-medium", Color.WHITE, -0.02f)
    val artistPaint = text(46f, "sans-serif", Color.argb(215, 255, 255, 255), 0.02f)
    val layout =
        layoutCardText(
            TextMeasure { titlePaint.measureText(it) },
            TextMeasure { artistPaint.measureText(it) },
            cardTitle,
            cardSubtitle,
        )

    // Penanda atas (kiri sejajar panel).
    c.drawText(label, CARD_PANEL_X.toFloat() + 8f, 250f, text(34f, "sans-serif-medium", Color.argb(200, 255, 255, 255), 0.18f))

    // Panel kaca.
    val panel = RectF(CARD_PANEL_X.toFloat(), CARD_PANEL_Y.toFloat(), (CARD_PANEL_X + CARD_PANEL_W).toFloat(), layout.panelBottom.toFloat())
    val pr = CARD_PANEL_RADIUS.toFloat()
    c.drawRoundRect(
        panel, pr, pr,
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader =
                LinearGradient(
                    panel.left, panel.top, panel.right, panel.bottom,
                    Color.argb(64, 255, 255, 255), Color.argb(22, 255, 255, 255), Shader.TileMode.CLAMP,
                )
        },
    )
    c.drawRoundRect(
        panel, pr, pr,
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = Color.argb(46, 255, 255, 255)
        },
    )

    // Sampul.
    val cx = CARD_COVER_X.toFloat()
    val cy = CARD_COVER_Y.toFloat()
    val rect = RectF(cx, cy, cx + CARD_COVER, cy + CARD_COVER)
    val r = CARD_COVER_RADIUS.toFloat()
    val shadow =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#181818")
            setShadowLayer(70f, 0f, 28f, Color.argb(150, 0, 0, 0))
        }
    c.drawRoundRect(rect, r, r, shadow)
    c.save()
    c.clipPath(Path().apply { addRoundRect(rect, r, r, Path.Direction.CW) })
    if (cover != null) {
        c.drawBitmap(cover, null, rect, Paint(Paint.FILTER_BITMAP_FLAG))
    } else {
        val g = Paint().apply {
            shader = LinearGradient(cx, cy, cx + CARD_COVER, cy + CARD_COVER, fb.from.toInt(), fb.to.toInt(), Shader.TileMode.CLAMP)
        }
        c.drawRect(rect, g)
        val note = text(360f, "sans-serif-medium", Color.argb(77, 255, 255, 255))
        note.textAlign = Paint.Align.CENTER
        c.drawText("♪", cx + CARD_COVER / 2f, cy + CARD_COVER / 2f + 125f, note)
    }
    c.restore()

    // Teks (rata kiri, sejajar tepi sampul).
    val tx = cx
    layout.titleLines.forEachIndexed { i, line -> c.drawText(line, tx, layout.titleBaselines[i].toFloat(), titlePaint) }
    c.drawText(layout.artist, tx, layout.artistBaseline.toFloat(), artistPaint)

    // Merek: tanda equalizer kecil (warna aksen sampul, dicerahkan) + nama, di bawah panel.
    val brandY = CARD_H - 130f
    val bright = brighten(accent)
    val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bright }
    val heights = floatArrayOf(22f, 44f, 32f, 52f)
    val bx = CARD_PANEL_X.toFloat() + 8f
    heights.forEachIndexed { i, hh ->
        val x = bx + i * 18f
        c.drawRoundRect(RectF(x, brandY - hh + 8f, x + 10f, brandY + 8f), 5f, 5f, barPaint)
    }
    c.drawText(brand, bx + 4 * 18f + 18f, brandY + 4f, text(46f, "sans-serif-medium", Color.WHITE, -0.01f))
    return bmp
}

/** Warna aksen dinaikkan kecerahannya (rata-rata sampul sering kusam); tetap satu rona. */
internal fun brighten(color: Int): Int {
    val hsv = FloatArray(3)
    Color.colorToHSV(color, hsv)
    hsv[1] = hsv[1].coerceIn(0.35f, 0.85f)
    hsv[2] = maxOf(hsv[2], 0.9f)
    return Color.HSVToColor(hsv)
}
