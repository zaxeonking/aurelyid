package com.musicverse.app.ui.recap

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.content.FileProvider
import com.musicverse.app.ui.player.backdrop
import com.musicverse.app.ui.player.loadCover
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.history.RecapPersona
import com.musicverse.shared.playerui.CARD_H
import com.musicverse.shared.playerui.CARD_W
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max
import kotlin.math.min

/** Satu baris lagu teratas di kartu: lagu (untuk sampul), judul, dan teks kecil di bawahnya ("Artis • 12x"). */
class RecapCardTrack(
    val track: Track,
    val subtitle: String,
)

/**
 * Semua teks sudah diterjemahkan oleh layar (kartu hanya menggambar), supaya bahasa mengikuti `strings.xml`.
 * [weekly] = 7 angka Senin..Minggu; [peakWeekday] = indeks hari tersibuk (disorot).
 */
class RecapCardInput(
    val persona: RecapPersona,
    val title: String,
    val rangeLabel: String,
    val plays: Int,
    val playsLabel: String,
    val durationText: String,
    val deltaText: String?,
    val deltaUp: Boolean,
    val personaGlyph: String,
    val personaLabel: String,
    val personaTitle: String,
    val personaDesc: String,
    val statsLine: List<String>,
    val tracksLabel: String,
    val tracks: List<RecapCardTrack>,
    val artistLabel: String,
    val artistName: String?,
    val artistShareText: String?,
    val weekly: List<Int>,
    val peakWeekday: Int?,
    val weekdayLabels: List<String>,
    val brand: String,
)

/**
 * Kartu rekap 9:16 (1080x1920) ala "wrapped": gradasi warna sesuai tipe pendengar, sampul lagu teratas diburamkan di
 * latar, cincin + titik dekoratif, angka putaran raksasa, panel tipe pendengar, tiga lagu teratas dengan sampul, artis
 * teratas, dan diagram batang 7 hari. Digambar di perangkat dengan Canvas (tanpa Compose), lalu dibagikan sebagai PNG.
 * Belum dilihat di perangkat **[?]**: ukuran/jarak disetel dari hitungan, perlu dinilai mata.
 */
suspend fun shareRecapCard(
    context: Context,
    input: RecapCardInput,
    chooserTitle: String,
): Boolean =
    withContext(Dispatchers.IO) {
        runCatching {
            val covers = coroutineScope { input.tracks.take(3).map { async { loadCover(it.track.coverUrl) } }.awaitAll() }
            val bitmap = renderRecapCard(input, covers)
            val dir = File(context.cacheDir, "share").apply { mkdirs() }
            dir.listFiles()?.forEach { it.delete() }
            val file = File(dir, "musicverse-rekap-${System.currentTimeMillis()}.png")
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
            // Otomatis simpan juga ke Galeri perangkat (gagal menyimpan tidak menggagalkan bagikan).
            val saved = com.musicverse.app.ui.saveImageToGallery(context, file, file.name)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.share", file)
            val send =
                Intent(Intent.ACTION_SEND).apply {
                    type = "image/png"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_TITLE, input.title)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            val chooser = Intent.createChooser(send, chooserTitle).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            withContext(Dispatchers.Main) {
                if (saved) android.widget.Toast.makeText(context, com.musicverse.app.R.string.share_saved_gallery, android.widget.Toast.LENGTH_SHORT).show()
                context.startActivity(chooser)
            }
            true
        }.getOrDefault(false)
    }

private class Palette(
    val from: Int,
    val mid: Int,
    val to: Int,
    val accent: Int,
)

private fun RecapPersona.palette(): Palette =
    when (this) {
        RecapPersona.Newcomer -> Palette(0xFF2B5876.toInt(), 0xFF3F5A8C.toInt(), 0xFF4E4376.toInt(), 0xFF8EE3C8.toInt())
        RecapPersona.Loyalist -> Palette(0xFFFF512F.toInt(), 0xFFEE3A63.toInt(), 0xFFB4177A.toInt(), 0xFFFFD36E.toInt())
        RecapPersona.NightOwl -> Palette(0xFF0F0C29.toInt(), 0xFF302B63.toInt(), 0xFF6A2C91.toInt(), 0xFF9AE6FF.toInt())
        RecapPersona.EarlyBird -> Palette(0xFFF7971E.toInt(), 0xFFFF7A3D.toInt(), 0xFFE0405A.toInt(), 0xFFFFF3B0.toInt())
        RecapPersona.Repeater -> Palette(0xFF5B0FD6.toInt(), 0xFF9B1FE0.toInt(), 0xFFE0229F.toInt(), 0xFFFFE66D.toInt())
        RecapPersona.Explorer -> Palette(0xFF0B8F86.toInt(), 0xFF0E6BA8.toInt(), 0xFF2A3FC4.toInt(), 0xFFC4FF8A.toInt())
        RecapPersona.Balanced -> Palette(0xFF2F6FDB.toInt(), 0xFF1F9BD6.toInt(), 0xFF22C1C3.toInt(), 0xFFFFE29A.toInt())
    }

