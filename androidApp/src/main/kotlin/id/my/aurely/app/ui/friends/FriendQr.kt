package id.my.aurely.app.ui.friends

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import id.my.aurely.app.R
import id.my.aurely.app.designsystem.MvLoadingDots
import id.my.aurely.app.designsystem.MvPill
import id.my.aurely.app.designsystem.MvTheme
import id.my.aurely.app.friends.FriendLink
import id.my.aurely.app.friends.Friends
import id.my.aurely.app.friends.Person
import id.my.aurely.app.ui.image.ProfileAvatar
import id.my.aurely.app.ui.together.CameraPreview
import id.my.aurely.app.ui.together.ScanOverlay
import id.my.aurely.app.ui.together.createInviteQrBitmap
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** ID yang baru saja dipindai; dipakai sekali oleh [FriendPerson] untuk memutar animasi "ketik ID". */
private var scannedFid: String? = null

/** Kode QR teman: tab "Kode saya" dan "Pindai kode", bisa digeser. */
@Composable
internal fun ColumnScope.FriendQr() {
    val c = MvTheme.colors
    val me by Friends.me.collectAsState()
    val mine = me
    if (mine == null) {
        BasicText(stringResource(R.string.friends_need_account), style = MvTheme.type.body.copy(color = c.inkMuted), modifier = Modifier.padding(24.dp))
        return
    }
    val pager = rememberPagerState { 2 }
    val scope = rememberCoroutineScope()
    Row(Modifier.fillMaxWidth()) {
        listOf(R.string.qr_mine, R.string.qr_scan).forEachIndexed { index, label ->
            val on = pager.currentPage == index
            Column(Modifier.weight(1f).clickable { scope.launch { pager.animateScrollToPage(index) } }, horizontalAlignment = Alignment.CenterHorizontally) {
                BasicText(stringResource(label), style = MvTheme.type.bodyMedium.copy(color = if (on) c.ink else c.inkMuted), modifier = Modifier.padding(12.dp))
                Box(Modifier.fillMaxWidth().background(if (on) c.accent else Color.Transparent).padding(top = 2.dp))
            }
        }
    }
    HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth()) { page ->
        // Kamera hanya hidup saat tab pindai yang tampil.
        if (page == 0) MyCode(mine) else if (pager.settledPage == 1) ScanCode()
    }
}

@Composable
private fun MyCode(mine: String) {
    val c = MvTheme.colors
    val context = LocalContext.current
    val profile by Friends.profile.collectAsState()
    val link = Friends.LINK_BASE + mine
    val qr = remember(link) { createInviteQrBitmap(link) }
    val name = Friends.myName()
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().clip(MvTheme.shapes.card).background(c.veil(0.08f)).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ProfileAvatar(photoUrl = Friends.myPhoto().ifEmpty { null }, name = name, size = 56.dp, description = name)
            BasicText(name, style = MvTheme.type.sectionTitle.copy(color = c.ink))
            Friends.shownUsername(mine, profile?.username)?.let { BasicText("@$it", style = MvTheme.type.caption.copy(color = c.inkMuted)) }
            if (qr != null) {
                Image(qr.asImageBitmap(), contentDescription = stringResource(R.string.qr_mine), modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(MvTheme.shapes.card))
            }
        }
        BasicText(stringResource(R.string.qr_mine_hint), style = MvTheme.type.caption.copy(color = c.inkMuted, textAlign = TextAlign.Center))
        MvPill(
            text = stringResource(R.string.qr_share),
            onClick = {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, link)
                context.startActivity(Intent.createChooser(send, null))
            },
        )
    }
}

@Composable
private fun ScanCode() {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) { if (!granted) permission.launch(Manifest.permission.CAMERA) }
    var camera by remember { mutableStateOf<Camera?>(null) }
    var failed by remember { mutableStateOf(false) }
    var torch by remember { mutableStateOf(false) }
    var invalid by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    // Kamera membaca QR yang sama berkali-kali sebelum halaman berganti: cukup proses sekali.
    var done by remember { mutableStateOf(false) }
    val read: (String?) -> Unit = read@{ text ->
        if (done) return@read
        val fid = text?.let(Friends::parseLink)
        if (fid == null) {
            invalid = true
        } else {
            done = true
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            scannedFid = fid
            Friends.screen.value = "person:$fid"
        }
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> if (uri != null) read(decodeQr(context, uri)) }

    Box(Modifier.fillMaxSize().clipToBounds().background(Color.Black)) {
        if (granted) CameraPreview(onText = read, onCamera = { camera = it }, onFailed = { failed = true })
        ScanOverlay(active = granted && !failed)
        Column(
            Modifier.align(Alignment.BottomCenter).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val message =
                when {
                    !granted -> R.string.qr_permission
                    failed -> R.string.together_scan_unavailable
                    invalid -> R.string.qr_invalid
                    else -> R.string.qr_scan_hint
                }
            BasicText(stringResource(message), style = MvTheme.type.bodyMedium.copy(color = Color.White, textAlign = TextAlign.Center))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!granted) MvPill(text = stringResource(R.string.together_scan_allow), onClick = { permission.launch(Manifest.permission.CAMERA) })
                MvPill(text = stringResource(R.string.qr_gallery), onClick = { gallery.launch("image/*") })
                if (camera?.cameraInfo?.hasFlashUnit() == true) {
                    MvPill(
                        text = stringResource(if (torch) R.string.together_scan_flash_on else R.string.together_scan_flash_off),
                        onClick = {
                            torch = !torch
                            camera?.cameraControl?.enableTorch(torch)
                        },
                    )
                }
            }
        }
    }
}

