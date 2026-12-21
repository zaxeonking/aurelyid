package com.musicverse.app.ui.together

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.designsystem.Bloub
import com.musicverse.app.designsystem.BloubMood
import com.musicverse.app.designsystem.MvIcon
import com.musicverse.app.designsystem.MvSurfaceRole
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvSurface
import com.musicverse.app.designsystem.mvTap
import com.musicverse.app.ui.player.PlayerIcons
import com.musicverse.app.ui.image.RemoteImage
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Tab halaman lobi Listen Together. */
internal enum class LobbyTab { Rooms, PublicChat }

/**
 * Satu room aktif di daftar lobi. [code] = kode room (ketuk = gabung). [coverUrl] null = ubin blob berinisial.
 * Server belum punya daftar room publik, jadi daftar ini kosong sampai endpoint-nya ada (lihat docs/catatan/CATATAN-listen-together-lobi.md).
 */
internal data class LobbyRoom(
    val code: String,
    val title: String,
    val host: String,
    val listeners: Int,
    val coverUrl: String? = null,
)

/**
 * Lobi Listen Together: kepala maskot Bloub di atas blob lembut, tab geser (Room / Obrolan publik), dua kartu aksi
 * berdampingan (Buka room / Gabung pakai kode), lalu daftar room aktif. Semua warna dari tema (aksen ikut tema).
 */
@Composable
internal fun TogetherLobby(
    tab: LobbyTab,
    onTab: (LobbyTab) -> Unit,
    rooms: List<LobbyRoom>,
    onCreate: () -> Unit,
    onJoinWithCode: () -> Unit,
    onJoinRoom: (LobbyRoom) -> Unit,
    modifier: Modifier = Modifier,
    /** true = daftar room publik belum selesai diambil: tampilkan loading, bukan "belum ada room". */
    roomsLoading: Boolean = false,
    /** Isi tab Obrolan publik. Diberi tinggi dari sisa layar (halaman tidak boleh bisa digulir saat tab ini tampil: daftar pesan menggulir sendiri). */
    publicChat: @Composable () -> Unit = {},
) {
    val c = MvTheme.colors
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        // Tab obrolan memberi tempat selega mungkin untuk pesan: kepala maskot disembunyikan.
        if (tab == LobbyTab.Rooms) {
            LobbyHero()
            Spacer(Modifier.height(18.dp))
        }
        LobbyTabs(tab, onTab)
        Spacer(Modifier.height(if (tab == LobbyTab.Rooms) 18.dp else 12.dp))
        when (tab) {
            LobbyTab.Rooms -> {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ActionTile(
                        icon = PlayerIcons.Plus,
                        title = stringResource(R.string.together_lobby_open_room),
                        hint = stringResource(R.string.together_lobby_open_room_hint),
                        filled = true,
                        blobSeed = 0,
                        onClick = onCreate,
                        modifier = Modifier.weight(1f),
                    )
                    ActionTile(
                        icon = PlayerIcons.Users,
                        title = stringResource(R.string.together_lobby_join_code),
                        hint = stringResource(R.string.together_lobby_join_code_hint),
                        filled = false,
                        blobSeed = 1,
                        onClick = onJoinWithCode,
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(26.dp))
                BasicText(
                    stringResource(R.string.together_lobby_active_rooms),
                    style = MvTheme.type.bodyMedium.copy(color = c.inkMuted),
                    modifier = Modifier.fillMaxWidth().padding(start = 4.dp).semantics { heading() },
                )
                Spacer(Modifier.height(8.dp))
                if (rooms.isEmpty() && roomsLoading) {
                    com.musicverse.app.designsystem.MvLoadingDotsBlock(height = 120.dp)
                } else if (rooms.isEmpty()) {
                    LobbyEmpty(
                        title = stringResource(R.string.together_lobby_no_rooms),
                        hint = stringResource(R.string.together_lobby_no_rooms_hint),
                    )
                } else {
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        rooms.forEachIndexed { i, room -> ActiveRoomRow(room, i) { onJoinRoom(room) } }
                    }
                }
            }
            LobbyTab.PublicChat -> {
                val shape = RoundedCornerShape(MvTheme.shapes.sheetRadius + 6.dp)
                Box(Modifier.weight(1f).fillMaxWidth().clip(shape).mvSurface(MvSurfaceRole.Raised, shape)) { publicChat() }
            }
        }
    }
}