private fun paint(
    size: Float,
    weight: String = "sans-serif-medium",
    color: Int = Color.WHITE,
    spacing: Float = 0f,
    align: Paint.Align = Paint.Align.LEFT,
) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    textSize = size
    typeface = Typeface.create(weight, Typeface.NORMAL)
    this.color = color
    letterSpacing = spacing
    textAlign = align
}

private fun ellipsize(
    text: String,
    p: Paint,
    maxWidth: Float,
): String {
    if (p.measureText(text) <= maxWidth) return text
    var end = text.length
    while (end > 1 && p.measureText(text.substring(0, end) + "…") > maxWidth) end--
    return text.substring(0, end).trimEnd() + "…"
}

/** Pecah per kata ke paling banyak [maxLines] baris; baris terakhir diberi elipsis bila teks masih sisa. */
private fun wrap(
    text: String,
    p: Paint,
    maxWidth: Float,
    maxLines: Int,
): List<String> {
    val lines = mutableListOf<String>()
    var cur = ""
    val words = text.split(' ')
    var i = 0
    while (i < words.size) {
        val next = if (cur.isEmpty()) words[i] else cur + " " + words[i]
        if (p.measureText(next) <= maxWidth || cur.isEmpty()) {
            cur = next
            i++
        } else {
            lines += cur
            cur = ""
            if (lines.size == maxLines) break
        }
    }
    if (lines.size < maxLines && cur.isNotEmpty()) lines += cur
    if (i < words.size && lines.isNotEmpty()) {
        val rest = (lines.last() + " " + words.drop(i).joinToString(" "))
        lines[lines.lastIndex] = ellipsize(rest, p, maxWidth)
    }
    return lines.take(maxLines)
}

private fun withAlpha(
    color: Int,
    alpha: Int,
): Int = Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))

