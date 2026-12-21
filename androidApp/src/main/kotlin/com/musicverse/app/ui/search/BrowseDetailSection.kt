@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.musicverse.app.ui.search

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import com.musicverse.app.designsystem.MvRoundAction
import com.musicverse.app.designsystem.mvItem
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvEmptyState
import com.musicverse.app.designsystem.MvSectionHeader
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.shared.domain.catalog.Artist
import com.musicverse.shared.navigation.AppRoute
import com.musicverse.shared.navigation.SearchView
import com.musicverse.shared.search.BrowseDetailState
import com.musicverse.shared.search.buildSearchIndex
import com.musicverse.shared.search.filterSearchIndex

/**
 * Isi satu suasana/genre/playlist/album (legacy `BrowseDetail.tsx`). [title] dipakai selama memuat (suasana dari
 * katalog, selain itu petunjuk atau "Jelajah"); sesudah siap judulnya dari [BrowseDetailState.Ready]. Playlist/album
 * dibuka dari Beranda: tombol kembali memakai [SearchEnv.up]; lainnya kembali ke Jelajah.
 *
 */
fun LazyListScope.browseDetailItems(
    view: SearchView,
    title: String,
    state: BrowseDetailState,
    env: SearchEnv,
    onOpenArtist: (Artist) -> Unit,
    query: String,
    onQueryChange: (String) -> Unit,
    /** Id album/playlist yang dibuka; dipakai tombol "Sematkan ke Speed dial" (null = tanpa tombol). */
    pinId: String? = null,
    /** "Tambah ke playlist" untuk album/playlist yang terbuka; null = tanpa tombol. */
    onAddToLibrary: (() -> Unit)? = null,
    /** True bila sudah ada di Playlist saya (tombol berlabel "Perbarui playlist"). */
    addedToLibrary: Boolean = false,
    /** Masuk mode pilih banyak; null = tanpa tombol. */
    onSelect: (() -> Unit)? = null,
) {
    item(key = "detail:header") { Box(mvItem()) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val ready = state as? BrowseDetailState.Ready
            AlbumSleeve(
                ready?.title ?: title,
                ready?.artistName,
                ready?.let { com.musicverse.app.ui.image.firstCoverOf(it.tracks) },
                ready?.tracks.orEmpty(),
            )
        }
     }}
    when (state) {
        BrowseDetailState.Loading -> item(key = "detail:loading") { Box(mvItem()) { TrackSkeletonRows(env.gutter, Modifier.padding(top = 20.dp))  }}
        BrowseDetailState.Error ->
            item(key = "detail:error") { Box(mvItem()) {
                MvEmptyState(
                    icon = SearchIcons.CloudOff,
                    title = stringResource(R.string.search_detail_error_title),
                    description = stringResource(R.string.search_detail_error_body),
                    isError = true,
                    modifier = Modifier.padding(horizontal = env.gutter).padding(top = 20.dp),
                )
             }}
        is BrowseDetailState.Ready -> {
            item(key = "detail:play") { Box(mvItem()) {
                val pin =
                    if (pinId != null && (view == SearchView.Album || view == SearchView.Playlist)) {
                        com.musicverse.shared.home.PinnedLink(
                            if (view == SearchView.Album) com.musicverse.shared.home.LinkKind.Album else com.musicverse.shared.home.LinkKind.Playlist,
                            pinId,
                            state.title,
                            state.artistName,
                            com.musicverse.app.ui.image.firstCoverOf(state.tracks),
                        )
                    } else {
                        null
                    }
                CollectionActionRow(
                    tracks = state.tracks,
                    env = env,
                    saveLabel =
                        stringResource(
                            when {
                                view == SearchView.Album && addedToLibrary -> R.string.search_update_album
                                view == SearchView.Album -> R.string.search_add_album
                                addedToLibrary -> R.string.search_update_playlist
                                else -> R.string.search_add_playlist
                            },
                        ),
                    saved = addedToLibrary,
                    onSave = onAddToLibrary?.takeIf { view == SearchView.Album || view == SearchView.Playlist },
                    pin = pin,
                    onSelect = onSelect,
                    modifier = Modifier.padding(top = 16.dp),
                )
             }}
            if (state.artists.isNotEmpty()) {
                item(key = "detail:artists") { Box(mvItem()) {
                    Column(Modifier.padding(top = 20.dp)) {
                        MvSectionHeader(
                            title = stringResource(R.string.search_top_artists),
                            modifier = Modifier.padding(horizontal = env.gutter, vertical = 8.dp),
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = env.gutter),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(state.artists, contentType = { "BrowseDetailSection:items:98" }, key = { it.id }) { artist -> Box(mvItem()) {
                                ArtistBubble(artist, onOpen = { onOpenArtist(artist) })
                             }}
                        }
                    }
                 }}
            }
            item(key = "detail:filter") { Box(mvItem()) {
                FilterField(
                    value = query,
                    onValueChange = onQueryChange,
                    placeholder = stringResource(R.string.search_filter_hint),
                    modifier = Modifier.padding(horizontal = env.gutter).padding(top = 12.dp),
                )
             }}
            val shown = filterSearchIndex(buildSearchIndex(state.tracks, includeAlbum = false), query)
            if (shown.isEmpty()) {
                item(key = "detail:nomatch") { Box(mvItem()) {
                    BasicText(
                        stringResource(R.string.search_no_match),
                        style = MvTheme.type.body.copy(color = MvTheme.colors.inkMuted),
                        modifier = Modifier.padding(horizontal = env.gutter, vertical = 16.dp),
                    )
                 }}
            } else {
                trackItems("detail", shown, state.tracks, env)
            }
        }
    }
}

