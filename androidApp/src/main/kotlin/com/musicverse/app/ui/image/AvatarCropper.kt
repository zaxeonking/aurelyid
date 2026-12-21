package com.musicverse.app.ui.image

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvSpinner
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvLiquidGlass
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private const val MAX_ZOOM = 8f
private const val DECODE_SIDE = 2048
private const val OUT_SIDE = ProfileAvatarStore.STATIC_SIDE

/**
 * Editor foto profil layar penuh: geser untuk memilih bagian yang tampil, cubit / seret penggeser untuk zoom,
 * ketuk dua kali untuk zoom cepat, tombol putar 90 derajat. Hasil = JPEG persegi [OUT_SIDE] px lewat [onDone].
 * Bingkai bulat = bentuk foto profil di aplikasi.
 */
@Composable
fun AvatarCropDialog(
    uri: Uri,
    onCancel: () -> Unit,
    onDone: (ByteArray) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var source by remember(uri) { mutableStateOf<Bitmap?>(null) }
    var failed by remember(uri) { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }

    LaunchedEffect(uri) {
        val bmp = withContext(Dispatchers.IO) { decodeOriented(context, uri) }
        if (bmp == null) failed = true else source = bmp
    }

    Dialog(
        onDismissRequest = { if (!saving) onCancel() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val c = MvTheme.colors
        Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()) {
            BasicText(
                stringResource(R.string.avatar_crop_title),
                style = MvTheme.type.button.copy(color = Color.White, fontSize = 17.sp),
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
            )
            val bmp = source
            if (bmp == null) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    if (failed) {
                        BasicText(stringResource(R.string.acct_avatar_failed), style = MvTheme.type.caption.copy(color = Color.White))
                    } else {
                        MvSpinner(color = c.accent, size = 28.dp)
                    }
                }
                Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.Center) {
                    CropPill(stringResource(R.string.avatar_crop_cancel), onClick = onCancel)
                }
            } else {
                CropEditor(
                    bitmap = bmp,
                    saving = saving,
                    onRotate = { source = rotate90(bmp) },
                    onCancel = onCancel,
                    onSave = { rect ->
                        saving = true
                        scope.launch {
                            val bytes = withContext(Dispatchers.Default) { renderCrop(bmp, rect) }
                            if (bytes != null) onDone(bytes) else { saving = false; failed = true }
                        }
                    },
                )
            }
        }
    }
}

