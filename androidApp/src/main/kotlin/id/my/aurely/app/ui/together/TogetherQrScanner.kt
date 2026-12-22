package id.my.aurely.app.ui.together

import android.Manifest
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import id.my.aurely.app.R
import id.my.aurely.app.designsystem.MvButton
import id.my.aurely.app.designsystem.MvButtonVariant
import id.my.aurely.app.designsystem.MvIcon
import id.my.aurely.app.designsystem.MvIcons
import id.my.aurely.app.designsystem.MvLoadingDots
import id.my.aurely.app.designsystem.MvTheme
import id.my.aurely.app.designsystem.mvStrokeIcon
import id.my.aurely.app.ui.friends.decodeQr
import id.my.aurely.shared.together.normalizeRoomCode
import id.my.aurely.shared.together.parseTogetherLink
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.delay

/** Ikon kecil "QR" (tiga sudut pemindai + titik data) untuk tombol Scan. */
internal val TogetherQrIcon =
    mvStrokeIcon(
        "TogetherQr",
        "M4 4 H10 V10 H4 Z M14 4 H20 V10 H14 Z M4 14 H10 V20 H4 Z M14 14 H16 V16 H14 Z M18 14 H20 V16 H18 Z M14 18 H16 V20 H14 Z M18 18 H20 V20 H18 Z",
    )

/** Kode room dari isi QR: tautan undangan Aurely atau kode 6 karakter apa adanya. Isi lain (QR acak) = null. */
internal fun roomCodeFromQr(text: String): String? = parseTogetherLink(text) ?: normalizeRoomCode(text.trim())

/**
 * Layar penuh pemindai QR Listen Together dengan tampilan sendiri (bukan pemindai sistem). Dua tahap dalam SATU dialog:
 *  1. [joiningCode] == null: kamera + bingkai sudut + garis pindai. Bila QR berisi kode room, [onScanned] dipanggil sekali.
 *  2. [joiningCode] != null: kamera sudah mati, layar baru menempelkan kode huruf demi huruf + tiga titik memuat.
 *     Yang benar-benar masuk ke room adalah pemanggil (lihat `StartPage`); dialog hilang sendiri saat halaman berganti.
 * Bingkai kamera hanya dianalisis di perangkat (ZXing), tidak disimpan/diunggah.
 */
@Composable
internal fun TogetherQrJoinDialog(
    joiningCode: String?,
    onScanned: (String) -> Unit,
    onClose: () -> Unit,
) {
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false, decorFitsSystemWindows = false),
    ) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            Crossfade(targetState = joiningCode, label = "qrStage") { code ->
                if (code == null) ScannerStage(onScanned = onScanned, onClose = onClose) else JoiningStage(code = code, onCancel = onClose)
            }
        }
    }
}

// ============================================================================================ tahap 1: pemindai

@Composable
private fun ScannerStage(
    onScanned: (String) -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    var asked by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted = ok
        asked = true
    }
    LaunchedEffect(Unit) { if (!granted) launcher.launch(Manifest.permission.CAMERA) }

    var camera by remember { mutableStateOf<Camera?>(null) }
    var cameraFailed by remember { mutableStateOf(false) }
    var torchOn by remember { mutableStateOf(false) }
    var invalidUntil by remember { mutableStateOf(0L) }
    var now by remember { mutableStateOf(SystemClock.elapsedRealtime()) }
    // Satu kali saja: bingkai berikutnya yang masih memuat QR yang sama tidak memanggil lagi.
    val done = remember { AtomicBoolean(false) }

    val handleText: (String) -> Unit = handle@{ text ->
        if (done.get()) return@handle
        val code = roomCodeFromQr(text)
        if (code != null) {
            if (done.compareAndSet(false, true)) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onScanned(code)
            }
        } else {
            val t = SystemClock.elapsedRealtime()
            if (t >= invalidUntil) invalidUntil = t + INVALID_HINT_MS
        }
    }
    // QR dari galeri: gambar tanpa QR diteruskan sebagai teks kosong supaya muncul petunjuk "bukan QR room".
    val gallery =
        rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) handleText(decodeQr(context, uri).orEmpty())
        }
    // Petunjuk "bukan QR room" hilang sendiri.
    LaunchedEffect(invalidUntil) {
        if (invalidUntil == 0L) return@LaunchedEffect
        now = SystemClock.elapsedRealtime()
        delay((invalidUntil - now).coerceAtLeast(0L))
        now = SystemClock.elapsedRealtime()
    }
    val showInvalid = invalidUntil > now

    Box(Modifier.fillMaxSize()) {
        if (granted) {
            CameraPreview(
                onText = handleText,
                onCamera = { camera = it },
                onFailed = { cameraFailed = true },
            )
        }
        ScanOverlay(active = granted && !cameraFailed)

        // ---- bilah atas: tutup (kiri) + flash (kanan)
        Row(
            Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            ScannerChip(onClick = onClose, description = stringResource(R.string.together_scan_close)) {
                MvIcon(MvIcons.Close, contentDescription = null, tint = Color.White, size = 22.dp)
            }
            if (granted && camera?.cameraInfo?.hasFlashUnit() == true) {
                ScannerChip(
                    onClick = {
                        torchOn = !torchOn
                        camera?.cameraControl?.enableTorch(torchOn)
                    },
                    description = stringResource(if (torchOn) R.string.together_scan_flash_on else R.string.together_scan_flash_off),
                    wide = true,
                ) {
                    BasicText(
                        stringResource(if (torchOn) R.string.together_scan_flash_on else R.string.together_scan_flash_off),
                        style = MvTheme.type.caption.copy(color = Color.White),
                    )
                }
            }
        }

        // ---- teks bawah / keadaan khusus
        Column(
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 24.dp, vertical = 40.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            when {
                showInvalid -> Box(Modifier.clip(RoundedCornerShape(50)).background(Color(0xCCB3261E)).padding(horizontal = 16.dp, vertical = 10.dp)) {
                    BasicText(stringResource(R.string.together_scan_invalid), style = MvTheme.type.bodyMedium.copy(color = Color.White))
                }
                !granted && asked -> {
                    BasicText(
                        stringResource(R.string.together_scan_permission),
                        style = MvTheme.type.bodyMedium.copy(color = Color.White, textAlign = TextAlign.Center),
                    )
                    MvButton(
                        text = stringResource(R.string.together_scan_settings),
                        onClick = {
                            context.startActivity(
                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        },
                        variant = MvButtonVariant.Secondary,
                    )
                    MvButton(text = stringResource(R.string.together_scan_allow), onClick = { launcher.launch(Manifest.permission.CAMERA) })
                }
                cameraFailed -> BasicText(
                    stringResource(R.string.together_scan_unavailable),
                    style = MvTheme.type.bodyMedium.copy(color = Color.White, textAlign = TextAlign.Center),
                )
                else -> {
                    BasicText(stringResource(R.string.together_scan_title), style = MvTheme.type.emptyTitle.copy(color = Color.White, textAlign = TextAlign.Center))
                    BasicText(stringResource(R.string.together_scan_hint), style = MvTheme.type.caption.copy(color = Color.White.copy(alpha = 0.7f), textAlign = TextAlign.Center))
                }
            }
            MvButton(text = stringResource(R.string.qr_gallery), onClick = { gallery.launch("image/*") }, variant = MvButtonVariant.Secondary)
        }
    }
}