/** Kepala: dua blob aksen yang pelan berputar di belakang Bloub, judul dan keterangan di bawahnya. */
@Composable
private fun LobbyHero() {
    val c = MvTheme.colors
    val reduce = MvTheme.motion.reduce
    // Satu animasi tak berujung, hanya dibaca di fase gambar. Kurangi gerak = diam.
    val spin = remember { Animatable(0f) }
    LaunchedEffect(reduce) {
        if (!reduce) {
            while (true) {
                spin.snapTo(0f)
                spin.animateTo(1f, tween(22_000, easing = LinearEasing))
            }
        }
    }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(168.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(168.dp)) {
                val t = spin.value * 2f * PI.toFloat()
                drawBlob(center, size.minDimension * 0.40f, t, c.accent.copy(alpha = 0.20f), lobes = 5, wobble = 0.12f)
                drawBlob(
                    Offset(center.x + size.width * 0.07f, center.y + size.height * 0.05f),
                    size.minDimension * 0.30f, -t * 1.4f + 1f, c.accent.copy(alpha = 0.16f), lobes = 4, wobble = 0.16f,
                )
            }
            Bloub(
                mood = BloubMood.Idle,
                size = 84.dp,
                contentDescription = stringResource(R.string.together_lobby_mascot),
                playful = true,
            )
        }
        BasicText(
            stringResource(R.string.together_title),
            style = MvTheme.type.sectionTitle.copy(color = c.ink, textAlign = TextAlign.Center),
            modifier = Modifier.semantics { heading() },
        )
        Spacer(Modifier.height(4.dp))
        BasicText(
            stringResource(R.string.together_menu_hint),
            style = MvTheme.type.body.copy(color = c.inkMuted, textAlign = TextAlign.Center),
        )
    }
}

/** Tab geser: kapsul aksen tipis meluncur di bawah label terpilih (pegas ringan lewat tween, tanpa pantulan). */
@Composable
private fun LobbyTabs(
    tab: LobbyTab,
    onTab: (LobbyTab) -> Unit,
) {
    val c = MvTheme.colors
    val motion = MvTheme.motion
    val pos by animateFloatAsState(
        if (tab == LobbyTab.Rooms) 0f else 1f,
        tween(motion.ms(260), easing = motion.standard),
        label = "lobby-tab",
    )
    val shape = CircleShape
    BoxWithConstraints(Modifier.fillMaxWidth().height(48.dp).clip(shape).background(c.veil(0.08f))) {
        val half = maxWidth / 2
        Box(
            Modifier.offset(x = half * pos).width(half).fillMaxHeight().padding(4.dp)
                .clip(shape).background(c.accent.copy(alpha = 0.22f)),
        )
        Row(Modifier.fillMaxWidth().fillMaxHeight()) {
            TabLabel(stringResource(R.string.together_lobby_tab_rooms), PlayerIcons.Users, tab == LobbyTab.Rooms, Modifier.weight(1f)) { onTab(LobbyTab.Rooms) }
            TabLabel(stringResource(R.string.together_lobby_tab_public), PlayerIcons.Chat, tab == LobbyTab.PublicChat, Modifier.weight(1f)) { onTab(LobbyTab.PublicChat) }
        }
    }
}

