package com.musicverse.app.ui.home

import com.musicverse.app.designsystem.mvPressScale
import androidx.compose.foundation.background
import com.musicverse.app.designsystem.mvAnimatedColor
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.musicverse.app.designsystem.MvIcon
import com.musicverse.app.designsystem.MvIcons
import com.musicverse.app.designsystem.MvPlayingBars
import com.musicverse.app.designsystem.MvSkeleton
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.MvIconButton
import com.musicverse.app.designsystem.mvClickable
import com.musicverse.app.designsystem.mvCombinedClickable
import com.musicverse.app.designsystem.mvFocusRing
import com.musicverse.app.ui.image.CoverImage
import com.musicverse.shared.domain.history.recentKey
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.home.RowActivity
import com.musicverse.shared.home.ShelfItem
import com.musicverse.shared.home.showsBadge
import com.musicverse.shared.home.trackLabel

private val White75 = Color.White.copy(alpha = 0.75f)
private val CardShadow = Color.Black.copy(alpha = 0.4f)

/** Jarak antar blok Beranda (rapat seperti Mochy). Diberikan oleh tiap blok yang benar-benar tampil, bukan `LazyColumn`. */
val HomeBlockSpacing: Dp = 32.dp

/**
 * Judul bagian: susunan ala Mochy (keterangan kecil di ATAS judul, seluruh baris bisa diketuk bila punya tujuan)
 * dengan identitas MusicVerse (judul tebal + garis coral). [onClick] memunculkan panah di samping judul.
 */
@Composable
fun HomeSectionTitle(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    emoji: String? = null,
    onClick: (() -> Unit)? = null,
) {
    val c = MvTheme.colors
    val source = remember { MutableInteractionSource() }
    val tap =
        if (onClick == null) {
            Modifier
        } else {
            Modifier
                .mvPressScale(source, pressedScale = 0.98f)
                // Tanpa clip: bentuk kapsul memangkas ujung kiri garis coral dan teks.
                .mvFocusRing(source, MvTheme.shapes.thumb)
                .mvClickable(source, true, onClick)
        }
    Column(
        modifier = modifier.fillMaxWidth().padding(bottom = 12.dp).then(tap),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (subtitle != null) {
            BasicText(subtitle, style = MvTheme.type.caption.copy(color = c.inkMuted), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            BasicText(
                text = if (emoji != null) "$title $emoji" else title,
                style = MvTheme.type.homeSection.copy(color = c.ink),
                modifier = Modifier.weight(1f, fill = false).semantics { heading() },
            )
            if (onClick != null) MvIcon(MvIcons.ChevronRight, contentDescription = null, tint = c.inkMuted, size = MvTheme.dims.iconLarge)
        }
        Box(Modifier.width(36.dp).height(3.dp).clip(MvTheme.shapes.control).background(c.coral))
    }
}

/** Deretan menyamping yang menembus gutter halaman sampai tepi layar (legacy `HorizontalRow`: `-mx-4 px-4`). */
@Composable
fun HomeHorizontalRow(
    gutter: Dp,
    modifier: Modifier = Modifier,
    content: LazyListScope.() -> Unit,
) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = gutter),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

/** Tombol putar coral dekoratif (legacy `PlayDisc`); ketukan ditangani kartu pembungkusnya. */
@Composable
fun PlayDisc(
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val c = MvTheme.colors
    Box(
        modifier = modifier.size(size).clip(MvTheme.shapes.control).background(c.coral, MvTheme.shapes.control),
        contentAlignment = Alignment.Center,
    ) {
        MvIcon(MvIcons.Play, contentDescription = null, tint = c.onCoral, size = size * 0.45f)
    }
}

/** Kartu lagu/playlist/album satu ukuran untuk deretan menyamping (legacy `MediaCard`). */
@Composable
fun ShelfMediaCard(
    item: ShelfItem,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    MvShelfCard(
        title = item.title,
        subtitle = item.subtitle,
        onClick = onOpen,
        modifier = modifier.semantics { contentDescription = item.label },
        image = { CoverImage(item.coverUrl, item.seed) },
    )
}

/** Kartu lagu untuk deretan rekomendasi/"Dengar lagi" (legacy `TrackCard`). */
@Composable
fun TrackMediaCard(
    track: Track,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Kartu tidak punya ruang untuk baris \"Sudah ada di ...\": lencana centang di pojok sampul + dibacakan TalkBack.
    val savedIn = com.musicverse.app.ui.rememberSavedAnywhereLabel(track)
    MvShelfCard(
        title = track.title,
        subtitle = track.artistText.ifEmpty { null },
        onClick = onPlay,
        modifier = modifier.semantics { contentDescription = if (savedIn != null) "${trackLabel(track)}. $savedIn" else trackLabel(track) },
        onLongClick = com.musicverse.app.ui.rememberTrackLongPress(track),
        image = {
            CoverImage(track.coverUrl, "${track.title}${track.album}", title = track.title, artist = track.artistText)
            if (savedIn != null) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.5f)),
                    contentAlignment = Alignment.Center,
                ) { com.musicverse.app.designsystem.MvSavedMark() }
            }
        },
    )
}

