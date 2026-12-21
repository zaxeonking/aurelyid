package com.musicverse.app.designsystem

import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/** Celah antara bar status dan pil notifikasi. */
private val NOTICE_GAP_BELOW_STATUS = 14.dp

/** Lama animasi keluar [MvSlideUp] (220 ms) + sedikit cadangan, sebelum jendela notifikasi dilepas. */
private const val EXIT_GRACE_MS = 320L

/** Menaruh jendela di tengah-atas LAYAR (bukan di dalam halaman), tepat di bawah bar status. */
private class TopCenterPosition(
    private val topPx: Int,
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset = IntOffset((windowSize.width - popupContentSize.width) / 2, topPx)
}

/**
 * Notifikasi sukses/info yang turun dari atas layar, di bawah bar status (tidak menimpa jam/ikon), di atas
 * SEMUA lapisan (daftar, dok pemutar, sheet), tidak menutupi tata letak halaman, dan tidak menangkap sentuhan di luar
 * pil. Dipakai menggantikan toast bawah-halaman yang tersangkut di tengah layar. [value] `null` = tidak ada pesan;
 * isi terakhir tetap tergambar selama animasi keluar. Penutupan otomatis tetap tugas pemanggil (lihat `NoticeBar`).
 *
 * Gestur: pil bisa disapu ke ATAS (atau ke kiri/kanan) untuk menutupnya. Ia mengikuti jari; dilepas melewati jarak
 * ambang atau dengan lemparan cepat = meluncur keluar lalu [onDismiss] dipanggil (pemanggil mengosongkan [value]-nya);
 * kurang jauh = memantul kembali. Tanpa [onDismiss], pil tetap disembunyikan sampai [value] berganti.
 */
@Composable
fun <T : Any> MvTopNotice(
    value: T?,
    onDismiss: (() -> Unit)? = null,
    content: @Composable (T) -> Unit,
) {
    var windowAlive by remember { mutableStateOf(false) }
    // Disapu pengguna: sembunyikan sampai pesan berganti / dikosongkan pemanggil.
    var swiped by remember { mutableStateOf(false) }
    LaunchedEffect(value) { swiped = false }
    LaunchedEffect(value != null) {
        if (value != null) {
            windowAlive = true
        } else {
            delay(EXIT_GRACE_MS)
            windowAlive = false
        }
    }
    if (!windowAlive) return

    // Turun DI BAWAH bar status (jam/ikon) + celah kecil, bukan menimpa bar status di sekitar kamera.
    val density = LocalDensity.current
    val statusTopPx = WindowInsets.statusBars.getTop(density)
    val topPx = statusTopPx + with(density) { NOTICE_GAP_BELOW_STATUS.roundToPx() }
    val position = remember(topPx) { TopCenterPosition(topPx) }
    Popup(
        popupPositionProvider = position,
        properties = PopupProperties(focusable = false, clippingEnabled = false),
    ) {
        // Frame pertama tanpa isi supaya animasi MASUK (turun dari atas) ikut berjalan.
        var entered by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { entered = true }
        SwipeToDismissBox(
            resetKey = value,
            onDismissed = {
                swiped = true
                onDismiss?.invoke()
            },
        ) {
            MvPresence(if (entered && !swiped) value else null, fromTop = true) { v -> content(v) }
        }
    }
}

/** Pil gelap bergaya "pulau kamera": hitam pekat di semua tema supaya menyatu dengan lubang kamera. */
@Composable
fun MvNoticePill(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    val shape = RoundedCornerShape(50)
    Row(
        modifier =
            modifier
                .widthIn(max = 360.dp)
                .clip(shape)
                .background(Color(0xFF0B0B0D))
                .border(1.dp, MvTheme.colors.line, shape)
                .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Pil selalu gelap: Bloub berwarna aksen tema yang dicerahkan (tetap terbaca di latar gelap), mata sewarna pil,
        // titik komplemen aksen = ada kabar.
        Bloub(
            BloubMood.Notify,
            size = 24.dp,
            body = androidx.compose.ui.graphics.lerp(MvTheme.colors.accent, Color.White, 0.55f),
            eye = Color(0xFF0B0B0D),
        )
        content()
    }
}