/** Kotak potong dalam piksel bitmap sumber. */
private data class CropRect(val left: Float, val top: Float, val size: Float)

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.CropEditor(
    bitmap: Bitmap,
    saving: Boolean,
    onRotate: () -> Unit,
    onCancel: () -> Unit,
    onSave: (CropRect) -> Unit,
) {
    val c = MvTheme.colors
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    val w = bitmap.width.toFloat()
    val h = bitmap.height.toFloat()
    // zoom = 1 -> sisi terpendek gambar pas dengan kotak potong. offset = geseran pusat gambar dari pusat kotak (px layar).
    var zoom by remember(bitmap) { mutableFloatStateOf(1f) }
    var offX by remember(bitmap) { mutableFloatStateOf(0f) }
    var offY by remember(bitmap) { mutableFloatStateOf(0f) }
    var cropSide by remember { mutableFloatStateOf(1f) }

    fun base() = cropSide / min(w, h)

    fun clamp() {
        val s = base() * zoom
        val maxX = max(0f, (w * s - cropSide) / 2f)
        val maxY = max(0f, (h * s - cropSide) / 2f)
        offX = offX.coerceIn(-maxX, maxX)
        offY = offY.coerceIn(-maxY, maxY)
    }

    fun zoomTo(newZoom: Float, focusX: Float = 0f, focusY: Float = 0f) {
        val z = newZoom.coerceIn(1f, MAX_ZOOM)
        val f = z / zoom
        // Titik di bawah fokus tetap diam saat zoom.
        offX = focusX - (focusX - offX) * f
        offY = focusY - (focusY - offY) * f
        zoom = z
        clamp()
    }

    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
        val boxW = constraints.maxWidth.toFloat()
        val boxH = constraints.maxHeight.toFloat()
        val side = min(boxW, boxH) - with(androidx.compose.ui.platform.LocalDensity.current) { 32.dp.toPx() }
        if (cropSide != side) {
            cropSide = side
            clamp()
        }
        Canvas(
            Modifier
                .fillMaxSize()
                .pointerInput(bitmap) {
                    detectTransformGestures { centroid, pan, gestureZoom, _ ->
                        val cx = centroid.x - boxW / 2f
                        val cy = centroid.y - boxH / 2f
                        offX += pan.x
                        offY += pan.y
                        zoomTo(zoom * gestureZoom, cx, cy)
                    }
                }
                .pointerInput(bitmap) {
                    detectTapGestures(onDoubleTap = { p ->
                        if (zoom > 1.01f) {
                            zoomTo(1f)
                        } else {
                            zoomTo(2.5f, p.x - boxW / 2f, p.y - boxH / 2f)
                        }
                    })
                },
        ) {
            val s = base() * zoom
            val dw = w * s
            val dh = h * s
            val cx = size.width / 2f
            val cy = size.height / 2f
            drawImage(
                image,
                dstOffset = IntOffset((cx + offX - dw / 2f).roundToInt(), (cy + offY - dh / 2f).roundToInt()),
                dstSize = IntSize(dw.roundToInt(), dh.roundToInt()),
            )
            val r = side / 2f
            val circle = Path().apply { addOval(androidx.compose.ui.geometry.Rect(cx - r, cy - r, cx + r, cy + r)) }
            // Gelapkan di luar lingkaran.
            val dim =
                Path().apply {
                    fillType = PathFillType.EvenOdd
                    addRect(androidx.compose.ui.geometry.Rect(0f, 0f, size.width, size.height))
                    addPath(circle)
                }
            drawPath(dim, Color.Black.copy(alpha = 0.62f))
            drawCircle(Color.White.copy(alpha = 0.9f), radius = r, center = Offset(cx, cy), style = Stroke(width = 2.dp.toPx()))
            // Garis bantu sepertiga di dalam lingkaran.
            clipPath(circle) {
                val g = Color.White.copy(alpha = 0.28f)
                val sw = 1.dp.toPx()
                for (i in 1..2) {
                    val t = side * i / 3f
                    drawLine(g, Offset(cx - r + t, cy - r), Offset(cx - r + t, cy + r), strokeWidth = sw)
                    drawLine(g, Offset(cx - r, cy - r + t), Offset(cx + r, cy - r + t), strokeWidth = sw)
                }
            }
        }
    }

    BasicText(
        stringResource(R.string.avatar_crop_hint),
        style = MvTheme.type.caption.copy(color = Color.White.copy(alpha = 0.7f)),
        modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 10.dp),
    )

    // Penggeser zoom.
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        BasicText("−", style = MvTheme.type.button.copy(color = Color.White, fontSize = 22.sp), modifier = Modifier.clickable { zoomTo(zoom / 1.25f) })
        ZoomSlider(
            fraction = ((zoom - 1f) / (MAX_ZOOM - 1f)).coerceIn(0f, 1f),
            onFraction = { zoomTo(1f + it * (MAX_ZOOM - 1f)) },
            modifier = Modifier.weight(1f),
            accent = c.accent,
        )
        BasicText("+", style = MvTheme.type.button.copy(color = Color.White, fontSize = 22.sp), modifier = Modifier.clickable { zoomTo(zoom * 1.25f) })
    }

    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CropPill(stringResource(R.string.avatar_crop_cancel), onClick = onCancel, enabled = !saving)
        CropPill(stringResource(R.string.avatar_crop_rotate), onClick = onRotate, enabled = !saving)
        CropPill(
            stringResource(R.string.avatar_crop_reset),
            onClick = { zoom = 1f; offX = 0f; offY = 0f },
            enabled = !saving,
        )
        CropPill(
            stringResource(R.string.avatar_crop_save),
            onClick = {
                val s = base() * zoom
                val size = cropSide / s
                val left = w / 2f - offX / s - size / 2f
                val top = h / 2f - offY / s - size / 2f
                onSave(CropRect(left.coerceIn(0f, max(0f, w - size)), top.coerceIn(0f, max(0f, h - size)), min(size, min(w, h))))
            },
            accent = true,
            enabled = !saving,
            loading = saving,
        )
    }
}