/**
 * Kartu fitur (legacy `FeatureCard`): artwork penuh, judul besar di kiri bawah; [hero] = judul lebih besar + tombol
 * putar. Sudut daun tidak sama (besar kiri-atas, kecil kanan-bawah).
 */
@Composable
fun FeatureCard(
    item: ShelfItem,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    hero: Boolean = false,
) {
    val shape = if (hero) MvTheme.shapes.leaf(32.dp, 12.dp) else MvTheme.shapes.leaf(24.dp, 9.6.dp)
    val source = remember { MutableInteractionSource() }
    val titleStyle =
        MvTheme.type.cardTitle.copy(
            fontSize = if (hero) 24.8.sp else 15.7.sp,
            fontWeight = FontWeight.ExtraBold,
            lineHeight = (if (hero) 26.0 else 16.5).sp,
            color = Color.White,
        )
    Box(
        modifier =
            modifier
                .mvPressScale(source, pressedScale = 0.97f)
                .shadow(3.dp, shape, ambientColor = CardShadow, spotColor = CardShadow)
                .clip(shape)
                .mvFocusRing(source, shape)
                .mvClickable(source, true, onOpen)
                .semantics(mergeDescendants = true) { contentDescription = item.label },
    ) {
        CoverImage(item.coverUrl, item.seed)
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    listOf(Color.Transparent, Color.Black.copy(alpha = 0.15f), Color.Black.copy(alpha = 0.85f)),
                ),
            ),
        )
        Row(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                BasicText(item.title, style = titleStyle, maxLines = 2, overflow = TextOverflow.Ellipsis)
                item.subtitle?.let { text ->
                    BasicText(
                        text,
                        style = (if (hero) MvTheme.type.body else MvTheme.type.caption).copy(color = White75),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (hero) PlayDisc(44.dp)
        }
    }
}

