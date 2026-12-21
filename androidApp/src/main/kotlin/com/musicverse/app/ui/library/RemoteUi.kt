package com.musicverse.app.ui.library

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.RepeatMode
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvButton
import com.musicverse.app.designsystem.MvButtonVariant
import com.musicverse.app.designsystem.MvIcon
import com.musicverse.app.designsystem.MvIconButton
import com.musicverse.app.designsystem.MvIcons
import com.musicverse.app.designsystem.MvSpinner
import com.musicverse.app.designsystem.MvSurfaceRole
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvAnimatedColor
import com.musicverse.app.designsystem.mvClickable
import com.musicverse.app.designsystem.mvIn
import com.musicverse.app.designsystem.mvPressScale
import com.musicverse.app.designsystem.mvSurface
import com.musicverse.app.designsystem.mvSwap
import com.musicverse.app.ui.image.CoverImage
import com.musicverse.app.ui.search.CoverMosaic
import com.musicverse.app.ui.search.SearchIcons
import com.musicverse.shared.library.RemoteSort
import com.musicverse.shared.sync.RemotePlaylistRef
import kotlin.math.roundToInt

/*
 * Sistem desain halaman Pustaka remote (Spotify + YouTube Music): satu set komponen untuk daftar DAN detail playlist.
 * Skala: gutter 16 dp, jarak antarbaris 8 dp, sampul baris 56 dp (lagu 48 dp), sampul hero 200 dp, ikon 20-24 dp.
 * Permukaan: latar `bg`, kartu `card`/`raised` hanya untuk pesan dan panel; pemisah = garis 1 dp `line`. Sudut: sampul
 * `rowLarge`, kolom cari + panel `surface`; bundar penuh hanya untuk artis dan bilah progres.
 */

internal val RemoteRowArtwork = 56.dp
internal val RemoteHeroArtwork = 200.dp

/** Lima keadaan sinkron yang dibedakan di detail: lihat [remoteSyncState]. */
internal enum class RemoteSyncState { NotSynced, Syncing, Synced, InLibrary, NeedsAttention }

/**
 * Prioritas: sedang jalan > perlu diperiksa (gagal / ada lagu tak ditemukan) > berhasil di sesi ini > sudah ada di
 * MusicVerse (dari sesi lalu) > belum disinkronkan.
 */
internal fun remoteSyncState(
    open: RemoteOpen,
    attention: Boolean,
): RemoteSyncState =
    when {
        open.adding -> RemoteSyncState.Syncing
        open.syncFailed || attention -> RemoteSyncState.NeedsAttention
        open.syncedAtMs != null -> RemoteSyncState.Synced
        open.inLibrary -> RemoteSyncState.InLibrary
        else -> RemoteSyncState.NotSynced
    }

/* ------------------------------------------------ navigasi ------------------------------------------------ */

/** Baris atas: tombol kembali (ikon saja, target sentuh penuh) + judul kecil opsional. Ikon sejajar dengan gutter. */
@Composable
internal fun RemoteTopBar(
    title: String?,
    gutter: Dp,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    val c = MvTheme.colors
    Row(
        modifier
            .fillMaxWidth()
            // Latar pekat + jarak atas/bawah: bilah ini dipakai sebagai stickyHeader, jadi isi yang lewat di belakangnya tidak tembus.
            .background(c.bg.copy(alpha = 0.92f))
            .padding(start = (gutter - 12.dp).coerceAtLeast(0.dp), end = (gutter - 12.dp).coerceAtLeast(0.dp))
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MvIconButton(
            icon = SearchIcons.ArrowLeft,
            contentDescription = stringResource(R.string.remote_back),
            onClick = onBack,
            tint = c.ink,
        )
        if (title != null) {
            BasicText(
                title,
                style = MvTheme.type.bodyMedium.copy(color = c.inkMuted),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(start = 4.dp),
            )
        } else {
            Spacer(Modifier.weight(1f))
        }
        trailing?.invoke()
    }
}

/**
 * Tab kategori bergaya garis bawah (bukan chip): teks, satu garis aksen 2 dp yang MELUNCUR + melebar ke tab terpilih,
 * dan garis pemisah tipis di dasar. Boleh digeser mendatar di layar sempit.
 */