@Composable
private fun ZoomSlider(
    fraction: Float,
    onFraction: (Float) -> Unit,
    modifier: Modifier = Modifier,
    accent: Color,
) {
    var widthPx by remember { mutableFloatStateOf(1f) }
    Box(
        modifier
            .height(32.dp)
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { onFraction((it.x / widthPx).coerceIn(0f, 1f)) },
                    onDrag = { change, _ ->
                        change.consume()
                        onFraction((change.position.x / widthPx).coerceIn(0f, 1f))
                    },
                )
            }
            .pointerInput(Unit) { detectTapGestures { onFraction((it.x / widthPx).coerceIn(0f, 1f)) } },
        contentAlignment = Alignment.CenterStart,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            widthPx = size.width
            val y = size.height / 2f
            val pad = 10.dp.toPx()
            val x0 = pad
            val x1 = size.width - pad
            drawLine(Color.White.copy(alpha = 0.25f), Offset(x0, y), Offset(x1, y), strokeWidth = 3.dp.toPx())
            val tx = x0 + (x1 - x0) * fraction
            drawLine(accent, Offset(x0, y), Offset(tx, y), strokeWidth = 3.dp.toPx())
            drawCircle(Color.White, radius = 9.dp.toPx(), center = Offset(tx, y))
        }
    }
}

@Composable
private fun CropPill(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    accent: Boolean = false,
    loading: Boolean = false,
) {
    val c = MvTheme.colors
    Box(
        Modifier
            .mvLiquidGlass(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (loading) {
            MvSpinner(color = c.accent, size = 16.dp)
        } else {
            BasicText(
                text,
                style = MvTheme.type.button.copy(color = if (accent) c.accent else Color.White, fontSize = 14.sp),
                maxLines = 1,
            )
        }
    }
}

/** Decode [uri] (sisi terpanjang <= [DECODE_SIDE]) lalu putar sesuai EXIF supaya tegak seperti di galeri. */
private fun decodeOriented(
    context: Context,
    uri: Uri,
): Bitmap? =
    try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            null
        } else {
            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= DECODE_SIDE) sample *= 2
            val raw =
                context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
                }
            val degrees =
                context.contentResolver.openInputStream(uri)?.use {
                    when (android.media.ExifInterface(it).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1)) {
                        android.media.ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                        android.media.ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                        android.media.ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                        else -> 0f
                    }
                } ?: 0f
            if (raw == null) null else if (degrees == 0f) raw else rotate(raw, degrees)
        }
    } catch (e: Exception) {
        null
    }

private fun rotate(
    b: Bitmap,
    degrees: Float,
): Bitmap = Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(degrees) }, true)

private fun rotate90(b: Bitmap): Bitmap = rotate(b, 90f)

private fun renderCrop(
    src: Bitmap,
    r: CropRect,
): ByteArray? =
    try {
        val side = r.size.roundToInt().coerceIn(1, min(src.width, src.height))
        val left = r.left.roundToInt().coerceIn(0, src.width - side)
        val top = r.top.roundToInt().coerceIn(0, src.height - side)
        val square = Bitmap.createBitmap(src, left, top, side, side)
        val out = if (side > OUT_SIDE) Bitmap.createScaledBitmap(square, OUT_SIDE, OUT_SIDE, true) else square
        ByteArrayOutputStream().also { out.compress(Bitmap.CompressFormat.JPEG, 92, it) }.toByteArray()
    } catch (e: Exception) {
        null
    }
