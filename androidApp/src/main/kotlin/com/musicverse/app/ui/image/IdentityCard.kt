package com.musicverse.app.ui.image

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.musicverse.app.MusicVerseApp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.shared.domain.playlist.LIKED_ID
import com.musicverse.shared.history.listenerScore
import com.musicverse.shared.history.listenerTitleOf
import com.musicverse.shared.home.topArtistsOf
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

/** Kartu identitas pendengar. Foto kotak di sini saja; di profil tetap bulat. */
@Composable
fun IdentityCard(
    name: String,
    photoUrl: String?,
    localUri: String?,
    onEdit: (() -> Unit)?,
    modifier: Modifier = Modifier,
    /** true selama animasi muncul kartu berjalan; induk memakainya untuk mengunci gulir. */
    onAnimatingChange: ((Boolean) -> Unit)? = null,
    /** Ketuk badan kartu (bukan ikon pensil): buka profil lengkap. null = kartu tidak bisa diketuk. */
    onOpen: (() -> Unit)? = null,
) {
    val app = LocalContext.current.applicationContext as? MusicVerseApp
    val flow = remember(app) { app?.userPlaylistRepository?.playlistsShared ?: flowOf(emptyList()) }
    val lists by flow.collectAsState(emptyList())
    // Antar perangkat: minta sinkron akun tiap kartu muncul; flow playlist lalu memperbarui angkanya sendiri.
    LaunchedEffect(app) {
        if (app?.accountAuthModel?.ui?.value?.session != null) app.accountCloudSyncScheduler.requestImmediate()
    }
    val tracks = remember(lists) { lists.flatMap { it.tracks }.distinctBy { it.id } }
    val likes = lists.firstOrNull { it.id == LIKED_ID }?.tracks?.size ?: 0
    // Artis teratas = persis hitungan halaman Riwayat (log putar, semua artis dipisah koma).
    val logFlow = remember(app) { app?.playLogRepository?.entries() ?: flowOf(emptyList()) }
    val playLog by logFlow.collectAsState(emptyList())
    val artist = remember(playLog) { topArtistsOf(playLog, 1).firstOrNull()?.name }
    IdentityCardContent(
        name = name,
        photoUrl = photoUrl,
        localUri = localUri,
        songs = tracks.size,
        playlists = lists.count { it.id != LIKED_ID },
        likes = likes,
        plays = playLog.size,
        topArtist = artist,
        onEdit = onEdit,
        modifier = modifier,
        onAnimatingChange = onAnimatingChange,
        onOpen = onOpen,
    )
}

/**
 * Tampilan kartu identitas dari angka yang sudah jadi. Dipakai kartu milik sendiri di Pengaturan ([IdentityCard], angka dari perangkat) dan
 * kartu profil orang lain di chat publik (angka dari server), jadi keduanya selalu tampak sama. [plays] = seluruh putaran di Riwayat
 * (menentukan gelar bersama [songs]).
 */
