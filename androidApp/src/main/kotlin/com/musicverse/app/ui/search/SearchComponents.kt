package com.musicverse.app.ui.search

import com.musicverse.app.designsystem.mvAnimatedFloat
import com.musicverse.app.designsystem.mvIn
import com.musicverse.app.designsystem.mvPlace
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvButton
import com.musicverse.app.designsystem.MvButtonVariant
import com.musicverse.app.designsystem.MvIcon
import com.musicverse.app.designsystem.MvIcons
import com.musicverse.app.designsystem.MvSkeleton
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvSurface
import com.musicverse.app.designsystem.MvSurfaceRole
import com.musicverse.app.designsystem.mvClickable
import com.musicverse.app.designsystem.mvFocusRing
import com.musicverse.app.designsystem.mvPressScale
import com.musicverse.app.ui.home.CompactTrackRow
import com.musicverse.app.ui.image.CoverImage
import com.musicverse.shared.domain.catalog.Artist
import com.musicverse.shared.domain.history.recentKey
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.home.RowActivity
import com.musicverse.shared.navigation.AppRoute
import com.musicverse.shared.search.IndexedTrack
import com.musicverse.shared.search.shuffledWith
import kotlin.random.Random

/** Yang bagian-bagian layar Cari butuh dari luar; semuanya lambda supaya tidak mengenal `MusicVerseApp`/pemutar. */
@Immutable
class SearchEnv(
    val gutter: Dp,
    val currentKey: String?,
    val activity: RowActivity,
    val navigate: (AppRoute) -> Unit,
    val up: () -> Unit,
    val playTracks: (List<Track>, Int) -> Unit,
    val showToast: (String) -> Unit,
    /** Putar satu lagu di sekitar baris lirik pada detik tertentu (data lirik; offset + lead-in dihitung pemanggil akhir); bawaan memutar dari awal. */
    val playTrackAt: (Track, Double) -> Unit = { track, _ -> playTracks(listOf(track), 0) },
    /** Geser + menu lagu di baris hasil (PAR-SRCH); null = baris biasa. */
    val rows: SearchRowActions? = null,
    /** Mode pilih banyak (album/playlist katalog); null = tidak sedang memilih. */
    val select: SearchSelect? = null,
)

/** Mode pilih banyak: ketuk baris = pilih/batal pilih (tanpa memutar), geser dan menu dimatikan. */
class SearchSelect(
    val isSelected: (Track) -> Boolean,
    val toggle: (Track) -> Unit,
)

/** Aksi baris hasil Cari: geser kanan = antrean, kiri = suka (legacy `TrackRow`), `⋯`/tahan lama = menu lagu. */
class SearchRowActions(
    val hintFor: (Track, com.musicverse.shared.library.SwipeDirection) -> com.musicverse.shared.library.SwipeHint,
    val onSwipe: (Track, com.musicverse.shared.library.SwipeDirection) -> Unit,
    val onMenu: (Track) -> Unit,
)

