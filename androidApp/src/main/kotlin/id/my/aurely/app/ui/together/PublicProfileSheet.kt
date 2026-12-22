package id.my.aurely.app.ui.together

import android.view.ViewGroup
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.core.view.WindowCompat
import id.my.aurely.app.designsystem.MvOverlayHost
import id.my.aurely.app.R
import id.my.aurely.app.designsystem.MvIcon
import id.my.aurely.app.designsystem.MvLoadingDots
import id.my.aurely.app.designsystem.MvSurfaceRole
import id.my.aurely.app.designsystem.MvTheme
import id.my.aurely.app.designsystem.mvPopupSurface
import id.my.aurely.app.designsystem.mvStrokeIcon
import id.my.aurely.app.designsystem.mvSurface
import id.my.aurely.app.designsystem.mvTap
import id.my.aurely.app.ui.image.ProfileAvatar
import id.my.aurely.app.ui.image.RemoteImage
import id.my.aurely.shared.together.PublicProfile
import id.my.aurely.shared.together.PublicProfileEntry
import id.my.aurely.shared.together.TogetherChatMessage
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max

/*
 * Kartu profil pengirim chat publik: terbuka saat avatar diketuk. Tampil sebagai lembar yang naik dari bawah sampai LAYAR PENUH
 * (sudut atas membulat hanya selagi lembar masih turun). Tarik ke bawah dari mana saja (kepala, atau isi saat sudah di puncak)
 * untuk menurunkannya ke posisi intip lalu menutupnya; geser isi ke atas selagi lembar turun menaikkannya dulu sebelum isi bergulir.
 * Isi: KARTU IDENTITAS yang sama dengan kartu di atas halaman Pengaturan (foto, gelar, lagu/playlist/disukai, artis teratas) lalu @handle
 * dan tanggal gabung, dua kotak angka (menit sebulan terakhir, diputar), lagu andalan
 * sebagai kartu sampul yang digeser mendatar, artis andalan sebagai daftar baris.
 * Titik tiga di kanan atas membuka menu Blokir (tidak untuk diri sendiri). Data dari Worker (`pprofile`); tanpa data, kartu tetap
 * menampilkan foto dan nama dari pesan obrolan.
 */

private val BlockOffIcon =
    mvStrokeIcon("BlockOff", "M12 3 A9 9 0 1 0 12 21 A9 9 0 1 0 12 3 Z M5.6 5.6 L18.4 18.4")

private const val PEEK_DP = 56
private const val FLING_PX_PER_S = 1400f
private const val DISMISS_DRAG_DP = 90

/** Profil pengirim chat publik: data dari server ([entry]); null/Loading = memuat. */
@Composable
internal fun PublicProfileSheet(
    line: TogetherChatMessage,
    entry: PublicProfileEntry?,
    /** false = pesan sendiri: tanpa menu Blokir. */
    canBlock: Boolean,
    onBlock: () -> Unit,
    onDismiss: () -> Unit,
) {
    // @ dari server dibuat dari nama tampil, bukan username yang bisa dicari: ganti dengan username asli.
    var username by remember(line.fromId) { mutableStateOf<String?>(null) }
    LaunchedEffect(line.fromId) { id.my.aurely.app.friends.Friends.publicUsername(line.fromId) { username = it } }
    // Server chat belum punya ringkasannya: pakai yang dikirim HP-nya sendiri (profiles/{ID}).
    var stored by remember(line.fromId) { mutableStateOf<PublicProfile?>(null) }
    LaunchedEffect(line.fromId) { id.my.aurely.app.friends.loadProfile(line.fromId) { stored = it?.profile } }
    val profile = ((entry as? PublicProfileEntry.Found)?.profile ?: stored)?.copy(handle = username)
    ProfileSheet(
        name = profile?.name ?: line.name,
        photoUrl = profile?.avatar ?: line.avatar,
        localUri = null,
        face = line.face,
        profile = profile,
        loading = profile == null && (entry == null || entry is PublicProfileEntry.Loading),
        canBlock = canBlock,
        onBlock = onBlock,
        onEdit = null,
        onDismiss = onDismiss,
        friendAction = {
            if (canBlock) {
                id.my.aurely.app.ui.friends.FriendAction(
                    fid = line.fromId,
                    name = profile?.name ?: line.name,
                    photo = profile?.avatar ?: line.avatar,
                    onBlocked = onBlock,
                )
            }
        },
    )
}