@Composable
internal fun RemoteTabs(
    tabs: List<Pair<RemoteTab, Int>>,
    selected: RemoteTab,
    onSelect: (RemoteTab) -> Unit,
    gutter: Dp,
    modifier: Modifier = Modifier,
) {
    val c = MvTheme.colors
    val motion = MvTheme.motion
    val density = LocalDensity.current
    val bounds = remember { mutableStateMapOf<RemoteTab, Pair<Float, Float>>() }
    Column(modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            Row(Modifier.padding(start = gutter, end = gutter)) {
                tabs.forEachIndexed { i, (tab, label) ->
                    val on = tab == selected
                    val tone by mvAnimatedColor(if (on) c.ink else c.inkMuted, "remoteTab")
                    BasicText(
                        stringResource(label),
                        style = MvTheme.type.button.copy(color = tone),
                        maxLines = 1,
                        modifier =
                            Modifier
                                .onGloballyPositioned { bounds[tab] = it.positionInParent().x to it.size.width.toFloat() }
                                .clickable(role = Role.Tab) { onSelect(tab) }
                                .padding(start = if (i == 0) 0.dp else 14.dp, end = 14.dp, top = 12.dp, bottom = 12.dp),
                    )
                }
            }
            val target = bounds[selected]
            if (target != null) {
                val x by animateFloatAsState(target.first, tween(motion.ms(260), easing = motion.standard), label = "tabX")
                val w by animateFloatAsState(target.second, tween(motion.ms(260), easing = motion.standard), label = "tabW")
                // Garis hanya selebar teks: buang bantalan kanan 14 dp (dan kiri 14 dp untuk tab non-pertama).
                val inset = with(density) { 14.dp.toPx() }
                val isFirst = selected == tabs.firstOrNull()?.first
                val left = x + if (isFirst) 0f else inset
                val width = w - inset - if (isFirst) 0f else inset
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .offset { IntOffset(left.roundToInt() + with(density) { gutter.roundToPx() }, 0) }
                        .width(with(density) { width.coerceAtLeast(0f).toDp() })
                        .height(2.dp)
                        .clip(CircleShape)
                        .background(c.accent),
                )
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
    }
}

/* ------------------------------------------------ cari + urut ------------------------------------------------ */

/** Cari (kolom persegi membulat) + baris kecil "jumlah" di kiri dan tombol Urutkan yang berputar di kanan. */
@Composable
internal fun RemoteSearchSort(
    query: String,
    onQuery: (String) -> Unit,
    sort: RemoteSort,
    onSort: () -> Unit,
    countText: String,
    gutter: Dp,
    modifier: Modifier = Modifier,
) {
    val c = MvTheme.colors
    Column(modifier.fillMaxWidth().padding(horizontal = gutter), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        com.musicverse.app.ui.search.FilterField(
            value = query,
            onValueChange = onQuery,
            placeholder = stringResource(R.string.remote_search_hint),
            shape = MvTheme.shapes.rowLarge,
        )
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            BasicText(countText, style = MvTheme.type.caption.copy(color = c.inkMuted), modifier = Modifier.weight(1f))
            val label =
                stringResource(
                    when (sort) {
                        RemoteSort.Default -> R.string.remote_sort_default
                        RemoteSort.Name -> R.string.remote_sort_name
                        RemoteSort.MostSongs -> R.string.remote_sort_songs
                    },
                )
            BasicText(
                stringResource(R.string.remote_sort_label, label),
                style = MvTheme.type.caption.copy(color = c.ink),
                modifier =
                    Modifier
                        .clip(MvTheme.shapes.thumb)
                        .clickable(role = Role.Button, onClick = onSort)
                        .padding(horizontal = 8.dp, vertical = 8.dp),
            )
        }
    }
}

/* ------------------------------------------------ sampul + baris ------------------------------------------------ */

/**
 * Sampul dengan garis tepi tipis. [savedDescription] != null = tanda "sudah ada di MusicVerse": lencana centang aksen
 * kecil di pojok kanan bawah (ringkas, menggantikan baris teks yang berulang).
 */