/** Tombol kembali bergaya kaca (legacy `.back-glass`): ikon panah + teks. */
@Composable
fun BackPill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** Legacy `back-glass`: `h-10 px-4 gap-2`, ikon 16 dp, teks `text-sm`. Bawaan = ukuran lama (44 / 12 / 4 / ikon 20). */
    legacySize: Boolean = false,
    /** Menempel di atas saat halaman digulir: diberi latar pekat supaya isi yang lewat di belakangnya tidak tembus. */
    pinned: Boolean = false,
) {
    val c = MvTheme.colors
    val source = remember { MutableInteractionSource() }
    val shape = MvTheme.shapes.control
    Row(
        modifier =
            modifier
                // Menempel di bawah header: beri jarak supaya tidak mentok.
                .then(if (pinned) Modifier.padding(top = 8.dp) else Modifier)
                .mvPressScale(source)
                .heightIn(min = if (legacySize) 40.dp else MvTheme.dims.touch)
                .clip(shape)
                .then(if (pinned) Modifier.background(c.bg.copy(alpha = 0.92f), shape) else Modifier)
                .mvSurface(MvSurfaceRole.Raised, shape)
                .mvFocusRing(source, shape)
                .mvClickable(source, true, onClick)
                .padding(horizontal = if (legacySize) 16.dp else 12.dp),
        horizontalArrangement = Arrangement.spacedBy(if (legacySize) 8.dp else 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MvIcon(SearchIcons.ArrowLeft, contentDescription = null, tint = c.ink, size = if (legacySize) 16.dp else MvTheme.dims.icon)
        BasicText(text, style = MvTheme.type.bodyMedium.copy(color = c.ink))
    }
}

/**
 * Baris lagu untuk daftar `LazyColumn`: tiap [IndexedTrack] memutar [queue] dari [IndexedTrack.index] (indeks asli,
 * aman walau daftar sedang disaring, legacy `trackSearch.ts`). Kunci item = `"$keyPrefix:$index"`.
 */
fun LazyListScope.trackItems(
    keyPrefix: String,
    entries: List<IndexedTrack>,
    queue: List<Track>,
    env: SearchEnv,
    /** Baris terkunci (pengecekan ketersediaan): diredupkan dan ketukan diabaikan. */
    locked: (Track) -> Boolean = { false },
) {
    items(entries, contentType = { "SearchComponents:items:127" }, key = { "$keyPrefix:${it.index}" }) { entry ->
        Box(mvPlace().mvIn(entry.index)) {
            val isLocked = locked(entry.track)
            val rows = env.rows
            val row: @Composable (Modifier) -> Unit = { m ->
                CompactTrackRow(
                    track = entry.track,
                    current = env.currentKey != null && recentKey(entry.track) == env.currentKey,
                    activity = env.activity,
                    onPlay = { if (!isLocked) env.playTracks(queue, entry.index) },
                    modifier = m,
                    onLongClick = rows?.let { { if (!isLocked) it.onMenu(entry.track) } },
                    onMenu = rows?.let { { if (!isLocked) it.onMenu(entry.track) } },
                )
            }
            val outer = Modifier.padding(horizontal = env.gutter).then(if (isLocked) Modifier.alpha(0.5f) else Modifier)
            val select = env.select
            if (select != null) {
                val picked = select.isSelected(entry.track)
                val c = MvTheme.colors
                Box(
                    outer.background(
                        if (picked) c.accent.copy(alpha = 0.16f) else androidx.compose.ui.graphics.Color.Transparent,
                        MvTheme.shapes.rowLarge,
                    ),
                ) {
                    CompactTrackRow(
                        track = entry.track,
                        current = false,
                        activity = env.activity,
                        onPlay = { select.toggle(entry.track) },
                        onLongClick = { select.toggle(entry.track) },
                        onMenu = null,
                    )
                    if (picked) {
                        Box(Modifier.align(Alignment.CenterEnd).padding(end = 12.dp)) {
                            MvIcon(com.musicverse.app.ui.library.LibraryIcons.Check, contentDescription = null, tint = c.accent, size = 20.dp)
                        }
                    }
                }
            } else if (rows != null && !isLocked) {
                com.musicverse.app.ui.library.SwipeableRow(
                    hintFor = { dir -> rows.hintFor(entry.track, dir) },
                    onSwipe = { dir -> rows.onSwipe(entry.track, dir) },
                    modifier = outer,
                ) { row(Modifier) }
            } else {
                row(outer)
            }
        }
}
}

/** "Putar semua" + "Acak" (legacy: `playList(tracks, 0)` dan `playAll(acak)`). */
@Composable
fun PlayAllRow(
    tracks: List<Track>,
    env: SearchEnv,
    modifier: Modifier = Modifier,
    /** False selama cek ketersediaan berjalan (legacy `playAllDisabled={checking}`); Acak ikut dikunci karena memutar semua lagu. */
    enabled: Boolean = true,
) {
    Row(modifier.padding(horizontal = env.gutter), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MvButton(
            text = stringResource(R.string.search_play_all),
            onClick = { env.playTracks(tracks, 0) },
            enabled = enabled,
            leadingIcon = MvIcons.Play,
        )
        MvButton(
            text = stringResource(R.string.search_shuffle),
            onClick = { env.playTracks(shuffledWith(tracks, Random.Default), 0) },
            enabled = enabled,
            variant = MvButtonVariant.Secondary,
            leadingIcon = SearchIcons.Shuffle,
        )
    }
}

/** Gelembung artis bundar + nama (legacy `ArtistBubble`). */
@Composable
fun ArtistBubble(
    artist: Artist,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = MvTheme.colors
    val source = remember { MutableInteractionSource() }
    val shape = MvTheme.shapes.rowLarge
    Column(
        modifier =
            modifier
                .width(92.dp)
                .mvPressScale(source)
                .clip(shape)
                .mvFocusRing(source, shape)
                .mvClickable(source, true, onOpen)
                .semantics(mergeDescendants = true) { contentDescription = artist.name }
                .padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(80.dp).clip(MvTheme.shapes.control)) { CoverImage(artist.pictureUrl, artist.name) }
        BasicText(
            artist.name,
            style = MvTheme.type.caption.copy(color = c.ink, textAlign = TextAlign.Center),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Kerangka pemuatan daftar lagu (legacy: 6 baris `animate-pulse`). */
@Composable
fun TrackSkeletonRows(
    gutter: Dp,
    modifier: Modifier = Modifier,
    rows: Int = 6,
) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = gutter),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        repeat(rows) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                MvSkeleton(Modifier.size(48.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MvSkeleton(Modifier.fillMaxWidth(0.66f).heightIn(min = 12.dp), shape = MvTheme.shapes.control)
                    MvSkeleton(Modifier.fillMaxWidth(0.33f).heightIn(min = 12.dp), shape = MvTheme.shapes.control)
                }
            }
        }
    }
}