/**
 * Lembar profil layar penuh, dipakai profil orang lain di chat publik dan profil sendiri di Pengaturan ([onEdit] != null = ikon pensil di
 * kartu identitas; ditekan = [onEdit] lalu lembar menutup). [profile] null = belum ada data (baris kepala sederhana, atau titik memuat bila [loading]).
 */
@Composable
internal fun ProfileSheet(
    name: String,
    photoUrl: String?,
    localUri: String?,
    face: String?,
    profile: PublicProfile?,
    loading: Boolean,
    canBlock: Boolean,
    onBlock: () -> Unit,
    onEdit: (() -> Unit)?,
    onDismiss: () -> Unit,
    friendAction: @Composable () -> Unit = {},
) {
    val c = MvTheme.colors
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val offscreenPx = with(density) { (LocalConfiguration.current.screenHeightDp + 160).dp.toPx() }
    val peekPx = with(density) { PEEK_DP.dp.toPx() }
    val dismissPx = with(density) { DISMISS_DRAG_DP.dp.toPx() }
    var sheetY by remember { mutableFloatStateOf(offscreenPx) }
    var closing by remember { mutableStateOf(false) }
    val motion = remember { spring<Float>(dampingRatio = 0.9f, stiffness = 420f) }

    suspend fun animateTo(
        target: Float,
        velocity: Float = 0f,
    ) {
        // Menutup: berhenti begitu sisa geraknya di bawah 1 px, supaya Dialog tidak tertahan oleh ekor pegas.
        val spec = if (target >= offscreenPx) spring(dampingRatio = 0.9f, stiffness = 420f, visibilityThreshold = 1f) else motion
        animate(sheetY, target, initialVelocity = velocity, animationSpec = spec) { v, _ -> sheetY = v }
    }

    suspend fun close() {
        if (closing) return
        closing = true
        animateTo(offscreenPx)
        onDismiss()
    }

    // Lepas jari / lempar: penuh (0), intip, atau tutup. [velocity] px/dtk, positif = ke bawah.
    suspend fun settle(velocity: Float) {
        val target =
            when {
                velocity > FLING_PX_PER_S && sheetY >= peekPx * 0.5f -> -1f
                velocity > FLING_PX_PER_S -> peekPx
                velocity < -FLING_PX_PER_S -> 0f
                sheetY > peekPx + dismissPx -> -1f
                sheetY > peekPx * 0.5f -> peekPx
                else -> 0f
            }
        if (target < 0f) close() else animateTo(target, velocity)
    }

    LaunchedEffect(Unit) { animateTo(0f) }

    val nested =
        remember(peekPx) {
            object : NestedScrollConnection {
                // Geser isi ke atas selagi lembar masih turun: naikkan lembar dulu.
                override fun onPreScroll(
                    available: Offset,
                    source: NestedScrollSource,
                ): Offset {
                    val dy = available.y
                    if (dy < 0f && sheetY > 0f) {
                        val used = max(dy, -sheetY)
                        sheetY += used
                        return Offset(0f, used)
                    }
                    return Offset.Zero
                }

                // Isi sudah di puncak dan jari masih menarik ke bawah: turunkan lembar.
                override fun onPostScroll(
                    consumed: Offset,
                    available: Offset,
                    source: NestedScrollSource,
                ): Offset {
                    val dy = available.y
                    if (dy > 0f && !closing) {
                        sheetY += dy
                        return Offset(0f, dy)
                    }
                    return Offset.Zero
                }

                override suspend fun onPreFling(available: Velocity): Velocity {
                    if (sheetY > 0f && !closing) {
                        settle(available.y)
                        return available
                    }
                    return Velocity.Zero
                }

                override suspend fun onPostFling(
                    consumed: Velocity,
                    available: Velocity,
                ): Velocity {
                    if (available.y > FLING_PX_PER_S && !closing) {
                        settle(available.y)
                        return available
                    }
                    return Velocity.Zero
                }
            }
        }

    val handle = profile?.handle
    val closeLabel = stringResource(R.string.together_profile_close)

    Dialog(
        onDismissRequest = { scope.launch { close() } },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnClickOutside = false),
    ) {
        val view = LocalView.current
        SideEffect {
            val window = (view.parent as? DialogWindowProvider)?.window
            if (window != null) {
                window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                WindowCompat.setDecorFitsSystemWindows(window, false)
                // Gelap bawaan jendela dimatikan: cukup scrim sendiri, yang memudar mengikuti lembar.
                window.setDimAmount(0f)
            }
        }
        val scrim = (1f - sheetY / offscreenPx).coerceIn(0f, 1f)
        val noRipple = remember { MutableInteractionSource() }
        // Host sendiri: sheet yang dibuka dari dalam profil (mis. daftar gelar) tampil di jendela ini, bukan di belakangnya.
        MvOverlayHost(recedeBackground = false) {
            Box(Modifier.fillMaxSize()) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.5f * scrim))
                        .clickable(interactionSource = noRipple, indication = null) { scope.launch { close() } }
                        .semantics { contentDescription = closeLabel },
                )
                val corner = lerp(0.dp, 28.dp, (sheetY / peekPx).coerceIn(0f, 1f))
                val shape = RoundedCornerShape(topStart = corner, topEnd = corner)
                Column(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer { translationY = sheetY }
                        .clip(shape)
                        .background(c.bg)
                        .nestedScroll(nested),
                ) {
                    SheetHeader(
                        canBlock = canBlock,
                        blockLabelName = handle ?: name,
                        onBlock = {
                            onBlock()
                            scope.launch { close() }
                        },
                        onDrag = { dy -> if (!closing) sheetY = (sheetY + dy).coerceAtLeast(0f) },
                        onDragStopped = { v -> if (!closing) settle(v) },
                    )
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp),
                    ) {
                        if (profile != null) {
                            // Kartu yang sama dengan kartu identitas di atas halaman Pengaturan, berisi angka milik orang ini dari server.
                            id.my.aurely.app.ui.image.IdentityCardContent(
                                name = name,
                                photoUrl = photoUrl,
                                localUri = localUri,
                                songs = profile.libSongs,
                                playlists = profile.libLists,
                                likes = profile.libLikes,
                                plays = profile.totalPlays,
                                topArtist = profile.topArtist,
                                onEdit = onEdit?.let { edit ->
                                    {
                                        edit()
                                        scope.launch { close() }
                                    }
                                },
                            )
                            profile.handle?.let { h ->
                                val since = profile.sinceMs
                                val month = if (since > 0L) remember(since) { SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(Date(since)) } else null
                                BasicText(
                                    if (month != null) "@$h  ·  " + stringResource(R.string.together_profile_joined, month) else "@$h",
                                    style = MvTheme.type.caption.copy(color = c.inkMuted),
                                    modifier = Modifier.padding(top = 10.dp),
                                )
                            }
                        } else {
                            ProfileIdentity(name = name, photoUrl = photoUrl, localUri = localUri, face = face, profile = null)
                        }
                        friendAction()
                        Spacer(Modifier.height(20.dp))
                        when {
                            profile != null -> ProfileBody(profile)
                            loading ->
                                Box(Modifier.fillMaxWidth().padding(top = 28.dp), contentAlignment = Alignment.Center) { MvLoadingDots() }
                            else ->
                                BasicText(
                                    stringResource(R.string.together_profile_none),
                                    style = MvTheme.type.caption.copy(color = c.inkMuted, textAlign = TextAlign.Center),
                                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                                )
                        }
                        // Ruang bawah: bilah navigasi + selisih intip, supaya baris terakhir tidak tertutup saat lembar turun.
                        Spacer(Modifier.windowInsetsPadding(WindowInsets.navigationBars).height(PEEK_DP.dp))
                    }
                }
            }
        }
    }
}

