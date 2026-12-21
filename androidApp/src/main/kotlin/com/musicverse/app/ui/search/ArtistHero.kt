package com.musicverse.app.ui.search

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import com.musicverse.app.designsystem.mvFadeEdges
import com.musicverse.app.ui.image.SoftBackdrop
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvIcon
import com.musicverse.app.designsystem.MvIcons
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvAnimatedColor
import com.musicverse.app.designsystem.mvAnimatedDp
import com.musicverse.app.designsystem.mvClickable
import com.musicverse.app.designsystem.mvPressScale
import com.musicverse.app.ui.image.CoverImage
import com.musicverse.shared.domain.catalog.Artist
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.home.formatIdNumber
import com.musicverse.shared.search.ArtistSort
import com.musicverse.shared.search.ArtistTab
import com.musicverse.shared.search.shuffledWith
import kotlin.random.Random

/**
 * Hero artis: foto diburamkan jadi latar (kabut warna), foto bulat besar dengan cincin aksen di tengah,
 * nama besar, dan pil jumlah penggemar. Blur hanya aktif di Android 12+; di bawah itu latar tampil tajam
 * tetapi tertutup gradasi sehingga tetap enak dilihat.
 */
@Composable
internal fun ArtistHero(
    artist: Artist,
    modifier: Modifier = Modifier,
    /** Status Ikuti; [onToggleFollow] null = tombol Ikuti tidak ditampilkan. */
    following: Boolean = false,
    onToggleFollow: (() -> Unit)? = null,
) {
    val c = MvTheme.colors
    Column(modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(320.dp).clipToBounds()) {
            Box(Modifier.matchParentSize().mvFadeEdges(top = 32.dp, bottom = 140.dp)) {
                CoverImage(artist.pictureUrl, artist.name)
            }
            Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 20.dp)) {
                BasicText(
                    artist.name,
                    style = MvTheme.type.pageTitle.copy(color = c.ink, fontSize = 40.sp, lineHeight = 44.sp),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (artist.fans > 0) {
                    BasicText(
                        stringResource(R.string.search_fans, formatIdNumber(artist.fans)),
                        style = MvTheme.type.body.copy(color = c.inkMuted),
                    )
                }
            }
        }
        Row(
            Modifier.padding(horizontal = 20.dp).padding(top = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (onToggleFollow != null) ArtistFollowButton(artist, following, onToggleFollow)
            com.musicverse.app.ui.PinToSpeedDialButton(
                com.musicverse.shared.home.PinnedLink(com.musicverse.shared.home.LinkKind.Artist, artist.name, artist.name, null, artist.pictureUrl),
            )
        }
    }
}

/** Tab Lagu | Album berbentuk kapsul dengan penanda geser (menggantikan dua chip polos). */
@Composable
internal fun ArtistTabs(
    tab: ArtistTab,
    onTab: (ArtistTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = MvTheme.colors
    val items =
        listOf(
            ArtistTab.Songs to stringResource(R.string.search_tab_songs),
            ArtistTab.Albums to stringResource(R.string.search_tab_albums),
        )
    val index = items.indexOfFirst { it.first == tab }.coerceAtLeast(0)
    BoxWithConstraints(
        modifier.fillMaxWidth().height(48.dp).background(c.raised, CircleShape).padding(4.dp),
    ) {
        val segment = maxWidth / items.size
        val x by mvAnimatedDp(segment * index, "artistTab")
        Box(Modifier.offset(x = x).width(segment).height(40.dp).background(c.accent, CircleShape))
        Row(Modifier.fillMaxWidth()) {
            items.forEach { (t, label) ->
                val source = remember { MutableInteractionSource() }
                val active = t == tab
                val color by mvAnimatedColor(if (active) c.onAccent else c.inkMuted, "artistTabInk")
                Box(
                    Modifier
                        .width(segment)
                        .height(40.dp)
                        .clip(CircleShape)
                        .mvClickable(source, true) { onTab(t) }
                        .semantics { role = Role.Tab; selected = active },
                    contentAlignment = Alignment.Center,
                ) { BasicText(label, style = MvTheme.type.bodyMedium.copy(color = color)) }
            }
        }
    }
}

/** Tombol utama besar "Putar semua" + tombol bundar Acak. */
@Composable
internal fun ArtistActions(
    tracks: List<Track>,
    env: SearchEnv,
    modifier: Modifier = Modifier,
) {
    val c = MvTheme.colors
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        val playSource = remember { MutableInteractionSource() }
        Row(
            Modifier
                .weight(1f)
                .height(56.dp)
                .mvPressScale(playSource)
                .clip(CircleShape)
                .background(Brush.horizontalGradient(listOf(c.accent, c.accentDeep)), CircleShape)
                .mvClickable(playSource, true) { env.playTracks(tracks, 0) },
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MvIcon(MvIcons.Play, contentDescription = null, tint = c.onAccent, size = 22.dp)
            Box(Modifier.width(8.dp))
            BasicText(stringResource(R.string.search_play_all), style = MvTheme.type.bodyMedium.copy(color = c.onAccent))
        }
        val shuffleSource = remember { MutableInteractionSource() }
        val shuffleLabel = stringResource(R.string.search_shuffle)
        Box(
            Modifier
                .size(56.dp)
                .mvPressScale(shuffleSource)
                .clip(CircleShape)
                .background(c.raised, CircleShape)
                .border(BorderStroke(1.dp, c.veil(0.12f)), CircleShape)
                .mvClickable(shuffleSource, true) { env.playTracks(shuffledWith(tracks, Random.Default), 0) }
                .semantics { contentDescription = shuffleLabel },
            contentAlignment = Alignment.Center,
        ) { MvIcon(SearchIcons.Shuffle, contentDescription = null, tint = c.ink, size = 22.dp) }
    }
}

/** Pengurutan sebagai teks kecil ("Urut: Populer · A–Z"), bukan chip besar yang memakan baris sendiri. */
@Composable
internal fun ArtistSortToggle(
    sort: ArtistSort,
    onSort: (ArtistSort) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = MvTheme.colors
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        listOf(
            ArtistSort.Popular to stringResource(R.string.search_sort_popular),
            ArtistSort.Az to stringResource(R.string.search_sort_az),
        ).forEach { (s, label) ->
            val source = remember { MutableInteractionSource() }
            val active = s == sort
            val color by mvAnimatedColor(if (active) c.accent else c.inkMuted, "artistSortInk")
            Column(
                Modifier.mvClickable(source, true) { onSort(s) }.padding(vertical = 10.dp).semantics { selected = active },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                BasicText(label, style = MvTheme.type.bodyMedium.copy(color = color))
                Box(Modifier.padding(top = 4.dp).width(if (active) 16.dp else 0.dp).height(2.dp).background(c.accent, CircleShape))
            }
        }
    }
}