@Composable
private fun TabLabel(
    text: String,
    icon: ImageVector,
    selected: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val c = MvTheme.colors
    Row(
        modifier.fillMaxHeight().mvTap(0.96f, onClick = onClick)
            .semantics { role = Role.Tab; this.selected = selected },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MvIcon(icon, contentDescription = null, tint = if (selected) c.ink else c.inkMuted, size = 18.dp)
        Spacer(Modifier.width(8.dp))
        BasicText(text, style = MvTheme.type.bodyMedium.copy(color = if (selected) c.ink else c.inkMuted), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Kartu aksi berdampingan; blob aksen samar di pojok kanan atas jadi hiasan. [filled] = kartu utama berlatar aksen. */
@Composable
private fun ActionTile(
    icon: ImageVector,
    title: String,
    hint: String,
    filled: Boolean,
    blobSeed: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = MvTheme.colors
    val shape = RoundedCornerShape(MvTheme.shapes.sheetRadius + 6.dp)
    val fg = if (filled) c.onAccent else c.ink
    val sub = if (filled) c.onAccent.copy(alpha = 0.72f) else c.inkMuted
    val base = if (filled) Modifier.clip(shape).background(c.accent) else Modifier.clip(shape).mvSurface(MvSurfaceRole.Raised, shape)
    Box(modifier.then(base).mvTap(0.97f, onClick = onClick)) {
        Canvas(Modifier.matchParentSize()) {
            drawBlob(
                Offset(size.width * 0.86f, size.height * 0.12f), size.minDimension * 0.34f, blobSeed * 1.7f,
                (if (filled) c.onAccent else c.accent).copy(alpha = if (filled) 0.14f else 0.12f), lobes = 5, wobble = 0.14f,
            )
        }
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(if (filled) c.onAccent.copy(alpha = 0.18f) else c.accent.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center,
            ) { MvIcon(icon, contentDescription = null, tint = fg, size = 22.dp) }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                BasicText(title, style = MvTheme.type.bodyMedium.copy(color = fg), maxLines = 2)
                BasicText(hint, style = MvTheme.type.caption.copy(color = sub), maxLines = 2)
            }
        }
    }
}

/** Baris room aktif: ubin blob berinisial (warna digeser per baris), judul, host dan jumlah pendengar. */
@Composable
private fun ActiveRoomRow(
    room: LobbyRoom,
    index: Int,
    onClick: () -> Unit,
) {
    val c = MvTheme.colors
    val tint = c.accent.copy(alpha = 0.18f)
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(MvTheme.shapes.sheetRadius)).mvTap(0.98f, onClick = onClick).padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(56.dp)) { drawBlob(center, size.minDimension * 0.46f, index * 0.9f, tint, lobes = 6, wobble = 0.08f) }
            BasicText(room.title.trim().firstOrNull()?.uppercase() ?: "♪", style = MvTheme.type.bodyMedium.copy(color = c.ink))
            RemoteImage(url = room.coverUrl, modifier = Modifier.fillMaxSize())
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            BasicText(room.title, style = MvTheme.type.bodyMedium.copy(color = c.ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicText(
                stringResource(R.string.together_lobby_room_meta, room.host, room.listeners),
                style = MvTheme.type.caption.copy(color = c.inkMuted), maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Keadaan kosong lobi: Bloub kecil + judul + keterangan. */
@Composable
private fun LobbyEmpty(
    title: String,
    hint: String,
) {
    val c = MvTheme.colors
    Column(
        Modifier.fillMaxWidth().padding(vertical = 22.dp).semantics(mergeDescendants = true) { contentDescription = title },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Bloub(mood = BloubMood.Idle, size = 44.dp, playful = true, tappable = false)
        BasicText(title, style = MvTheme.type.bodyMedium.copy(color = c.ink, textAlign = TextAlign.Center))
        BasicText(hint, style = MvTheme.type.caption.copy(color = c.inkMuted, textAlign = TextAlign.Center))
    }
}

/**
 * Blob organik: lingkaran yang tepinya bergelombang [lobes] kali dengan simpangan [wobble] (pecahan radius), diputar [phase].
 * Dibangun dari titik kutub lalu disambung kurva halus (quadratic lewat titik tengah), tanpa aset.
 */
private fun DrawScope.drawBlob(
    center: Offset,
    radius: Float,
    phase: Float,
    color: Color,
    lobes: Int,
    wobble: Float,
) {
    val n = 36
    val pts =
        List(n) { i ->
            val a = i.toFloat() / n * 2f * PI.toFloat()
            val r = radius * (1f + wobble * sin(lobes * a + phase) + wobble * 0.5f * cos((lobes - 2) * a - phase * 0.7f))
            Offset(center.x + r * cos(a), center.y + r * sin(a))
        }
    val path = Path()
    val first = Offset((pts[n - 1].x + pts[0].x) / 2f, (pts[n - 1].y + pts[0].y) / 2f)
    path.moveTo(first.x, first.y)
    for (i in 0 until n) {
        val p = pts[i]
        val nx = pts[(i + 1) % n]
        path.quadraticBezierTo(p.x, p.y, (p.x + nx.x) / 2f, (p.y + nx.y) / 2f)
    }
    path.close()
    drawPath(path, color)
}