/** Baca QR dari gambar galeri (diperkecil dulu supaya hemat memori). Null = tidak ada QR. */
internal fun decodeQr(context: Context, uri: Uri): String? =
    runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1600) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val bitmap = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) } ?: return null
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        MultiFormatReader().decode(
            BinaryBitmap(HybridBinarizer(RGBLuminanceSource(bitmap.width, bitmap.height, pixels))),
            mapOf(DecodeHintType.TRY_HARDER to true),
        ).text
    }.getOrNull()

/** Hasil pindai atau tautan teman: tampilkan orangnya, permintaan baru dikirim setelah diketuk. */
@Composable
internal fun ColumnScope.FriendPerson(fid: String, links: List<FriendLink>) {
    val c = MvTheme.colors
    val me by Friends.me.collectAsState()
    var person by remember(fid) { mutableStateOf<Person?>(null) }
    var loaded by remember(fid) { mutableStateOf(false) }
    // Hanya hasil pindai yang dianimasikan (bukan tautan /f/ atau ketukan dari chat).
    val reduce = MvTheme.motion.reduce
    val animate = remember(fid) { (scannedFid == fid && !reduce).also { scannedFid = null } }
    var typed by remember(fid) { mutableStateOf(0) }
    var typingDone by remember(fid) { mutableStateOf(!animate) }
    LaunchedEffect(fid) {
        if (!animate) return@LaunchedEffect
        for (i in 1..fid.length) {
            delay(TYPE_MS)
            typed = i
        }
        delay(HOLD_MS)
        typingDone = true
    }
    LaunchedEffect(fid, me) {
        if (me != null) {
            Friends.search(fid) {
                person = it.firstOrNull()
                loaded = true
            }
        }
    }
    if (animate && me != null && fid != me && (!typingDone || !loaded)) {
        ScanReveal(fid, typed)
        return
    }
    // Profil hasil pindai muncul pelan dari bawah.
    val appear = remember(fid) { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(fid) { appear.animateTo(1f, tween(APPEAR_MS)) }
    Column(
        Modifier.fillMaxWidth().graphicsLayer {
            alpha = appear.value
            translationY = (1f - appear.value) * 32.dp.toPx()
        }.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val found = person
        val note =
            when {
                me == null -> R.string.friends_need_account
                fid == me -> R.string.qr_self
                !loaded -> R.string.friends_searching
                found == null -> R.string.friends_no_result
                else -> null
            }
        if (note != null || found == null) {
            BasicText(stringResource(note ?: R.string.friends_no_result), style = MvTheme.type.body.copy(color = c.inkMuted))
            return@Column
        }
        Box(Modifier.clip(CircleShape).clickable { profileTarget.value = ProfileTarget(fid, found.label, found.photo) }) {
            ProfileAvatar(photoUrl = found.photo, name = found.label, size = 88.dp, description = found.label)
        }
        BasicText(found.label, style = MvTheme.type.sectionTitle.copy(color = c.ink), modifier = Modifier.profileTap(fid, found.label, found.photo))
        if (found.username.isNotBlank()) BasicText("@${found.username}", style = MvTheme.type.caption.copy(color = c.inkMuted), modifier = Modifier.profileTap(fid, found.label, found.photo))
        val link = links.firstOrNull { it.fid == fid }
        when {
            link == null -> MvPill(text = stringResource(R.string.friends_add), onClick = { Friends.request(fid, found.label, found.photo) })
            link.accepted -> MvPill(text = stringResource(R.string.friends_chat), onClick = { Friends.screen.value = fid })
            link.incoming -> MvPill(text = stringResource(R.string.friends_accept), onClick = { Friends.accept(link) })
            else -> BasicText(stringResource(R.string.friends_waiting), style = MvTheme.type.caption.copy(color = c.inkMuted))
        }
    }
}

/** Seperti layar "kode ditemukan" di Together: ID ditempel huruf demi huruf (dua baris), lalu tiga titik memuat. */
@Composable
private fun ScanReveal(
    fid: String,
    shown: Int,
) {
    val c = MvTheme.colors
    val box = RoundedCornerShape(12.dp)
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 64.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        BasicText(stringResource(R.string.qr_found), style = MvTheme.type.caption.copy(color = c.inkMuted), modifier = Modifier.padding(bottom = 12.dp))
        fid.chunked(6).forEachIndexed { row, part ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                part.forEachIndexed { col, ch ->
                    val visible = row * 6 + col < shown
                    Box(
                        Modifier
                            .size(width = 40.dp, height = 52.dp)
                            .clip(box)
                            .background(c.veil(if (visible) 0.12f else 0.05f))
                            .border(1.dp, c.line, box),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (visible) BasicText(ch.uppercaseChar().toString(), style = MvTheme.type.sectionTitle.copy(color = c.ink))
                    }
                }
            }
        }
        MvLoadingDots(modifier = Modifier.padding(top = 20.dp), dot = 10.dp, gap = 10.dp)
        BasicText(stringResource(R.string.friends_searching), style = MvTheme.type.bodyMedium.copy(color = c.inkMuted))
    }
}

private const val TYPE_MS = 70L
private const val HOLD_MS = 600L
private const val APPEAR_MS = 320