@Composable
fun IdentityCardContent(
    name: String,
    photoUrl: String?,
    localUri: String?,
    songs: Int,
    playlists: Int,
    likes: Int,
    plays: Int,
    topArtist: String?,
    onEdit: (() -> Unit)?,
    modifier: Modifier = Modifier,
    onAnimatingChange: ((Boolean) -> Unit)? = null,
    /** Ketuk badan kartu (ikon pensil [onEdit] menangani ketukannya sendiri). null = kartu tidak bisa diketuk. */
    onOpen: (() -> Unit)? = null,
) {
    // Warna kartu ikut tema aktif (aksen + permukaan), bukan ungu tetap.
    val th = MvTheme.colors
    val Ink = th.ink
    val Muted = th.inkMuted
    val artist = topArtist

    // Gelar menentukan tampilan kartu: warna aksen bergeser ke warna gelar, makin tinggi makin kaya efeknya.
    val title = listenerTitleOf(listenerScore(songs, plays))
    val fx = title.fxLevel
    val Violet = lerp(th.accent, title.tint(), title.cardTintMix)
    val cardBg = lerp(th.card, Violet, 0.12f)
    val discBg = lerp(th.bg, Violet, 0.07f)
    val photoBg = lerp(th.raised, Violet, 0.10f)
    val editBg = lerp(th.raised, Violet, 0.35f)

    // Gerak ala Mochy: pegas saat muncul, miring 3D mengikuti jari, lalu memantul kembali.
    val reduce = MvTheme.motion.reduce
    val spec = spring<Float>(dampingRatio = 0.72f, stiffness = 520f)
    val enter = remember { Animatable(if (reduce) 1f else 0f) }
    val tiltX = remember { Animatable(0f) }
    val tiltY = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var entering by remember { mutableStateOf(!reduce) }
    LaunchedEffect(entering) { onAnimatingChange?.invoke(entering) }
    DisposableEffect(Unit) { onDispose { onAnimatingChange?.invoke(false) } }
    LaunchedEffect(Unit) {
        try { enter.animateTo(1f, spring(0.72f, 220f)) } finally { entering = false }
    }

    val shape = RoundedCornerShape(26.dp)
    val editLabel = stringResource(R.string.idcard_edit)
    val openLabel = stringResource(R.string.idcard_open_profile)
    Box(
        modifier.fillMaxWidth()
            .graphicsLayer {
                val e = enter.value
                alpha = e.coerceIn(0f, 1f)
                scaleX = 0.9f + 0.1f * e
                scaleY = scaleX
                rotationX = tiltX.value + (1f - e) * 28f
                rotationY = tiltY.value
                cameraDistance = 14f * density
            }
            .pointerInput(reduce) {
                if (reduce) return@pointerInput
                detectHorizontalDragGestures(
                    onDragEnd = { scope.launch { tiltY.animateTo(0f, spec) } },
                    onDragCancel = { scope.launch { tiltY.animateTo(0f, spec) } },
                ) { _, dx -> scope.launch { tiltY.snapTo((tiltY.value + dx / 12f).coerceIn(-14f, 14f)) } }
            }
            .pointerInput(reduce, onOpen) {
                detectTapGestures(
                    onPress = {
                        if (!reduce) scope.launch { tiltX.animateTo(7f, spec) }
                        tryAwaitRelease()
                        scope.launch { tiltX.animateTo(0f, spec) }
                    },
                    onTap = { onOpen?.invoke() },
                )
            }
            .then(
                if (onOpen != null) {
                    Modifier.semantics(mergeDescendants = false) { onClick(label = openLabel) { onOpen(); true } }
                } else {
                    Modifier
                },
            )
            .titleCardDecor(title)
            .clip(shape)
            .background(cardBg)
            .drawBehind {
                // Piringan hitam menyembul dari kanan, ikut berputar saat kartu dimiringkan.
                val o = Offset(size.width * 1.02f, size.height * 0.45f)
                val r = size.height * 0.62f
                drawCircle(discBg, r, o)
                val rings = 9 + fx * 3
                for (i in 1..rings) drawCircle(Violet.copy(alpha = 0.16f + 0.04f * fx), r * (0.35f + i * (0.63f / rings)), o, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
                drawArc(th.veil(0.10f), 150f + tiltY.value * 4f, 45f, true, Offset(o.x - r, o.y - r), Size(r * 2, r * 2))
                drawCircle(Violet, r * 0.24f, o)
            }
            .sparkleField(listOf(0, 3, 6, 10)[fx], lerp(Color.White, Violet, 0.35f), title.ordinal + 1)
            .border(if (fx >= 3) 1.5.dp else 1.dp, Violet.copy(alpha = 0.35f + 0.12f * fx), shape)
            .titleShimmer(fx >= 3, 0.10f)
            .padding(18.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("Aurely", Ink, 16, FontWeight.Bold)
                ListenerTitleChip(songs, plays)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                val box = RoundedCornerShape(20.dp)
                Box(Modifier.size(104.dp)) {
                    Box(Modifier.fillMaxSize().clip(box).background(photoBg).border(1.dp, Violet, box)) {
                        if (photoUrl != null || localUri != null) {
                            ProfileAvatar(photoUrl = photoUrl, name = name, size = 104.dp, localUri = localUri, shape = box)
                        } else {
                            // Bawaan kosong: siluet, belum ada foto.
                            Canvas(Modifier.fillMaxSize()) {
                                val w = size.width
                                drawCircle(Muted.copy(alpha = 0.45f), w * 0.17f, Offset(w / 2, w * 0.40f))
                                drawArc(Muted.copy(alpha = 0.45f), 180f, 180f, true, Offset(w * 0.2f, w * 0.64f), Size(w * 0.6f, w * 0.62f))
                            }
                        }
                    }
                    if (fx >= 1) TitleMedallion(title, Modifier.align(Alignment.TopEnd).offset(x = 14.dp, y = (-10).dp))
                    if (onEdit != null) Text("✎", Ink, 14, FontWeight.Bold,
                        Modifier.align(Alignment.BottomEnd).clip(CircleShape).background(editBg).clickable(onClickLabel = editLabel, onClick = onEdit).padding(horizontal = 9.dp, vertical = 4.dp))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(name.ifBlank { stringResource(R.string.idcard_name) }, if (name.isBlank()) Muted else Ink, 24, FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Stat(songs, stringResource(R.string.idcard_songs))
                        Stat(playlists, stringResource(R.string.idcard_playlists))
                        Stat(likes, stringResource(R.string.idcard_likes))
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.idcard_top_artist), Muted, 11)
                    Text(artist ?: stringResource(R.string.idcard_none), Ink, 14, FontWeight.SemiBold)
                }
                // Gelombang unik yang dibentuk dari nama pemilik kartu.
                Canvas(Modifier.size(96.dp, 26.dp)) {
                    var seed = name.hashCode()
                    val step = size.width / 20
                    for (i in 0 until 20) {
                        seed = seed * 31 + i + 7
                        val h = size.height * (0.2f + (seed ushr 8 and 255) / 320f)
                        drawRoundRect(Violet, Offset(i * step, (size.height - h) / 2), Size(step * 0.55f, h), CornerRadius(step))
                    }
                }
            }
        }
    }
}

@Composable
private fun Stat(value: Int, label: String) = Column {
    Text(value.toString(), MvTheme.colors.ink, 15, FontWeight.Bold)
    Text(label, MvTheme.colors.inkMuted, 11)
}

@Composable
private fun Text(text: String, color: Color, size: Int, weight: FontWeight = FontWeight.Normal, modifier: Modifier = Modifier) =
    BasicText(text, modifier, style = TextStyle(color = color, fontSize = size.sp, fontWeight = weight), maxLines = 1, overflow = TextOverflow.Ellipsis)