/** Pegangan tarik di tengah dan titik tiga di kanan. Menarik area ini menggerakkan lembar. */
@Composable
private fun SheetHeader(
    canBlock: Boolean,
    blockLabelName: String,
    onBlock: () -> Unit,
    onDrag: (Float) -> Unit,
    onDragStopped: suspend (Float) -> Unit,
) {
    val c = MvTheme.colors
    var menuOpen by remember { mutableStateOf(false) }
    val dragState = rememberDraggableState { dy -> onDrag(dy) }
    val moreLabel = stringResource(R.string.together_profile_more)
    Box(
        Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.statusBars)
            .draggable(dragState, Orientation.Vertical, onDragStopped = { v -> onDragStopped(v) })
            .height(52.dp),
    ) {
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .padding(top = 8.dp)
                .width(40.dp)
                .height(4.dp)
                .clip(CircleShape)
                .background(c.ink.copy(alpha = 0.25f)),
        )
        if (canBlock) {
            Box(Modifier.align(Alignment.CenterEnd).padding(end = 12.dp)) {
                Box(
                    Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(c.veil(0.12f))
                        .mvTap(0.92f, onClick = { menuOpen = !menuOpen })
                        .semantics { contentDescription = moreLabel },
                    contentAlignment = Alignment.Center,
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        repeat(3) { Box(Modifier.size(4.dp).clip(CircleShape).background(c.ink)) }
                    }
                }
                if (menuOpen) {
                    Popup(
                        alignment = Alignment.TopEnd,
                        offset = IntOffset(0, with(LocalDensity.current) { 44.dp.roundToPx() }),
                        onDismissRequest = { menuOpen = false },
                        properties = PopupProperties(focusable = true),
                    ) {
                        val card = RoundedCornerShape(18.dp)
                        Row(
                            Modifier
                                .width(236.dp)
                                .mvPopupSurface(card)
                                .clip(card)
                                .mvTap(0.98f, onClick = {
                                    menuOpen = false
                                    onBlock()
                                })
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            BasicText(
                                stringResource(R.string.together_chat_block, blockLabelName),
                                style = MvTheme.type.bodyMedium.copy(color = c.danger),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            MvIcon(BlockOffIcon, contentDescription = null, tint = c.danger)
                        }
                    }
                }
            }
        }
    }
}