/** Kartu majalah (legacy `EditorialCard`): artwork 4:5 (atau 16:10 bila [wide]) dengan judul dan keterangan di bawahnya. */
@Composable
fun EditorialCard(
    item: ShelfItem,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    wide: Boolean = false,
) {
    val c = MvTheme.colors
    val shape = MvTheme.shapes.leaf(24.dp, 9.6.dp)
    val source = remember { MutableInteractionSource() }
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .mvPressScale(source, pressedScale = 0.98f)
                .mvFocusRing(source, shape)
                .mvClickable(source, true, onOpen)
                .semantics(mergeDescendants = true) { contentDescription = item.label },
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(if (wide) 16f / 10f else 4f / 5f)
                .shadow(3.dp, shape, ambientColor = CardShadow, spotColor = CardShadow)
                .clip(shape),
        ) {
            CoverImage(item.coverUrl, item.seed)
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.50f))),
                ),
            )
            PlayDisc(36.dp, Modifier.align(Alignment.BottomEnd).padding(10.dp))
        }
        Column(Modifier.padding(horizontal = 2.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            BasicText(
                item.title,
                style = MvTheme.type.cardTitle.copy(fontSize = 15.7.sp, color = c.ink),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            item.subtitle?.let { text ->
                BasicText(
                    text,
                    style = MvTheme.type.body.copy(color = c.inkMuted),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Baris lagu ringkas (legacy `CompactTrackRow`): nomor urut (3 teratas coral), sampul 48 sudut `xl` dengan penanda
 * equalizer bila aktif, judul + artis. Aktif = latar aksen 10% dan judul aksen. Seluruh baris = putar dari lagu ini.
 * Tombol menu lagu (titik tiga) BELUM ada: menu lagu milik fase berikutnya.
 */
@Composable
fun CompactTrackRow(
    track: Track,
    current: Boolean,
    activity: RowActivity,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
    rank: Int? = null,
    /** Tahan lama membuka menu lagu; null = pakai menu umum `LocalTrackMenu` (bila terpasang). */
    onLongClick: (() -> Unit)? = null,
    /** Tombol `⋯` di kanan ("Opsi untuk <judul>"); null = tidak ada. */
    onMenu: (() -> Unit)? = null,
) {
    val c = MvTheme.colors
    val longPress = onLongClick ?: com.musicverse.app.ui.rememberTrackLongPress(track)
    val shape = MvTheme.shapes.rowLarge
    val rowShape = RoundedCornerShape(MvTheme.shapes.sheetRadius) // `rounded-2xl` = 16 dp
    val source = remember { MutableInteractionSource() }
    // Lagu/episode sudah tersimpan di Playlist saya, Koleksi, Lagu Disukai, atau Unduhan? Berlaku di semua layar yang memakai
    // baris ini (Cari, artis, album, jelajah, podcast, Semua lagu, Beranda), sama dengan halaman sync Spotify / YouTube Music.
    val savedIn = com.musicverse.app.ui.rememberSavedAnywhereLabel(track)
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .mvPressScale(source, pressedScale = 0.985f)
                .clip(rowShape)
                .then(if (current) Modifier.background(c.accent.copy(alpha = 0.10f)) else Modifier)
                .mvFocusRing(source, rowShape)
                .then(
                    if (longPress != null) {
                        Modifier.mvCombinedClickable(source, true, longPress, onPlay)
                    } else {
                        Modifier.mvClickable(source, true, onPlay)
                    },
                ).semantics(mergeDescendants = true) {
                    contentDescription = if (savedIn != null) "${trackLabel(track)}. $savedIn" else trackLabel(track)
                }
                .padding(6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (rank != null) {
            BasicText(
                rank.toString(),
                style =
                    MvTheme.type.rank.copy(
                        color = if (rank <= 3) c.coral else c.inkFaint,
                        textAlign = TextAlign.Center,
                    ),
                modifier = Modifier.width(24.dp),
            )
        }
        Box(
            Modifier
                .size(48.dp)
                .then(if (savedIn != null) Modifier.alpha(0.7f) else Modifier)
                .shadow(2.dp, shape, ambientColor = CardShadow, spotColor = CardShadow)
                .clip(shape),
        ) {
            CoverImage(track.coverUrl, "${track.title}${track.album}", title = track.title, artist = track.artistText)
            if (current && activity.showsBadge) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) {
                    MvPlayingBars(playing = activity == RowActivity.Playing, color = Color.White)
                }
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (savedIn != null) com.musicverse.app.designsystem.MvSavedMark()
                com.musicverse.app.designsystem.MvMarqueeText(
                    track.title,
                    style = MvTheme.type.rowTitleHome.copy(color = if (current) c.accent else c.ink),
                    active = current,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
            BasicText(
                track.artistText,
                style = MvTheme.type.body.copy(color = c.inkMuted),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (savedIn != null) com.musicverse.app.designsystem.MvSavedInLine(savedIn)
        }
        if (onMenu != null) {
            MvIconButton(
                MvIcons.MoreHorizontal,
                androidx.compose.ui.res.stringResource(com.musicverse.app.R.string.menu_options_for, track.title),
                onMenu,
            )
        }
    }
}

/** Daftar lagu ringkas satu kolom; [ranked] memberi nomor urut (tangga lagu). [currentKey] = `recentKey` lagu aktif. */
@Composable
fun CompactTrackList(
    tracks: List<Track>,
    limit: Int,
    currentKey: String?,
    activity: RowActivity,
    onPlay: (Int) -> Unit,
    modifier: Modifier = Modifier,
    ranked: Boolean = false,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        tracks.take(limit).forEachIndexed { i, track ->
            CompactTrackRow(
                track = track,
                current = currentKey != null && recentKey(track) == currentKey,
                activity = activity,
                onPlay = { onPlay(i) },
                rank = if (ranked) i + 1 else null,
            )
        }
    }
}

/** Kerangka kartu deretan saat dimuat (legacy `MediaCardSkeleton`). */
@Composable
fun MediaCardSkeleton(modifier: Modifier = Modifier) {
    Column(modifier.width(152.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        MvSkeleton(Modifier.fillMaxWidth().aspectRatio(1f), shape = MvTheme.shapes.card)
        MvSkeleton(Modifier.fillMaxWidth(0.8f).height(12.dp), shape = MvTheme.shapes.control)
        MvSkeleton(Modifier.fillMaxWidth(0.5f).height(12.dp), shape = MvTheme.shapes.control)
    }
}

/** Kerangka kartu fitur/majalah saat dimuat (legacy `FeatureSkeleton`, tinggi 17rem). */
@Composable
fun FeatureSkeleton(modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().height(272.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        MvSkeleton(Modifier.weight(3f).fillMaxSize(), shape = MvTheme.shapes.leaf(32.dp, 12.dp))
        Column(Modifier.weight(2f).fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            MvSkeleton(Modifier.weight(1f).fillMaxWidth(), shape = MvTheme.shapes.leaf(24.dp, 9.6.dp))
            MvSkeleton(Modifier.weight(1f).fillMaxWidth(), shape = MvTheme.shapes.leaf(24.dp, 9.6.dp))
        }
    }
}