@Composable
private fun ScannerChip(
    onClick: () -> Unit,
    description: String,
    wide: Boolean = false,
    content: @Composable () -> Unit,
) {
    Box(
        Modifier
            .height(44.dp)
            .then(if (wide) Modifier else Modifier.size(44.dp))
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.45f))
            .border(1.dp, Color.White.copy(alpha = 0.18f), CircleShape)
            .clickable(onClickLabel = description, onClick = onClick)
            .then(if (wide) Modifier.padding(horizontal = 16.dp) else Modifier),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** Latar gelap berlubang (bingkai), empat sudut tebal, dan garis pindai yang naik-turun. Sengaja beda dari bingkai persegi biasa. */
@Composable
internal fun ScanOverlay(active: Boolean) {
    val reduce = MvTheme.motion.reduce
    val progress =
        if (active && !reduce) {
            rememberInfiniteTransition(label = "scanLine")
                .animateFloat(
                    initialValue = 0.06f,
                    targetValue = 0.94f,
                    animationSpec = infiniteRepeatable(tween(2200, easing = LinearEasing), RepeatMode.Reverse),
                    label = "scanLineY",
                ).value
        } else {
            0.5f
        }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val frame = minOf(maxWidth * 0.72f, 300.dp)
        Canvas(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
            val side = frame.toPx()
            val left = (size.width - side) / 2f
            val top = size.height * 0.40f - side / 2f
            val radius = 28.dp.toPx()
            drawRect(Color.Black.copy(alpha = 0.58f))
            drawRoundRect(Color.Black, Offset(left, top), Size(side, side), CornerRadius(radius), blendMode = BlendMode.Clear)

            // Empat sudut: satu bentuk sudut kiri-atas diputar 90° berkali-kali mengelilingi pusat bingkai.
            val len = 40.dp.toPx()
            val stroke = Stroke(width = 5.dp.toPx(), cap = StrokeCap.Round)
            val corner =
                Path().apply {
                    moveTo(left, top + len)
                    lineTo(left, top + radius)
                    arcTo(androidx.compose.ui.geometry.Rect(left, top, left + radius * 2, top + radius * 2), 180f, 90f, false)
                    lineTo(left + len, top)
                }
            val pivot = Offset(left + side / 2f, top + side / 2f)
            for (i in 0 until 4) rotate(degrees = 90f * i, pivot = pivot) { drawPath(corner, Color.White, style = stroke) }

            if (active) {
                val y = top + side * progress
                val inset = 18.dp.toPx()
                drawLine(
                    brush = Brush.horizontalGradient(listOf(Color.Transparent, Color.White, Color.Transparent), startX = left + inset, endX = left + side - inset),
                    start = Offset(left + inset, y),
                    end = Offset(left + side - inset, y),
                    strokeWidth = 3.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}

// ========================================================================================== kamera (CameraX)

@Composable
internal fun CameraPreview(
    onText: (String) -> Unit,
    onCamera: (Camera?) -> Unit,
    onFailed: () -> Unit,
) {
    val context = LocalContext.current
    val owner = remember(context) { context.findComponentActivity() }
    val previewView =
        remember {
            PreviewView(context).apply {
                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                scaleType = PreviewView.ScaleType.FILL_CENTER
            }
        }
    val latestText by androidx.compose.runtime.rememberUpdatedState(onText)
    val latestCamera by androidx.compose.runtime.rememberUpdatedState(onCamera)
    val latestFailed by androidx.compose.runtime.rememberUpdatedState(onFailed)

    DisposableEffect(owner) {
        if (owner == null) {
            latestFailed()
            return@DisposableEffect onDispose {}
        }
        val main = Handler(Looper.getMainLooper())
        val executor: ExecutorService = Executors.newSingleThreadExecutor()
        val disposed = AtomicBoolean(false)
        var provider: ProcessCameraProvider? = null
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener(
            {
                if (disposed.get()) return@addListener
                try {
                    val p = future.get()
                    provider = p
                    val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
                    val analysis =
                        ImageAnalysis.Builder()
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .build()
                    analysis.setAnalyzer(executor, QrAnalyzer { text -> main.post { if (!disposed.get()) latestText(text) } })
                    p.unbindAll()
                    latestCamera(p.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis))
                } catch (_: Exception) {
                    latestFailed()
                }
            },
            ContextCompat.getMainExecutor(context),
        )
        onDispose {
            disposed.set(true)
            runCatching { provider?.unbindAll() }
            latestCamera(null)
            executor.shutdown()
        }
    }
    AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
}

private fun Context.findComponentActivity(): ComponentActivity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is ComponentActivity) return c
        c = c.baseContext
    }
    return null
}