/** Baris kepala rata kiri: foto 72 dp di kiri; nama, @handle, dan "Bergabung <bulan tahun>" di kanannya. */
@Composable
private fun ProfileIdentity(
    name: String,
    photoUrl: String?,
    localUri: String?,
    face: String?,
    profile: PublicProfile?,
) {
    val c = MvTheme.colors
    val photo = photoUrl
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Box(Modifier.size(72.dp).clip(CircleShape).background(c.veil(0.12f)), contentAlignment = Alignment.Center) {
            if (photo != null || localUri != null) {
                ProfileAvatar(photoUrl = photo, name = name, size = 72.dp, localUri = localUri, description = name)
            } else {
                AvatarFace(
                    face = face,
                    fallbackText = initialsOf(name),
                    size = 48.dp,
                    textColor = c.ink,
                    textStyle = MvTheme.type.pageTitle,
                )
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            BasicText(
                name,
                style = MvTheme.type.pageTitle.copy(color = c.ink, fontSize = 24.sp, lineHeight = 28.sp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            profile?.handle?.let {
                BasicText("@$it", style = MvTheme.type.caption.copy(color = c.inkMuted), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            val since = profile?.sinceMs ?: 0L
            if (since > 0L) {
                val month = remember(since) { SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(Date(since)) }
                BasicText(stringResource(R.string.together_profile_joined, month), style = MvTheme.type.caption.copy(color = c.inkFaint))
            }
        }
    }
}

@Composable
private fun ProfileBody(profile: PublicProfile) {
    val c = MvTheme.colors
    val numbers = remember { NumberFormat.getIntegerInstance() }
    val cardShape = MvTheme.shapes.card
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(24.dp)) {
        // Dua kotak angka berdampingan: angka besar di atas, keterangan di bawah.
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatTile(
                number = numbers.format(profile.minutes),
                label = stringResource(R.string.together_profile_minutes_label),
                modifier = Modifier.weight(1f),
            )
            StatTile(
                number = numbers.format(profile.plays),
                label = stringResource(R.string.together_profile_plays_label),
                modifier = Modifier.weight(1f),
            )
        }
        profile.persona?.let { key -> personaTitleRes(key) }?.let { res ->
            Row(
                Modifier.fillMaxWidth().mvSurface(MvSurfaceRole.Card, cardShape).padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText(stringResource(R.string.recap_persona_label), style = MvTheme.type.caption.copy(color = c.inkMuted), modifier = Modifier.weight(1f))
                BasicText(stringResource(res), style = MvTheme.type.bodyMedium.copy(color = c.ink, fontWeight = FontWeight.SemiBold))
            }
        }
        // Tiga angka variasi dengar, kecil dan rapat.
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MiniTile(numbers.format(profile.uniqueTracks), stringResource(R.string.together_profile_unique_tracks), Modifier.weight(1f))
            MiniTile(numbers.format(profile.uniqueArtists), stringResource(R.string.together_profile_unique_artists), Modifier.weight(1f))
            MiniTile("${profile.activeDays}/30", stringResource(R.string.together_profile_active_days), Modifier.weight(1f))
        }
        if (profile.weekly.size == 7 && profile.weekly.any { it > 0 }) {
            val days = remember { weekdayLabels() }
            val peak = profile.weekly.indices.maxByOrNull { profile.weekly[it] } ?: 0
            PatternCard(
                title = stringResource(R.string.together_profile_weekly),
                caption = stringResource(R.string.together_profile_weekly_peak, days[peak]),
                values = profile.weekly,
                labels = days,
                peak = peak,
            )
        }
        if (profile.hourly.size == 24 && profile.hourly.any { it > 0 }) {
            val peak = profile.hourly.indices.maxByOrNull { profile.hourly[it] } ?: 0
            PatternCard(
                title = stringResource(R.string.together_profile_hourly),
                caption = stringResource(R.string.together_profile_hourly_peak, "%02d.00".format(peak)),
                values = profile.hourly,
                labels = List(24) { if (it % 6 == 0) "%02d".format(it) else "" },
                peak = peak,
            )
        }
        if (profile.songs.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SectionHeader(stringResource(R.string.together_profile_songs))
                // Kartu sampul besar yang digeser mendatar, nomor urut di pojok sampul.
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    profile.songs.forEachIndexed { i, song ->
                        Column(Modifier.width(120.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(Modifier.size(120.dp).clip(RoundedCornerShape(14.dp)).background(c.veil(0.10f))) {
                                RemoteImage(url = song.cover, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                Box(
                                    Modifier.align(Alignment.TopStart).padding(6.dp).size(22.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    BasicText("${i + 1}", style = MvTheme.type.caption.copy(color = Color.White, fontWeight = FontWeight.SemiBold))
                                }
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                BasicText(song.title, style = MvTheme.type.bodyMedium.copy(color = c.ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                BasicText(
                                    if (song.count > 0) "${song.artist}  ·  " + stringResource(R.string.together_profile_plays_count, song.count) else song.artist,
                                    style = MvTheme.type.caption.copy(color = c.inkMuted),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
        if (profile.artists.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SectionHeader(stringResource(R.string.together_profile_artists))
                // Daftar baris dalam satu kartu: foto bulat kecil + nama.
                Column(Modifier.fillMaxWidth().mvSurface(MvSurfaceRole.Card, cardShape).padding(horizontal = 14.dp, vertical = 4.dp)) {
                    profile.artists.forEachIndexed { i, artist ->
                        if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(c.veil(0.08f)))
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(Modifier.size(40.dp).clip(CircleShape).background(c.veil(0.12f)), contentAlignment = Alignment.Center) {
                                if (artist.img != null) {
                                    RemoteImage(url = artist.img, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                } else {
                                    BasicText(initialsOf(artist.name), style = MvTheme.type.caption.copy(color = c.ink, fontWeight = FontWeight.SemiBold))
                                }
                            }
                            BasicText(artist.name, style = MvTheme.type.bodyMedium.copy(color = c.ink), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            if (artist.count > 0) {
                                BasicText(stringResource(R.string.together_profile_plays_count, artist.count), style = MvTheme.type.caption.copy(color = c.inkMuted), maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatTile(
    number: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    val c = MvTheme.colors
    Column(
        modifier.mvSurface(MvSurfaceRole.Card, MvTheme.shapes.card).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        BasicText(number, style = MvTheme.type.pageTitle.copy(color = c.ink, fontSize = 26.sp, lineHeight = 30.sp), maxLines = 1)
        BasicText(label, style = MvTheme.type.caption.copy(color = c.inkMuted))
    }
}

@Composable
private fun SectionHeader(title: String) {
    val c = MvTheme.colors
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
        BasicText(title, style = MvTheme.type.sectionTitle.copy(color = c.ink), modifier = Modifier.weight(1f))
        BasicText(stringResource(R.string.together_profile_30_days), style = MvTheme.type.caption.copy(color = c.inkMuted))
    }
}

private fun personaTitleRes(key: String): Int? =
    when (key) {
        "Newcomer" -> R.string.recap_persona_newcomer
        "Loyalist" -> R.string.recap_persona_loyalist
        "NightOwl" -> R.string.recap_persona_nightowl
        "EarlyBird" -> R.string.recap_persona_earlybird
        "Repeater" -> R.string.recap_persona_repeater
        "Explorer" -> R.string.recap_persona_explorer
        "Balanced" -> R.string.recap_persona_balanced
        else -> null
    }

/** Nama hari singkat menurut bahasa perangkat, urut Senin..Minggu. */
private fun weekdayLabels(): List<String> {
    val names = java.text.DateFormatSymbols.getInstance().shortWeekdays // indeks 1 = Minggu ... 7 = Sabtu
    return List(7) { names[((it + 1) % 7) + 1] }
}

@Composable
private fun MiniTile(
    number: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    val c = MvTheme.colors
    Column(
        modifier.mvSurface(MvSurfaceRole.Card, MvTheme.shapes.card).padding(horizontal = 12.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        BasicText(number, style = MvTheme.type.sectionTitle.copy(color = c.ink), maxLines = 1)
        BasicText(label, style = MvTheme.type.caption.copy(color = c.inkMuted), maxLines = 2)
    }
}

/** Kartu batang kecil: tinggi batang sebanding nilai, batang puncak berwarna aksen. [labels] sejajar [values] (boleh kosong per batang). */
@Composable
private fun PatternCard(
    title: String,
    caption: String,
    values: List<Int>,
    labels: List<String>,
    peak: Int,
) {
    val c = MvTheme.colors
    val max = (values.maxOrNull() ?: 1).coerceAtLeast(1)
    val chartHeight = 56.dp
    Column(
        Modifier.fillMaxWidth().mvSurface(MvSurfaceRole.Card, MvTheme.shapes.card).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            BasicText(title, style = MvTheme.type.bodyMedium.copy(color = c.ink), modifier = Modifier.weight(1f))
            BasicText(caption, style = MvTheme.type.caption.copy(color = c.inkMuted))
        }
        Row(Modifier.fillMaxWidth().height(chartHeight), horizontalArrangement = Arrangement.spacedBy(if (values.size > 10) 3.dp else 8.dp), verticalAlignment = Alignment.Bottom) {
            values.forEachIndexed { i, v ->
                val frac = (v.toFloat() / max).coerceIn(0f, 1f)
                Box(
                    Modifier
                        .weight(1f)
                        .height(maxOf(3.dp, chartHeight * frac))
                        .clip(RoundedCornerShape(3.dp))
                        .background(if (i == peak) c.accent else c.veil(0.18f)),
                )
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (values.size > 10) 3.dp else 8.dp)) {
            labels.forEach { l ->
                BasicText(
                    l,
                    style = MvTheme.type.caption.copy(color = c.inkMuted, textAlign = TextAlign.Center, fontSize = 10.sp),
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/**
 * Profil SENDIRI dari data perangkat (riwayat putar + playlist), bentuknya sama dengan profil dari server, jadi lembar yang sama bisa
 * menampilkannya. Selalu ada (angka nol untuk pengguna baru). Tanggal gabung = waktu pasang aplikasi pertama kali di perangkat ini.
 */
@Composable
internal fun rememberOwnProfile(
    name: String,
    photoUrl: String?,
): PublicProfile {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val app = ctx.applicationContext as? id.my.aurely.app.AurelyApp
    // Tanggal gabung profil sendiri = pertama kali aplikasi dipasang di perangkat ini (belum ada tanggal buat akun yang bisa dibaca).
    val installedAt = remember(ctx) { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).firstInstallTime }.getOrDefault(0L) }
    val logFlow = remember(app) { app?.playLogRepository?.entries() ?: kotlinx.coroutines.flow.flowOf(emptyList()) }
    val listsFlow = remember(app) { app?.userPlaylistRepository?.playlistsShared ?: kotlinx.coroutines.flow.flowOf(emptyList()) }
    val log by logFlow.collectAsState(emptyList())
    val lists by listsFlow.collectAsState(emptyList())
    var username by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { id.my.aurely.app.friends.Friends.ownUsername { username = it } }
    return remember(log, lists, name, photoUrl, installedAt, username) {
        val liked = id.my.aurely.shared.domain.playlist.LIKED_ID
        val zone = java.util.TimeZone.getDefault()
        val s =
            id.my.aurely.shared.together.buildProfileSummary(
                log,
                name,
                System.currentTimeMillis(),
                librarySongs = lists.flatMap { it.tracks }.distinctBy { it.id }.size,
                libraryPlaylists = lists.count { it.id != liked },
                libraryLikes = lists.firstOrNull { it.id == liked }?.tracks?.size ?: 0,
            ) { t -> zone.getOffset(t).toLong() }
        PublicProfile(
            id = "me",
            name = name,
            handle = username,
            avatar = photoUrl,
            sinceMs = installedAt,
            libSongs = s.libSongs,
            libLists = s.libLists,
            libLikes = s.libLikes,
            totalPlays = s.totalPlays,
            topArtist = s.topArtist,
            persona = s.persona,
            hourly = s.hourly,
            weekly = s.weekly,
            uniqueTracks = s.uniqueTracks,
            uniqueArtists = s.uniqueArtists,
            activeDays = s.activeDays,
            newTracks = s.newTracks,
            minutes = s.minutes,
            plays = s.plays,
            songs = s.songs,
            artists = s.artists,
        )
    }
}