@Composable
internal fun RemoteArtwork(
    url: String?,
    seed: String,
    size: Dp,
    shape: Shape,
    modifier: Modifier = Modifier,
    savedDescription: String? = null,
    mosaic: List<String> = emptyList(),
) {
    val c = MvTheme.colors
    Box(modifier.size(size)) {
        Box(Modifier.fillMaxSize().clip(shape).border(1.dp, c.line, shape)) {
            if (url.isNullOrBlank() && mosaic.size >= 2) {
                CoverMosaic(mosaic, seed, Modifier.fillMaxSize())
            } else {
                CoverImage(url ?: mosaic.firstOrNull(), seed, Modifier.fillMaxSize())
            }
        }
        if (savedDescription != null) {
            val badge = if (size >= 120.dp) 24.dp else 20.dp
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = 4.dp, y = 4.dp)
                    .size(badge)
                    .clip(CircleShape)
                    .background(c.bg)
                    .padding(2.dp)
                    .clip(CircleShape)
                    .background(c.accent),
                contentAlignment = Alignment.Center,
            ) {
                MvIcon(MvIcons.Check, contentDescription = savedDescription, tint = c.onAccent, size = badge - 10.dp)
            }
        }
    }
}

/** Satu baris daftar akun: sampul, nama, jumlah lagu. Seluruh baris = satu target sentuh dengan tekan halus. */
@Composable
internal fun RemoteRow(
    ref: RemotePlaylistRef,
    round: Boolean,
    saved: Boolean,
    savedDescription: String,
    gutter: Dp,
    index: Int,
    onClick: () -> Unit,
) {
    val c = MvTheme.colors
    val source = remember { MutableInteractionSource() }
    Row(
        Modifier
            .fillMaxWidth()
            .mvIn(index)
            .mvPressScale(source, 0.985f)
            .mvClickable(source, true, onClick)
            .padding(horizontal = gutter, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RemoteArtwork(
            url = ref.coverUrl,
            seed = ref.id,
            size = RemoteRowArtwork,
            shape = if (round) CircleShape else MvTheme.shapes.rowLarge,
            savedDescription = if (saved) savedDescription else null,
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            BasicText(ref.name, style = MvTheme.type.rowTitle.copy(color = c.ink), maxLines = 2, overflow = TextOverflow.Ellipsis)
            ref.trackCount?.let {
                BasicText(stringResource(R.string.remote_songs, it), style = MvTheme.type.caption.copy(color = c.inkMuted), maxLines = 1)
            }
        }
    }
}

/* ------------------------------------------------ keadaan: memuat / kosong / galat ------------------------------------------------ */

/** Kerangka baris saat memuat (denyut alpha pelan; diam bila "kurangi gerakan"). */
@Composable
internal fun RemoteSkeletonRows(
    gutter: Dp,
    round: Boolean,
    count: Int = 6,
) {
    val c = MvTheme.colors
    val alpha =
        if (MvTheme.motion.reduce) {
            0.6f
        } else {
            val t = rememberInfiniteTransition(label = "skeleton")
            val a by t.animateFloat(0.45f, 0.9f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "skeletonAlpha")
            a
        }
    Column(Modifier.fillMaxWidth().alpha(alpha), verticalArrangement = Arrangement.spacedBy(0.dp)) {
        repeat(count) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = gutter, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(RemoteRowArtwork).clip(if (round) CircleShape else MvTheme.shapes.rowLarge).background(c.veil(0.08f)))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.width(150.dp).height(12.dp).clip(MvTheme.shapes.thumb).background(c.veil(0.08f)))
                    Box(Modifier.width(80.dp).height(10.dp).clip(MvTheme.shapes.thumb).background(c.veil(0.06f)))
                }
            }
        }
    }
}