/**
 * Satu baris aksi album/playlist katalog, gayanya sama dengan halaman playlist: Putar bulat besar, lalu Acak,
 * Simpan, Sematkan, dan Pilih lagu sebagai tombol bulat. Tombol yang tidak berlaku (null) tidak digambar.
 */
@androidx.compose.runtime.Composable
internal fun CollectionActionRow(
    tracks: List<com.musicverse.shared.domain.track.Track>,
    env: SearchEnv,
    saveLabel: String,
    saved: Boolean,
    onSave: (() -> Unit)?,
    pin: com.musicverse.shared.home.PinnedLink?,
    onSelect: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val hasTracks = tracks.isNotEmpty()
    val pinState = if (pin != null) com.musicverse.app.ui.rememberLinkPin(pin) else null
    Row(
        modifier.padding(horizontal = env.gutter),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MvRoundAction(
            com.musicverse.app.ui.library.LibraryIcons.PlayFilled,
            stringResource(R.string.search_play_all),
            onClick = { env.playTracks(tracks, 0) },
            enabled = hasTracks,
            primary = true,
        )
        com.musicverse.app.designsystem.MvShuffleRoundAction(
            active = false,
            contentDescription = stringResource(R.string.search_shuffle),
            onClick = { env.playTracks(com.musicverse.shared.search.shuffledWith(tracks, kotlin.random.Random.Default), 0) },
            enabled = hasTracks,
        )
        if (onSave != null && hasTracks) {
            MvRoundAction(SearchIcons.ListPlus, saveLabel, onClick = onSave, tint = if (saved) MvTheme.colors.accent else null)
        }
        if (pinState != null) {
            MvRoundAction(
                com.musicverse.app.designsystem.MvIcons.Pin,
                stringResource(if (pinState.pinned) R.string.menu_speed_dial_unpin else R.string.menu_speed_dial_pin),
                onClick = pinState.toggle,
                tint = if (pinState.pinned) MvTheme.colors.accent else null,
            )
        }
        if (onSelect != null && hasTracks) {
            MvRoundAction(com.musicverse.app.ui.library.LibraryIcons.Check, stringResource(R.string.selbar_none), onClick = onSelect)
        }
    }
}