private fun renderRecapCard(
    input: RecapCardInput,
    covers: List<Bitmap?>,
): Bitmap {
    val w = CARD_W.toFloat()
    val h = CARD_H.toFloat()
    val pal = input.persona.palette()
    val bmp = Bitmap.createBitmap(CARD_W, CARD_H, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val margin = 80f
    val inner = w - margin * 2

    // 1. Latar: gradasi diagonal tiga warna.
    c.drawRect(
        0f, 0f, w, h,
        Paint().apply { shader = LinearGradient(0f, 0f, w * 0.7f, h, intArrayOf(pal.from, pal.mid, pal.to), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP) },
    )
    // 2. Sampul lagu teratas, diburamkan, menyatu dengan warna (memberi rasa "milikmu").
    covers.firstOrNull()?.let { cv ->
        val bd = backdrop(cv, pal.from, pal.to)
        c.drawBitmap(bd, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = 85 })
        bd.recycle()
    }
    // 3. Cahaya: bulatan lembut aksen kiri bawah + putih kanan atas.
    c.drawCircle(60f, h - 260f, 620f, Paint().apply { shader = RadialGradient(60f, h - 260f, 620f, withAlpha(pal.accent, 110), Color.TRANSPARENT, Shader.TileMode.CLAMP) })
    c.drawCircle(w - 80f, 300f, 560f, Paint().apply { shader = RadialGradient(w - 80f, 300f, 560f, Color.argb(70, 255, 255, 255), Color.TRANSPARENT, Shader.TileMode.CLAMP) })
    // 4. Cincin konsentris (gema piringan hitam) di kanan atas.
    val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3f }
    for (i in 1..7) {
        ring.color = Color.argb(max(10, 60 - i * 7), 255, 255, 255)
        c.drawCircle(w - 60f, 330f, 120f + i * 95f, ring)
    }
    // 5. Pita diagonal tipis + titik-titik di kanan bawah.
    c.save()
    c.rotate(-18f, w / 2f, h / 2f)
    c.drawRect(-200f, 1180f, w + 200f, 1210f, Paint().apply { color = Color.argb(22, 255, 255, 255) })
    c.restore()
    val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(70, 255, 255, 255) }
    for (gx in 0 until 7) for (gy in 0 until 5) c.drawCircle(w - margin - gx * 34f, 1000f + gy * 34f, 5f, dot)

    // 6. Kepala: tanda equalizer + merek, lencana rentang di kanan.
    val bars = floatArrayOf(22f, 44f, 32f, 52f)
    val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pal.accent }
    bars.forEachIndexed { i, hh ->
        val x = margin + i * 17f
        c.drawRoundRect(RectF(x, 130f - hh, x + 10f, 130f), 5f, 5f, barPaint)
    }
    c.drawText(input.brand.uppercase(), margin + 4 * 17f + 20f, 128f, paint(38f, "sans-serif-medium", Color.WHITE, 0.28f))
    val rangePaint = paint(32f, "sans-serif-medium", Color.WHITE, 0.04f, Paint.Align.CENTER)
    val rangeW = rangePaint.measureText(input.rangeLabel) + 56f
    val pill = RectF(w - margin - rangeW, 82f, w - margin, 144f)
    c.drawRoundRect(pill, 31f, 31f, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3f; color = Color.argb(190, 255, 255, 255) })
    c.drawText(input.rangeLabel, pill.centerX(), pill.centerY() + 11f, rangePaint)

    // 7. Judul kecil + angka raksasa.
    c.drawText(input.title.uppercase(), margin, 300f, paint(40f, "sans-serif-medium", withAlpha(Color.WHITE, 215), 0.3f))
    val numText = input.plays.toString()
    val numPaint = paint(290f, "sans-serif-black", Color.WHITE, -0.04f)
    while (numPaint.measureText(numText) > inner && numPaint.textSize > 120f) numPaint.textSize -= 10f
    numPaint.setShadowLayer(36f, 0f, 14f, withAlpha(Color.BLACK, 90))
    val numBase = 300f + 40f + numPaint.textSize * 0.78f
    c.drawText(numText, margin - 6f, numBase, numPaint)
    c.drawText(input.playsLabel, margin + 2f, numBase + 78f, paint(60f, "sans-serif-medium", Color.WHITE, 0.01f))

    // Lencana waktu dengar (terisi aksen) di sisi kanan label "putaran".
    val durPaint = paint(40f, "sans-serif-black", withAlpha(Color.BLACK, 215), 0.0f, Paint.Align.CENTER)
    val durW = durPaint.measureText(input.durationText) + 64f
    val durY = numBase + 78f
    val durRect = RectF(w - margin - durW, durY - 54f, w - margin, durY + 14f)
    c.drawRoundRect(durRect, 34f, 34f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pal.accent })
    c.drawText(input.durationText, durRect.centerX(), durRect.centerY() + 14f, durPaint)

    // Perbandingan dengan periode sebelumnya.
    var y = numBase + 78f
    if (input.deltaText != null) {
        y += 70f
        val arrow = if (input.deltaUp) "▲" else "▼"
        val dp = paint(38f, "sans-serif-medium", if (input.deltaUp) Color.parseColor("#B9FFB0") else Color.parseColor("#FFC2B8"))
        c.drawText("$arrow  ${input.deltaText}", margin, y, dp)
    }

    // 8. Panel tipe pendengar (kaca).
    val panelTop = y + 50f
    val panel = RectF(margin, panelTop, w - margin, panelTop + 220f)
    c.drawRoundRect(
        panel, 44f, 44f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(panel.left, panel.top, panel.right, panel.bottom, Color.argb(70, 255, 255, 255), Color.argb(24, 255, 255, 255), Shader.TileMode.CLAMP)
        },
    )
    c.drawRoundRect(panel, 44f, 44f, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2.5f; color = Color.argb(60, 255, 255, 255) })
    // Lingkaran lencana + glyph emoji.
    val gcx = panel.left + 40f + 80f
    val gcy = panel.centerY()
    c.drawCircle(gcx, gcy, 80f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(Color.BLACK, 70) })
    c.drawCircle(gcx, gcy, 80f, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 4f; color = pal.accent })
    c.drawText(input.personaGlyph, gcx, gcy + 38f, paint(104f, "sans-serif", Color.WHITE, 0f, Paint.Align.CENTER))
    val tx = gcx + 80f + 40f
    val textW = panel.right - 36f - tx
    c.drawText(input.personaLabel.uppercase(), tx, panel.top + 62f, paint(28f, "sans-serif-medium", withAlpha(pal.accent, 255), 0.22f))
    val tp = paint(62f, "sans-serif-black", Color.WHITE, -0.01f)
    while (tp.measureText(input.personaTitle) > textW && tp.textSize > 38f) tp.textSize -= 2f
    c.drawText(input.personaTitle, tx, panel.top + 122f, tp)
    val dpaint = paint(31f, "sans-serif", withAlpha(Color.WHITE, 210))
    wrap(input.personaDesc, dpaint, textW, 2).forEachIndexed { i, line -> c.drawText(line, tx, panel.top + 168f + i * 38f, dpaint) }

    // 9. Baris angka ringkas: "128 lagu · 54 artis · 6 hari beruntun".
    var sy = panel.bottom + 64f
    val sp = paint(36f, "sans-serif-medium", Color.WHITE)
    var sx = margin
    input.statsLine.forEachIndexed { i, s ->
        if (i > 0) {
            c.drawCircle(sx + 22f, sy - 13f, 5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pal.accent })
            sx += 44f
        }
        c.drawText(s, sx, sy, sp)
        sx += sp.measureText(s)
    }

    // 10. Lagu teratas: nomor besar + sampul bersudut + judul.
    sy += 80f
    c.drawText(input.tracksLabel.uppercase(), margin, sy, paint(30f, "sans-serif-medium", pal.accent, 0.24f))
    var ry = sy + 30f
    input.tracks.take(3).forEachIndexed { i, t ->
        val rowH = 108f
        val cover = covers.getOrNull(i)
        val cover0 = RectF(margin + 84f, ry, margin + 84f + rowH, ry + rowH)
        c.drawText("${i + 1}", margin, ry + rowH / 2f + 30f, paint(76f, "sans-serif-black", if (i == 0) pal.accent else withAlpha(Color.WHITE, 120)))
        c.save()
        c.clipPath(Path().apply { addRoundRect(cover0, 24f, 24f, Path.Direction.CW) })
        if (cover != null) {
            c.drawBitmap(cover, null, cover0, Paint(Paint.FILTER_BITMAP_FLAG))
        } else {
            c.drawRect(cover0, Paint().apply { shader = LinearGradient(cover0.left, cover0.top, cover0.right, cover0.bottom, pal.mid, pal.to, Shader.TileMode.CLAMP) })
            c.drawText("♪", cover0.centerX(), cover0.centerY() + 26f, paint(78f, "sans-serif-medium", withAlpha(Color.WHITE, 140), 0f, Paint.Align.CENTER))
        }
        c.restore()
        if (i == 0) {
            c.drawRoundRect(cover0, 24f, 24f, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 4f; color = pal.accent })
        }
        val textX = cover0.right + 32f
        val maxW = w - margin - textX
        c.drawText(ellipsize(t.track.title, paint(46f, "sans-serif-medium"), maxW), textX, ry + rowH / 2f - 2f, paint(46f, "sans-serif-medium"))
        val sub = paint(32f, "sans-serif", withAlpha(Color.WHITE, 200))
        c.drawText(ellipsize(t.subtitle, sub, maxW), textX, ry + rowH / 2f + 40f, sub)
        ry += rowH + 18f
    }

    // 11. Artis teratas (kiri) + diagram batang 7 hari (kanan).
    val stripTop = ry + 56f
    val colW = (inner - 60f) / 2f
    if (input.artistName != null) {
        c.drawText(input.artistLabel.uppercase(), margin, stripTop, paint(30f, "sans-serif-medium", pal.accent, 0.24f))
        val ap = paint(58f, "sans-serif-black", Color.WHITE, -0.01f)
        val an = wrap(input.artistName, ap, colW, 2)
        an.forEachIndexed { i, line -> c.drawText(line, margin, stripTop + 70f + i * 66f, ap) }
        input.artistShareText?.let {
            c.drawText(ellipsize(it, paint(32f, "sans-serif", withAlpha(Color.WHITE, 205)), colW), margin, stripTop + 70f + an.size * 66f + 8f, paint(32f, "sans-serif", withAlpha(Color.WHITE, 205)))
        }
    }
    val chartLeft = margin + colW + 60f
    val chartBottom = stripTop + 128f
    val maxV = max(1, input.weekly.maxOrNull() ?: 1)
    val slot = colW / 7f
    val barW = min(34f, slot - 12f)
    input.weekly.take(7).forEachIndexed { i, v ->
        val bh = 16f + (v.toFloat() / maxV) * 96f
        val bx = chartLeft + i * slot + (slot - barW) / 2f
        val peak = i == input.peakWeekday
        c.drawRoundRect(
            RectF(bx, chartBottom - bh, bx + barW, chartBottom), barW / 2f, barW / 2f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (peak) pal.accent else withAlpha(Color.WHITE, 95) },
        )
        c.drawText(
            input.weekdayLabels.getOrElse(i) { "" }, bx + barW / 2f, chartBottom + 38f,
            paint(26f, "sans-serif-medium", if (peak) pal.accent else withAlpha(Color.WHITE, 170), 0f, Paint.Align.CENTER),
        )
    }

    // 12. Kaki: garis tipis + merek kecil di tengah.
    c.drawRect(margin, h - 112f, w - margin, h - 110f, Paint().apply { color = Color.argb(60, 255, 255, 255) })
    c.drawText("${input.brand} • ${input.title}", w / 2f, h - 60f, paint(28f, "sans-serif", withAlpha(Color.WHITE, 190), 0.06f, Paint.Align.CENTER))
    return bmp
}
