@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.musicverse.app.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.designsystem.LocalMvOverlays
import com.musicverse.app.designsystem.MvIcon
import com.musicverse.app.designsystem.MvIcons
import com.musicverse.app.designsystem.MvSurfaceRole
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvClickable
import com.musicverse.app.designsystem.mvContainerSource
import com.musicverse.app.designsystem.mvCombinedClickable
import com.musicverse.app.designsystem.mvFocusRing
import com.musicverse.app.designsystem.mvPressScale
import com.musicverse.app.designsystem.mvSurface
import com.musicverse.app.ui.image.CoverImage
import com.musicverse.shared.domain.history.recentKey
import com.musicverse.shared.domain.player.radioTrackKey
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.home.HomeBlock as HomeBlockData
import com.musicverse.shared.home.PinnedLink
import com.musicverse.shared.home.RowActivity
import com.musicverse.shared.home.SurpriseTarget
import com.musicverse.shared.home.pickSurpriseTarget
import com.musicverse.shared.home.shouldShowSurprise
import com.musicverse.shared.home.trackLabel

private const val GRID_ROWS = 3
private val GridGap = 8.dp
private val TrackRowHeight = 72.dp // sampul 48 + padding, cukup untuk judul, artis, dan "Sudah ada di ..."
private val TileHeight = 60.dp
private val TrackRowInset = 6.dp // padding dalam CompactTrackRow

/** Tinggi ikut membesar bersama ukuran huruf sistem supaya teks tidak terpotong. */
@Composable
private fun scaled(height: Dp): Dp = height * LocalDensity.current.fontScale.coerceAtLeast(1f)

/** Petak lagu gaya Mochy: kolom berisi 3 baris, digeser menyamping, kolom berikutnya mengintip dari tepi. */
@Composable
fun HomeTrackGrid(
    tracks: List<Track>,
    gutter: Dp,
    currentKey: String?,
    activity: RowActivity,
    onPlay: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (tracks.isEmpty()) return
    val rows = minOf(GRID_ROWS, tracks.size)
    val rowHeight = scaled(TrackRowHeight)
    val state = rememberLazyGridState()
    BoxWithConstraints(modifier.fillMaxWidth()) {
        // Layar lebar: dua kolom sekaligus; ponsel: satu kolom + intipan kolom berikutnya.
        val columnWidth = if (maxWidth >= 672.dp) maxWidth * 0.475f else maxWidth * 0.82f
        LazyHorizontalGrid(
            rows = GridCells.Fixed(rows),
            state = state,
            flingBehavior = rememberSnapFlingBehavior(state, SnapPosition.Start),
            contentPadding = PaddingValues(horizontal = (gutter - TrackRowInset).coerceAtLeast(0.dp)),
            horizontalArrangement = Arrangement.spacedBy(GridGap),
            modifier = Modifier.fillMaxWidth().height(rowHeight * rows),
        ) {
            items(tracks.size, key = { "${tracks[it].id.value}-$it" }) { index ->
                val track = tracks[index]
                Box(Modifier.width(columnWidth), contentAlignment = Alignment.CenterStart) {
                    CompactTrackRow(
                        track = track,
                        current = currentKey != null && recentKey(track) == currentKey,
                        activity = activity,
                        onPlay = { onPlay(index) },
                    )
                }
            }
        }
    }
}

/**
 * Speed dial sebagai petak ringkas di puncak Beranda (susunan "Hop in" Mochy): 2 kolom x 3 baris per halaman, sisanya
 * digeser. Urutan: "Kejutan", tautan tersemat, lalu lagu. Menyematkan/melepas tetap lewat tahan lama.
 */