/** Pil berisi satu baris pesan (toast teks biasa). */
@Composable
fun MvToastPill(
    text: String,
    modifier: Modifier = Modifier,
) {
    MvNoticePill(modifier) {
        BasicText(
            text,
            style = MvTheme.type.bodyMedium.copy(color = Color.White),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private const val FLING_OUT_MS = 180

/**
 * Pembungkus gestur sapu-untuk-tutup. Atas = tutup; kiri/kanan = tutup; bawah ditahan (karet) supaya pil tidak ikut turun jauh.
 * [resetKey] berganti (pesan baru) = posisi dikembalikan ke asal. Tidak memakai Animatable: posisi jari ditulis langsung
 * ke state, dan hanya penyelesaian (pantul / luncur keluar) yang dianimasikan.
 */
@Composable
private fun SwipeToDismissBox(
    resetKey: Any?,
    onDismissed: () -> Unit,
    content: @Composable () -> Unit,
) {
    var dragX by remember { mutableFloatStateOf(0f) }
    var dragY by remember { mutableFloatStateOf(0f) }
    var fade by remember { mutableFloatStateOf(1f) }
    var leaving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val dismissPx = with(density) { 40.dp.toPx() }
    val flingPx = with(density) { 700.dp.toPx() } // px per detik
    val rubberMax = with(density) { 12.dp.toPx() }

    LaunchedEffect(resetKey) {
        dragX = 0f
        dragY = 0f
        fade = 1f
        leaving = false
    }

    fun settleBack() {
        scope.launch {
            val fx = dragX
            val fy = dragY
            animate(0f, 1f, animationSpec = spring(dampingRatio = 0.8f, stiffness = 380f)) { t, _ ->
                dragX = fx * (1f - t)
                dragY = fy * (1f - t)
            }
        }
    }

    fun flingOut(
        toX: Float,
        toY: Float,
    ) {
        leaving = true
        scope.launch {
            val fx = dragX
            val fy = dragY
            animate(0f, 1f, animationSpec = tween(FLING_OUT_MS, easing = FastOutLinearInEasing)) { t, _ ->
                dragX = fx + (toX - fx) * t
                dragY = fy + (toY - fy) * t
                fade = 1f - t
            }
            onDismissed()
        }
    }

    Box(
        Modifier
            .semantics { dismiss { onDismissed(); true } }
            .pointerInput(Unit) {
                val tracker = VelocityTracker()
                detectDragGestures(
                    onDragStart = { if (!leaving) tracker.resetTracking() },
                    onDragEnd = {
                        if (leaving) return@detectDragGestures
                        val v = tracker.calculateVelocity()
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        val h = size.height.toFloat().coerceAtLeast(1f)
                        when {
                            dragY < -dismissPx || (v.y < -flingPx && dragY < 0f) ->
                                flingOut(dragX, -(h + dismissPx * 2f))
                            abs(dragX) > dismissPx * 1.5f || (abs(v.x) > flingPx && dragX * v.x > 0f) ->
                                flingOut(if (dragX >= 0f) w * 1.2f else -w * 1.2f, dragY)
                            else -> settleBack()
                        }
                    },
                    onDragCancel = { if (!leaving) settleBack() },
                    onDrag = { change, delta ->
                        if (leaving) return@detectDragGestures
                        change.consume()
                        tracker.addPosition(change.uptimeMillis, change.position)
                        dragX += delta.x
                        dragY =
                            if (delta.y > 0f && dragY >= 0f) {
                                (dragY + delta.y * 0.2f).coerceAtMost(rubberMax)
                            } else {
                                (dragY + delta.y).coerceAtMost(rubberMax)
                            }
                    },
                )
            }
            .graphicsLayer {
                translationX = dragX
                translationY = dragY
                alpha = fade
            },
    ) {
        content()
    }
}
