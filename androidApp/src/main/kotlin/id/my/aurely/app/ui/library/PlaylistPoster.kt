package id.my.aurely.app.ui.library

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import id.my.aurely.app.ui.player.backdrop
import id.my.aurely.app.ui.player.loadCover
import id.my.aurely.shared.home.fallbackCover
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

internal enum class PosterBackdrop {
    BlurredCover,

    Paper,
}

internal val POSTER_BACKDROP: PosterBackdrop = PosterBackdrop.BlurredCover

internal const val POSTER_W = 1200
internal const val POSTER_H = 630
private const val POSTER_SCALE = 2
private const val CENTER_SIZE = 330f
private const val SIDE_SIZE = 290f
private const val SIDE_DX = 215f
private const val SIDE_DY = 28f
private const val SIDE_ROTATION = 9f
private const val COVER_TOP = 56f
private const val COVER_RADIUS = 36f
private const val TITLE_BASELINE = 492f
private const val COUNT_BASELINE = 548f
private const val TEXT_MAX_W = 1020f

suspend fun buildPlaylistPoster(
    title: String,
    countLine: String,
    seed: String,
    covers: List<String>,
): Bitmap =
    withContext(Dispatchers.IO) {
        val byUrl =
            coroutineScope {
                covers.take(3).distinct().map { u -> async { u to loadCover(u) } }.awaitAll().toMap()
            }
        val loaded = (0 until 3).map { i -> covers.getOrNull(i)?.let { byUrl[it] } }
        val ok = loaded.filterNotNull()
        val filled = if (ok.isEmpty()) loaded else loaded.mapIndexed { i, b -> b ?: ok[i % ok.size] }
        renderPlaylistPoster(title, countLine, seed, filled)
    }

private fun renderPlaylistPoster(
    title: String,
    countLine: String,
    seed: String,
    covers: List<Bitmap?>,
): Bitmap {
    val bmp = Bitmap.createBitmap(POSTER_W * POSTER_SCALE, POSTER_H * POSTER_SCALE, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val fb = fallbackCover(seed)
    val dark = POSTER_BACKDROP == PosterBackdrop.BlurredCover

    if (dark) {
        val bg = backdrop(covers.firstOrNull(), fb.from.toInt(), fb.to.toInt(), bmp.width, bmp.height)
        c.drawBitmap(bg, 0f, 0f, null)
        bg.recycle()
        c.drawColor(Color.argb(95, 0, 0, 0))
    } else {
        c.drawRect(
            0f, 0f, bmp.width.toFloat(), bmp.height.toFloat(),
            Paint().apply {
                shader =
                    LinearGradient(
                        0f, 0f, 0f, bmp.height.toFloat(),
                        Color.parseColor("#FFFFFF"), Color.parseColor("#D2D2D2"), Shader.TileMode.CLAMP,
                    )
            },
        )
    }
    c.scale(POSTER_SCALE.toFloat(), POSTER_SCALE.toFloat())

    val cx = POSTER_W / 2f
    val cyCenter = COVER_TOP + CENTER_SIZE / 2f
    val cySide = COVER_TOP + SIDE_DY + SIDE_SIZE / 2f

    drawCover(c, covers.getOrNull(1), "$seed-b", cx - SIDE_DX, cySide, SIDE_SIZE, -SIDE_ROTATION)
    drawCover(c, covers.getOrNull(2), "$seed-c", cx + SIDE_DX, cySide, SIDE_SIZE, SIDE_ROTATION)
    drawCover(c, covers.getOrNull(0), seed, cx, cyCenter, CENTER_SIZE, 0f)

    val ink = if (dark) Color.WHITE else Color.parseColor("#111111")
    val inkSoft = if (dark) Color.argb(205, 255, 255, 255) else Color.parseColor("#555555")
    val titlePaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 50f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            color = ink
            letterSpacing = -0.02f
            textAlign = Paint.Align.CENTER
        }
    val countPaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 32f
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
            color = inkSoft
            textAlign = Paint.Align.CENTER
        }
    c.drawText(ellipsize(title, titlePaint, TEXT_MAX_W), cx, TITLE_BASELINE, titlePaint)
    c.drawText(countLine, cx, COUNT_BASELINE, countPaint)
    return bmp
}

private fun drawCover(
    c: Canvas,
    cover: Bitmap?,
    seed: String,
    centerX: Float,
    centerY: Float,
    size: Float,
    rotation: Float,
) {
    val half = size / 2f
    val rect = RectF(centerX - half, centerY - half, centerX + half, centerY + half)
    c.save()
    c.rotate(rotation, centerX, centerY)
    c.drawRoundRect(
        rect, COVER_RADIUS, COVER_RADIUS,
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#181818")
            setShadowLayer(34f, 0f, 14f, Color.argb(120, 0, 0, 0))
        },
    )
    c.save()
    c.clipPath(Path().apply { addRoundRect(rect, COVER_RADIUS, COVER_RADIUS, Path.Direction.CW) })
    if (cover != null) {
        c.drawBitmap(cover, null, rect, Paint(Paint.FILTER_BITMAP_FLAG))
    } else {
        val fb = fallbackCover(seed)
        c.drawRect(
            rect,
            Paint().apply { shader = LinearGradient(rect.left, rect.top, rect.right, rect.bottom, fb.from.toInt(), fb.to.toInt(), Shader.TileMode.CLAMP) },
        )
        val note =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = size * 0.46f
                color = Color.argb(77, 255, 255, 255)
                textAlign = Paint.Align.CENTER
            }
        c.drawText("♪", centerX, centerY + size * 0.16f, note)
    }
    c.restore()
    c.restore()
}

private fun ellipsize(
    text: String,
    paint: Paint,
    maxWidth: Float,
): String {
    if (paint.measureText(text) <= maxWidth) return text
    var end = text.length
    while (end > 1 && paint.measureText(text.substring(0, end).trimEnd() + "…") > maxWidth) end--
    return text.substring(0, end).trimEnd() + "…"
}