@Composable
fun HomeSpeedDialBlock(
    block: HomeBlockData.SpeedDial,
    gutter: Dp,
    onPlay: (Int) -> Unit,
    onSurprise: () -> Unit,
    onToggleSurprisePin: () -> Unit,
    onOpenLink: (PinnedLink) -> Unit,
    onUnpinLink: (PinnedLink) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tracks = block.tracks
    val surprise = shouldShowSurprise(block.surprisePool.size + block.links.size) || block.surprisePinned
    val total = (if (surprise) 1 else 0) + block.links.size + tracks.size
    val tileHeight = scaled(TileHeight)
    val state = rememberLazyGridState()
    HomeBlock(modifier) {
        HomeSectionTitle(
            title = stringResource(R.string.home_speed_dial_title),
            subtitle = stringResource(R.string.home_speed_dial_subtitle),
            modifier = Modifier.padding(horizontal = gutter),
        )
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val columns = if (maxWidth >= 600.dp) 3 else 2
            val rows = ((total + columns - 1) / columns).coerceIn(1, GRID_ROWS)
            val tileWidth = (maxWidth - gutter * 2 - GridGap * (columns - 1)) / columns
            LazyHorizontalGrid(
                rows = GridCells.Fixed(rows),
                state = state,
                flingBehavior = rememberSnapFlingBehavior(state, SnapPosition.Start),
                contentPadding = PaddingValues(horizontal = gutter),
                horizontalArrangement = Arrangement.spacedBy(GridGap),
                verticalArrangement = Arrangement.spacedBy(GridGap),
                modifier = Modifier.fillMaxWidth().height(tileHeight * rows + GridGap * (rows - 1)),
            ) {
                if (surprise) {
                    item(key = "speed-dial-surprise") {
                        SurpriseTile(
                            pinned = block.surprisePinned,
                            onLongClick = onToggleSurprisePin,
                            onClick = onSurprise,
                            modifier = Modifier.width(tileWidth),
                        )
                    }
                }
                items(block.links.size, key = { "sdl-${block.links[it].key}" }) { index ->
                    val link = block.links[index]
                    val pinnedLabel = stringResource(R.string.home_speed_dial_pinned)
                    HomeTile(
                        title = link.title,
                        label = "${link.title}. $pinnedLabel",
                        pinned = true,
                        onClick = { onOpenLink(link) },
                        onLongClick = { onUnpinLink(link) },
                        modifier = Modifier.width(tileWidth),
                        // Playlist sendiri yang dipinkan: halamannya tumbuh dari sampul ini.
                        transformKey = if (link.kind == com.musicverse.shared.home.LinkKind.Mine) "playlist-${link.id}" else null,
                    ) {
                        CoverImage(link.coverUrl, "${link.kind.key}${link.id}", title = link.title, artist = link.subtitle.orEmpty())
                    }
                }
                items(tracks.size, key = { "sd-${tracks[it].id.value}-$it" }) { index ->
                    val track = tracks[index]
                    val pinned = radioTrackKey(track) in block.pinnedKeys
                    val pinnedLabel = stringResource(R.string.home_speed_dial_pinned)
                    HomeTile(
                        title = track.title,
                        label = if (pinned) "${trackLabel(track)}. $pinnedLabel" else trackLabel(track),
                        pinned = pinned,
                        onClick = { onPlay(index) },
                        onLongClick = com.musicverse.app.ui.rememberTrackLongPress(track),
                        modifier = Modifier.width(tileWidth),
                    ) {
                        CoverImage(track.coverUrl, "${track.title}${track.album}", title = track.title, artist = track.artistText)
                    }
                }
            }
        }
    }
}

/** Petak mendatar: sampul persegi di kiri, judul maks. 2 baris; sudut daun khas MusicVerse. */
@Composable
private fun HomeTile(
    title: String,
    label: String,
    pinned: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    transformKey: String? = null,
    cover: @Composable BoxScope.() -> Unit,
) {
    val c = MvTheme.colors
    val shape = MvTheme.shapes.leaf(19.2.dp, 8.dp)
    val source = remember { MutableInteractionSource() }
    Row(
        modifier
            .height(scaled(TileHeight))
            .mvPressScale(source, pressedScale = 0.97f)
            .clip(shape)
            .mvSurface(MvSurfaceRole.Card, shape)
            .border(1.dp, c.veil(0.06f), shape)
            .mvFocusRing(source, shape)
            .then(
                if (onLongClick != null) Modifier.mvCombinedClickable(source, true, onLongClick, onClick) else Modifier.mvClickable(source, true, onClick),
            ).semantics(mergeDescendants = true) { contentDescription = label },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(TileHeight).mvContainerSource(transformKey, 12.dp)) {
            cover()
            if (pinned) {
                Box(
                    Modifier.align(Alignment.TopStart).padding(4.dp).size(20.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)),
                    contentAlignment = Alignment.Center,
                ) { MvIcon(MvIcons.Pin, contentDescription = null, tint = Color.White, size = 12.dp) }
            }
        }
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            BasicText(
                title,
                style = MvTheme.type.cardTitle.copy(color = c.ink, fontSize = MvTheme.type.body.fontSize, lineHeight = MvTheme.type.caption.lineHeight),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SurpriseTile(
    pinned: Boolean,
    onLongClick: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = MvTheme.colors
    val label = stringResource(R.string.home_speed_dial_surprise)
    val pinnedLabel = stringResource(R.string.home_speed_dial_pinned)
    HomeTile(
        title = label,
        label = if (pinned) "$label. $pinnedLabel" else label,
        pinned = pinned,
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier,
    ) {
        Box(Modifier.fillMaxSize().background(c.accent.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
            MvIcon(
                MvIcons.Dice,
                contentDescription = null,
                tint = c.accent,
                size = 28.dp,
            )
        }
    }
}
