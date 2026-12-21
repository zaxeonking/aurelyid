@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.musicverse.app.ui.search

import com.musicverse.app.designsystem.collectAsStateCached
import com.musicverse.app.designsystem.smoothScrollToTop
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import com.musicverse.app.designsystem.mvItem
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import com.musicverse.shared.library.albumsOnly
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvChip
import com.musicverse.app.designsystem.MvCoverArt
import com.musicverse.app.designsystem.MvEmptyState
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.MvTrackRow
import com.musicverse.app.ui.home.HomeIcons
import com.musicverse.app.ui.image.CoverImage
import com.musicverse.shared.domain.player.PlaybackStatus
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.home.activeRowKey
import com.musicverse.shared.home.rowActivityOf
import com.musicverse.shared.navigation.AppRoute
import com.musicverse.shared.home.splitArtists
import com.musicverse.shared.search.BrowseTab
import com.musicverse.shared.search.artistNameKey
import com.musicverse.shared.search.activeBrowseGroup
import com.musicverse.shared.search.buildSearchIndex
import com.musicverse.shared.search.collectBrowseTracks
import com.musicverse.shared.search.filterBrowseGroups
import com.musicverse.shared.search.groupBrowse

/**
 * "Artis & Album" (legacy `BrowsePage.tsx`): lagu yang sudah ada di perangkat (Koleksi, Playlist saya, riwayat putar)
 * dikelompokkan per artis atau album, dengan kolom saring nama dan detail per kelompok (Putar semua/Acak + lagu).
 * Tab dan kelompok terpilih disimpan `rememberSaveable` (legacy: `?tab=` dan `?g=`; [AppRoute.Browse] tak membawanya).
 * Tombol kembali: dari detail ke daftar; dari daftar ke Playlist (`AppRoute.Library`).
 *
 * Belum: menu lagu lewat tahan-lama, subjudul baris detail menurut tab.
 */