/** Keadaan kosong / galat seragam: ikon, teks, kode galat kecil, dan satu tindakan opsional. */
@Composable
internal fun RemoteMessageBlock(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    gutter: Dp,
    detail: String? = null,
    actionLabel: String? = null,
    onAction: () -> Unit = {},
    tint: Color = MvTheme.colors.inkFaint,
) {
    val c = MvTheme.colors
    Column(
        Modifier.fillMaxWidth().padding(horizontal = gutter, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Bloub menggantikan ikon: galat (tint = danger) = tanda seru, selainnya awan berkedip. [icon] tidak dipakai lagi.
        val isError = tint == c.danger
        com.musicverse.app.designsystem.Bloub(
            mood = if (isError) com.musicverse.app.designsystem.BloubMood.Alert else com.musicverse.app.designsystem.BloubMood.Idle,
            size = 56.dp,
            body = if (isError) c.danger else c.accent,
            eye = c.bg,
            playful = !isError,
        )
        BasicText(text, style = MvTheme.type.body.copy(color = c.inkMuted))
        if (detail != null) BasicText(detail, style = MvTheme.type.caption.copy(color = c.inkFaint))
        if (actionLabel != null) MvButton(actionLabel, onAction, variant = MvButtonVariant.Secondary)
    }
}

/** Pesan satu kali (hasil sinkron / galat): garis aksen di kiri, ketuk untuk menutup. */
@Composable
internal fun RemoteNotice(
    text: String,
    gutter: Dp,
    onDismiss: () -> Unit,
    isError: Boolean = false,
) {
    val c = MvTheme.colors
    val shape = MvTheme.shapes.surface
    Row(
        Modifier
            .padding(horizontal = gutter)
            .fillMaxWidth()
            .clip(shape)
            .mvSurface(MvSurfaceRole.Card, shape)
            .clickable(role = Role.Button, onClick = onDismiss)
            .mvIn(0)
            .height(IntrinsicSize.Min),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Pesan bisa bertingkat (rincian lagu yang dilewati): bilah aksen ikut setinggi isi, minimal 44 dp.
        Box(Modifier.width(3.dp).fillMaxHeight().heightIn(min = 44.dp).background(if (isError) c.danger else c.accent))
        BasicText(text, style = MvTheme.type.body.copy(color = c.ink), modifier = Modifier.weight(1f).padding(horizontal = 14.dp, vertical = 12.dp))
    }
}

/* ------------------------------------------------ status sinkron ------------------------------------------------ */

/** Penanda status: ikon + label yang berganti dengan memudar + naik tipis; warna meluncur antar keadaan. */
@Composable
internal fun RemoteSyncStatus(
    state: RemoteSyncState,
    lastSynced: String?,
    modifier: Modifier = Modifier,
) {
    val c = MvTheme.colors
    val tone by
        mvAnimatedColor(
            when (state) {
                RemoteSyncState.Synced, RemoteSyncState.InLibrary -> c.accent
                RemoteSyncState.NeedsAttention -> c.danger
                else -> c.inkMuted
            },
            "syncTone",
        )
    val swap = mvSwap()
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
            AnimatedContent(targetState = state, transitionSpec = { swap }, label = "syncGlyph") { s ->
                when (s) {
                    RemoteSyncState.Syncing -> MvSpinner(tone, 20.dp)
                    RemoteSyncState.Synced -> MvIcon(MvIcons.CheckCircle, contentDescription = null, tint = tone, size = 22.dp)
                    RemoteSyncState.InLibrary -> MvIcon(MvIcons.ListMusic, contentDescription = null, tint = tone, size = 22.dp)
                    RemoteSyncState.NeedsAttention -> MvIcon(LibraryIcons.AlertCircle, contentDescription = null, tint = tone, size = 22.dp)
                    RemoteSyncState.NotSynced -> Box(Modifier.size(18.dp).border(1.5.dp, tone, CircleShape))
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            AnimatedContent(targetState = state, transitionSpec = { swap }, label = "syncLabel") { s ->
                BasicText(
                    stringResource(
                        when (s) {
                            RemoteSyncState.NotSynced -> R.string.remote_status_not_synced
                            RemoteSyncState.Syncing -> R.string.remote_status_syncing
                            RemoteSyncState.Synced -> R.string.remote_status_synced
                            RemoteSyncState.InLibrary -> R.string.remote_status_in_library
                            RemoteSyncState.NeedsAttention -> R.string.remote_status_attention
                        },
                    ),
                    style = MvTheme.type.bodyMedium.copy(color = c.ink),
                )
            }
            val detail =
                lastSynced?.let { stringResource(R.string.remote_last_synced, it) }
                    ?: if (state == RemoteSyncState.InLibrary) stringResource(R.string.remote_in_library_hint) else null
            if (detail != null) BasicText(detail, style = MvTheme.type.caption.copy(color = c.inkMuted))
        }
    }
}