/** Membaca bidang kecerahan (Y) tiap bingkai dan menerjemahkannya dengan ZXing (hanya QR). Dibatasi ~6 bingkai/dtk. */
private class QrAnalyzer(
    private val onText: (String) -> Unit,
) : ImageAnalysis.Analyzer {
    private val reader =
        MultiFormatReader().apply {
            setHints(
                mapOf(
                    DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
                    DecodeHintType.TRY_HARDER to true,
                ),
            )
        }
    private var lastMs = 0L

    override fun analyze(image: ImageProxy) {
        try {
            val t = SystemClock.elapsedRealtime()
            if (t - lastMs < 160L) return
            lastMs = t
            val plane = image.planes.firstOrNull() ?: return
            val buffer = plane.buffer
            val data = ByteArray(buffer.remaining())
            buffer.get(data)
            val rowStride = plane.rowStride
            val width = image.width
            val height = image.height
            if (rowStride < width || data.size < rowStride * (height - 1) + width) return
            val source = PlanarYUVLuminanceSource(data, rowStride, height, 0, 0, width, height, false)
            val text = reader.decodeWithState(BinaryBitmap(HybridBinarizer(source))).text
            if (!text.isNullOrBlank()) onText(text)
        } catch (_: Exception) {
            // NotFoundException / ChecksumException / FormatException: bingkai ini tidak memuat QR yang terbaca.
        } finally {
            reader.reset()
            image.close()
        }
    }
}

// ====================================================================================== tahap 2: tempel + memuat

/** Layar baru setelah QR terbaca: kode "ditempel" huruf demi huruf, lalu tiga titik memuat sampai masuk ke room. */
@Composable
private fun JoiningStage(
    code: String,
    onCancel: () -> Unit,
) {
    val c = MvTheme.colors
    val reduce = MvTheme.motion.reduce
    var shown by remember(code) { mutableStateOf(if (reduce) code.length else 0) }
    LaunchedEffect(code) {
        if (reduce) return@LaunchedEffect
        for (i in 1..code.length) {
            delay(70)
            shown = i
        }
    }
    Box(Modifier.fillMaxSize().background(c.bg)) {
        Box(Modifier.statusBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp)) {
            ScannerChip(onClick = onCancel, description = stringResource(R.string.together_scan_close)) {
                MvIcon(MvIcons.Close, contentDescription = null, tint = c.ink, size = 22.dp)
            }
        }
        Column(
            Modifier.align(Alignment.Center).padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            BasicText(stringResource(R.string.together_scan_found), style = MvTheme.type.caption.copy(color = c.inkMuted))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                code.forEachIndexed { index, ch ->
                    val visible = index < shown
                    Box(
                        Modifier
                            .size(width = 46.dp, height = 60.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(c.veil(if (visible) 0.12f else 0.05f))
                            .border(1.dp, c.line, RoundedCornerShape(14.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (visible) BasicText(ch.uppercaseChar().toString(), style = MvTheme.type.sectionTitle.copy(color = c.ink))
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            MvLoadingDots(dot = 10.dp, gap = 10.dp)
            BasicText(stringResource(R.string.together_scan_joining), style = MvTheme.type.bodyMedium.copy(color = c.inkMuted))
        }
    }
}

private const val INVALID_HINT_MS = 2000L