@Composable
fun BrowseScreen(
    model: SearchModel,
    playbackStatus: PlaybackStatus,
    currentTrack: Track?,
    contentPadding: PaddingValues,
    actions: SearchActions,
    modifier: Modifier = Modifier,
    scrollToTopTick: Int = 0,
    /** Id playlist buatan yang ditandai album (album Spotify/YouTube Music yang disimpan); tampil di tab Album. */
    albumIds: Set<String> = emptySet(),
    /** Kembalikan album tersimpan ke daftar Playlist. */
    onMoveAlbumBack: (String) -> Unit = {},
) {
    val gutter = contentPadding.calculateStartPadding(LayoutDirection.Ltr)
    val listState = remember { LazyListState() }
    LaunchedEffect(scrollToTopTick) { if (scrollToTopTick > 0) listState.smoothScrollToTop() }
    LaunchedEffect(Unit) { model.follows.start() } // daftar diikuti dimuat walau layar Cari belum pernah dibuka

    val saved by model.saved.collectAsStateCached("browse.saved", emptyList())
    val mine by model.minePlaylists.collectAsStateCached("browse.mine", emptyList())
    val log by model.playLogEntries.collectAsStateCached("browse.log", emptyList())

    var tabKey by com.musicverse.app.session.rememberPersistedText("browse.tab") { BrowseTab.Artist.key }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    androidx.activity.compose.BackHandler(enabled = selected != null) { selected = null }
    var query by com.musicverse.app.session.rememberPersistedText("browse.query")
    val tab = BrowseTab.fromKey(tabKey)
    // Tab Artis: bawaan = artis yang DIIKUTI (termasuk hasil sinkron Spotify/YTM); "Dari lagu" = pengelompokan lagu di perangkat.
    var songsSource by rememberSaveable { mutableStateOf(false) }
    val followed by model.follows.list.collectAsState()
    val showFollowed = tab == BrowseTab.Artist && !songsSource

    val all =
        remember(saved, mine, log) {
            collectBrowseTracks(saved.map { it.playlist.tracks }, mine.map { it.tracks }, log.map { it.track })
        }
    val groups = remember(all, tab) { groupBrowse(all, tab, model.nameOrder) }
    val active = activeBrowseGroup(groups, selected)
    // Tab Album (bawaan): hanya album yang artisnya DIIKUTI (lagu di perangkat yang artisnya ada di daftar ikutan).
    val albumsFollowedOnly = tab == BrowseTab.Album && !songsSource
    val shownGroups =
        remember(groups, followed, albumsFollowedOnly) {
            if (!albumsFollowedOnly) {
                groups
            } else {
                val keys = followed.map { artistNameKey(it.artist.name) }.filter { it.isNotEmpty() }.toSet()
                groups.filter { g -> g.tracks.any { t -> splitArtists(t.artistText).any { artistNameKey(it) in keys } } }
            }
        }
    val filtered = remember(shownGroups, query) { filterBrowseGroups(shownGroups, query) }
    val followedShown =
        remember(followed, query) {
            val q = query.trim()
            if (q.isEmpty()) followed else followed.filter { it.artist.name.contains(q, ignoreCase = true) }
        }
    // Album tersimpan (dari akun Spotify/YTM) digabung di tab Album bersama album dari artis yang diikuti.
    val savedAlbums =
        remember(mine, albumIds, query, tab) {
            if (tab != BrowseTab.Album) {
                emptyList()
            } else {
                val q = query.trim()
                mine.albumsOnly(albumIds).filter { q.isEmpty() || it.name.contains(q, ignoreCase = true) }
            }
        }
    val overlays = com.musicverse.app.designsystem.LocalMvOverlays.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val groupsByKey = remember(groups) { groups.associateBy { artistNameKey(it.name) } }

    val env =
        remember(gutter, actions, playbackStatus, currentTrack) {
            SearchEnv(
                gutter = gutter,
                currentKey = activeRowKey(currentTrack, playbackStatus == PlaybackStatus.Idle),
                activity = rowActivityOf(playbackStatus),
                navigate = actions.navigate,
                up = actions.up,
                playTracks = actions.playTracks,
                showToast = { },
            )
        }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding =
            PaddingValues(
                top = contentPadding.calculateTopPadding() + 8.dp,
                bottom = contentPadding.calculateBottomPadding() + 24.dp,
            ),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        stickyHeader(key = "back") { Box {
            BackPill(
                text = if (active != null) stringResource(if (tab == BrowseTab.Artist) R.string.search_mode_artist else R.string.search_tab_albums) else stringResource(R.string.browse_back_library),
                onClick = { if (active != null) selected = null else env.up() },
                modifier = Modifier.padding(horizontal = gutter),
                pinned = true,
            )
         }}
        if (active != null && tab == BrowseTab.Album) {
            // Halaman album: hero yang sama dengan album katalog.
            item(key = "title") { Box(mvItem()) {
                val first = active.tracks.firstOrNull()
                AlbumSleeve(active.name, first?.artistText, first?.coverUrl, active.tracks)
             }}
            item(key = "play") { Box(mvItem()) { PlayAllRow(active.tracks, env)  }}
            trackItems("browse-detail", buildSearchIndex(active.tracks, includeAlbum = false), active.tracks, env)
            return@LazyColumn
        }
        if (active != null) {
            item(key = "title") { Box(mvItem()) {
                Column(Modifier.padding(horizontal = gutter)) {
                    BasicText(active.name, style = MvTheme.type.pageTitle.copy(color = MvTheme.colors.ink), modifier = Modifier.semantics { heading() })
                    BasicText(
                        stringResource(R.string.browse_on_device, active.tracks.size),
                        style = MvTheme.type.body.copy(color = MvTheme.colors.inkMuted),
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
             }}
            item(key = "play") { Box(mvItem()) { PlayAllRow(active.tracks, env)  }}
            trackItems("browse-detail", buildSearchIndex(active.tracks, includeAlbum = false), active.tracks, env)
            return@LazyColumn
        }
        item(key = "title") { Box(mvItem()) {
            BasicText(
                stringResource(R.string.browse_title),
                style = MvTheme.type.pageTitle.copy(color = MvTheme.colors.ink),
                modifier = Modifier.padding(horizontal = gutter).semantics { heading() },
            )
         }}
        item(key = "tabs") { Box(mvItem()) {
            Row(Modifier.padding(horizontal = gutter), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MvChip(stringResource(R.string.search_mode_artist), tab == BrowseTab.Artist, onClick = { tabKey = BrowseTab.Artist.key })
                MvChip(stringResource(R.string.search_tab_albums), tab == BrowseTab.Album, onClick = { tabKey = BrowseTab.Album.key })
            }
         }}
        run {
            item(key = "source") { Box(mvItem()) {
                Row(Modifier.padding(horizontal = gutter), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MvChip(stringResource(R.string.browse_source_followed), !songsSource, onClick = { songsSource = false })
                    MvChip(stringResource(R.string.browse_source_songs), songsSource, onClick = { songsSource = true })
                }
             }}
        }
        item(key = "filter") { Box(mvItem()) {
            FilterField(
                value = query,
                onValueChange = { query = it },
                placeholder = stringResource(if (tab == BrowseTab.Artist) R.string.browse_hint_artist else R.string.browse_hint_album),
                modifier = Modifier.padding(horizontal = gutter),
            )
         }}
        if (savedAlbums.isNotEmpty()) {
            items(savedAlbums, contentType = { "BrowseScreen:items:210" }, key = { "saved-album:" + it.id }) { p -> Box(mvItem()) {
                MvTrackRow(
                    title = p.name,
                    artist = stringResource(R.string.browse_group_count, p.tracks.size),
                    onClick = { env.navigate(AppRoute.MyPlaylist(p.id)) },
                    onLongClick = {
                        overlays.showSheet(context.getString(R.string.plmenu_options_for, p.name)) { dismiss ->
                            Column(Modifier.fillMaxWidth()) {
                                com.musicverse.app.designsystem.MvSheetAction(
                                    label = stringResource(R.string.plmenu_open),
                                    icon = com.musicverse.app.designsystem.MvIcons.Play,
                                    onClick = {
                                        dismiss()
                                        env.navigate(AppRoute.MyPlaylist(p.id))
                                    },
                                )
                                com.musicverse.app.designsystem.MvSheetAction(
                                    label = stringResource(R.string.plmenu_from_albums),
                                    hint = stringResource(R.string.plmenu_from_albums_hint),
                                    icon = com.musicverse.app.designsystem.MvIcons.Music,
                                    onClick = {
                                        onMoveAlbumBack(p.id)
                                        dismiss()
                                    },
                                )
                            }
                        }
                    },
                    modifier = Modifier.padding(horizontal = (gutter - 8.dp).coerceAtLeast(0.dp)),
                    cover = {
                        MvCoverArt(
                            size = 48.dp,
                            image = { CoverImage(com.musicverse.app.ui.image.firstCoverOf(p.tracks), p.name) },
                        )
                    },
                )
             }}
        }
        if (showFollowed) {
            if (followedShown.isEmpty()) {
                item(key = "empty") { Box(mvItem()) {
                    MvEmptyState(
                        icon = HomeIcons.UserRound,
                        title = stringResource(R.string.browse_followed_empty),
                        compact = true,
                        modifier = Modifier.padding(horizontal = gutter),
                    )
                 }}
            } else {
                items(followedShown, contentType = { "BrowseScreen:items:259" }, key = { "followed:${it.artist.id}" }) { f -> Box(mvItem()) {
                    val own = groupsByKey[artistNameKey(f.artist.name)]
                    MvTrackRow(
                        title = f.artist.name,
                        artist = if (own != null) stringResource(R.string.browse_group_count, own.tracks.size) else "",
                        onClick = {
                            if (own != null) {
                                selected = own.name // punya lagu di perangkat: buka daftar lagunya
                            } else {
                                model.openFollowed(f.artist)
                                env.navigate(AppRoute.Search())
                            }
                        },
                        modifier = Modifier.padding(horizontal = (gutter - 8.dp).coerceAtLeast(0.dp)),
                        cover = {
                            MvCoverArt(
                                size = 48.dp,
                                round = true,
                                image = { CoverImage(f.artist.pictureUrl ?: own?.tracks?.firstOrNull()?.coverUrl, f.artist.name) },
                            )
                        },
                    )
                 }}
            }
        } else if (filtered.isEmpty() && savedAlbums.isEmpty()) {
            item(key = "empty") { Box(mvItem()) {
                MvEmptyState(
                    icon = if (tab == BrowseTab.Artist) HomeIcons.UserRound else SearchIcons.Disc,
                    title = stringResource(if (albumsFollowedOnly) R.string.browse_albums_followed_empty else R.string.browse_empty),
                    compact = true,
                    modifier = Modifier.padding(horizontal = gutter),
                )
             }}
        } else {
            items(filtered, contentType = { "BrowseScreen:items:293" }, key = { "${tab.key}:${it.name}" }) { group -> Box(mvItem()) {
                val first = group.tracks.firstOrNull()
                MvTrackRow(
                    title = group.name,
                    artist = stringResource(R.string.browse_group_count, group.tracks.size),
                    onClick = { selected = group.name },
                    modifier = Modifier.padding(horizontal = (gutter - 8.dp).coerceAtLeast(0.dp)),
                    cover = {
                        MvCoverArt(
                            size = 48.dp,
                            round = tab == BrowseTab.Artist,
                            image = { CoverImage(first?.coverUrl, group.name) },
                        )
                    },
                )
             }}
        }
    }
}
