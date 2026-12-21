@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.musicverse.app.ui.search

import androidx.compose.foundation.layout.Arrangement
import com.musicverse.app.designsystem.mvItem
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvButton
import com.musicverse.app.designsystem.MvButtonVariant
import com.musicverse.app.designsystem.MvChip
import com.musicverse.app.designsystem.MvCoverArt
import com.musicverse.app.designsystem.MvEmptyState
import com.musicverse.app.designsystem.MvIcons
import com.musicverse.app.designsystem.MvSectionHeader
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.MvTrackRow
import com.musicverse.app.ui.image.CoverImage
import com.musicverse.shared.domain.catalog.Album
import com.musicverse.shared.domain.catalog.Artist
import com.musicverse.shared.home.formatIdNumber
import com.musicverse.shared.search.ArtistPhase
import com.musicverse.shared.search.ArtistSearchRunner
import com.musicverse.shared.search.ArtistSearchState
import com.musicverse.shared.search.ArtistTab
import com.musicverse.shared.search.FollowedArtist
import com.musicverse.shared.search.isFollowingArtist
import com.musicverse.shared.search.isRemoteArtistId
import com.musicverse.shared.search.LoadPhase
import com.musicverse.shared.search.buildSearchIndex
import com.musicverse.shared.search.filterSearchIndex
import com.musicverse.shared.search.sortedSongs

@Composable
internal fun ErrorCard(
    title: String,
    body: String?,
    gutter: androidx.compose.ui.unit.Dp,
    onRetry: () -> Unit,
) {
    MvEmptyState(
        icon = SearchIcons.CloudOff,
        title = title,
        description = body,
        isError = true,
        compact = true,
        modifier = Modifier.padding(horizontal = gutter),
        action = {
            MvButton(stringResource(R.string.search_retry), onRetry, variant = MvButtonVariant.Secondary)
        },
    )
}

@Composable
internal fun ArtistRow(
    artist: Artist,
    onOpen: () -> Unit,
    gutter: androidx.compose.ui.unit.Dp,
    following: Boolean = false,
) {
    MvTrackRow(
        title = artist.name,
        artist =
            listOfNotNull(
                if (artist.fans > 0) stringResource(R.string.search_fans, formatIdNumber(artist.fans)) else null,
                if (following) stringResource(R.string.artist_following) else null,
            ).joinToString(" · "),
        onClick = onOpen,
        modifier = Modifier.padding(horizontal = (gutter - 8.dp).coerceAtLeast(0.dp)),
        cover = { MvCoverArt(size = 48.dp, round = true, image = { CoverImage(artist.pictureUrl, artist.name) }) },
    )
}

@Composable
private fun AlbumRow(
    album: Album,
    onOpen: () -> Unit,
    gutter: androidx.compose.ui.unit.Dp,
) {
    MvTrackRow(
        title = album.title,
        artist = listOfNotNull(album.kind.takeIf { it.isNotEmpty() }, album.year).joinToString(" · "),
        onClick = onOpen,
        modifier = Modifier.padding(horizontal = (gutter - 8.dp).coerceAtLeast(0.dp)),
        cover = { MvCoverArt(size = 48.dp, image = { CoverImage(album.coverUrl, album.title) }) },
    )
}

/**
 * Panel mode Artis (legacy `ArtistSearchPanel.tsx`): Idle = "Terakhir dibuka"; Searching = kerangka; List = artis
 * hasil cari; artis terbuka = tab Lagu (urutan Populer/A-Z) dan Album (album terbuka = lagunya). Semua keputusan
 * status ada di `reduceArtistSearch`/[ArtistSearchRunner]; fungsi ini hanya menggambar.
 *
 * Belum: tombol tempel/menu lagu, animasi ganti tab, gulir ke atas saat artis dibuka.
 */
fun LazyListScope.artistPanelItems(
    state: ArtistSearchState,
    runner: ArtistSearchRunner,
    env: SearchEnv,
    /** Artis yang diikuti (terbaru di depan) dan aksi ketuk Ikuti; bawaan = fitur Ikuti tidak tampil. */
    followed: List<FollowedArtist> = emptyList(),
    onToggleFollow: ((Artist) -> Unit)? = null,
    /** Kolom cari lagu (di bawah "Play all"): menyaring judul lagu; antrean tetap SEMUA lagu. */
    songFilter: String = "",
    onSongFilterChange: (String) -> Unit = {},
    /** "Tambah ke playlist" untuk album yang terbuka (id album, judul, lagu); null = tanpa tombol. */
    onAddAlbumToLibrary: ((String, String, List<com.musicverse.shared.domain.track.Track>) -> Unit)? = null,
    /** True bila album dengan id ini sudah ada di Playlist saya (label "Perbarui playlist"). */
    isAlbumAdded: (String) -> Boolean = { false },
    /** Masuk mode pilih banyak untuk lagu album yang terbuka; null = tanpa tombol. */
    onSelect: (() -> Unit)? = null,
) {
    val selected = state.selected
    if (selected == null) {
        when (state.phase) {
            ArtistPhase.Idle -> {
                if (followed.isNotEmpty()) {
                    item(key = "artist:followed") { Box(mvItem()) {
                        Column(Modifier.padding(bottom = 20.dp)) {
                            Row(Modifier.padding(horizontal = env.gutter)) {
                                MvSectionHeader(stringResource(R.string.search_artist_followed))
                            }
                            LazyRow(
                                Modifier.padding(top = 12.dp),
                                contentPadding = PaddingValues(horizontal = env.gutter),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                items(followed, contentType = { "ArtistPanelSection:items:136" }, key = { it.artist.id }) { f -> Box(mvItem()) {
                                    ArtistBubble(
                                        f.artist,
                                        // Artis hasil sinkron Spotify/YTM tidak punya id Deezer: cari lewat nama.
                                        onOpen = { if (isRemoteArtistId(f.artist.id)) runner.search(f.artist.name) else runner.open(f.artist, fromRecent = true) },
                                    )
                                 }}
                            }
                        }
                     }}
                }
                if (state.recent.isNotEmpty()) {
                    item(key = "artist:recent") { Box(mvItem()) {
                        Column {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = env.gutter),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                MvSectionHeader(stringResource(R.string.search_artist_recent))
                                MvChip(stringResource(R.string.search_history_clear), false, onClick = runner::clearRecent)
                            }
                            LazyRow(
                                Modifier.padding(top = 12.dp),
                                contentPadding = PaddingValues(horizontal = env.gutter),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                items(state.recent, contentType = { "ArtistPanelSection:items:163" }, key = { it.id }) { artist -> Box(mvItem()) {
                                    ArtistBubble(artist, onOpen = { runner.open(artist, fromRecent = true) })
                                 }}
                            }
                        }
                     }}
                } else if (followed.isEmpty()) {
                    item(key = "artist:hint") { Box(mvItem()) {
                        BasicText(
                            stringResource(R.string.search_artist_hint),
                            style = MvTheme.type.body.copy(color = MvTheme.colors.inkMuted),
                            modifier = Modifier.padding(horizontal = env.gutter),
                        )
                     }}
                }
            }
            ArtistPhase.Searching -> item(key = "artist:searching") { Box(mvItem()) { TrackSkeletonRows(env.gutter)  }}
            ArtistPhase.List ->
                if (state.artists.isEmpty()) {
                    item(key = "artist:none") { Box(mvItem()) {
                        MvEmptyState(
                            icon = MvIcons.Search,
                            title = stringResource(R.string.search_artist_none),
                            description = stringResource(R.string.search_artist_none_body, state.submitted),
                            compact = true,
                            modifier = Modifier.padding(horizontal = env.gutter),
                        )
                     }}
                } else {
                    items(state.artists, contentType = { "ArtistPanelSection:items:192" }, key = { "artist:${it.id}" }) { artist -> Box(mvItem()) {
                        ArtistRow(
                            artist,
                            onOpen = { runner.open(artist) },
                            gutter = env.gutter,
                            following = isFollowingArtist(followed, artist),
                        )
                     }}
                }
            ArtistPhase.Error ->
                item(key = "artist:error") { Box(mvItem()) {
                    ErrorCard(
                        stringResource(R.string.search_artist_error),
                        stringResource(R.string.search_artist_error_body),
                        env.gutter,
                        runner::retry,
                    )
                 }}
            ArtistPhase.Loading, ArtistPhase.Songs -> Unit
        }
        return
    }

    val album = state.album
    item(key = "artist:header") { Box(mvItem()) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (album == null) {
                ArtistHero(
                    selected,
                    following = isFollowingArtist(followed, selected),
                    onToggleFollow = onToggleFollow?.let { toggle -> { toggle(selected) } },
                )
                Box(Modifier.padding(horizontal = env.gutter)) { ArtistTabs(state.tab, onTab = { runner.setTab(it) }) }
            } else {
                AlbumSleeve(album.title, listOfNotNull(selected.name, album.year).joinToString(", "), album.coverUrl, state.albumSongs)
            }
        }
     }}

    if (album != null) {
        when (state.albumPhase) {
            LoadPhase.Idle, LoadPhase.Loading -> item(key = "artist:album-loading") { Box(mvItem()) { TrackSkeletonRows(env.gutter)  }}
            LoadPhase.Error ->
                item(key = "artist:album-error") { Box(mvItem()) {
                    ErrorCard(
                        stringResource(R.string.search_detail_error_title),
                        stringResource(R.string.search_detail_error_body),
                        env.gutter,
                        runner::retryAlbum,
                    )
                 }}
            LoadPhase.Ready -> {
                item(key = "artist:album-play") { Box(mvItem()) {
                    val added = isAlbumAdded(album.id)
                    CollectionActionRow(
                        tracks = state.albumSongs,
                        env = env,
                        saveLabel = stringResource(if (added) R.string.search_update_album else R.string.search_add_album),
                        saved = added,
                        onSave = onAddAlbumToLibrary?.let { add -> { add(album.id, album.title, state.albumSongs) } },
                        pin = null,
                        onSelect = onSelect,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                 }}
                trackItems("artist-album", buildSearchIndex(state.albumSongs, includeAlbum = false), state.albumSongs, env)
            }
        }
        return
    }

    if (state.tab == ArtistTab.Albums) {
        when (state.albumsPhase) {
            LoadPhase.Idle, LoadPhase.Loading -> item(key = "artist:albums-loading") { Box(mvItem()) { TrackSkeletonRows(env.gutter)  }}
            LoadPhase.Error ->
                item(key = "artist:albums-error") { Box(mvItem()) {
                    ErrorCard(
                        stringResource(R.string.search_albums_error),
                        null,
                        env.gutter,
                        runner::loadAlbums,
                    )
                 }}
            LoadPhase.Ready ->
                if (state.albums.isEmpty()) {
                    item(key = "artist:albums-none") { Box(mvItem()) {
                        MvEmptyState(
                            icon = MvIcons.Music,
                            title = stringResource(R.string.search_albums_none),
                            compact = true,
                            modifier = Modifier.padding(horizontal = env.gutter),
                        )
                     }}
                } else {
                    items(state.albums, contentType = { "ArtistPanelSection:items:280" }, key = { "artist-album:${it.id}" }) { a -> Box(mvItem()) {
                        AlbumRow(a, onOpen = { runner.openAlbum(a) }, gutter = env.gutter)
                     }}
                }
        }
        return
    }

    when (state.phase) {
        ArtistPhase.Loading -> item(key = "artist:songs-loading") { Box(mvItem()) { TrackSkeletonRows(env.gutter)  }}
        ArtistPhase.Error ->
            item(key = "artist:songs-error") { Box(mvItem()) {
                ErrorCard(
                    stringResource(R.string.search_artist_songs_error),
                    stringResource(R.string.search_artist_error_body),
                    env.gutter,
                    runner::retry,
                )
             }}
        ArtistPhase.Songs -> {
            val songs = state.sortedSongs()
            if (songs.isEmpty()) {
                item(key = "artist:songs-none") { Box(mvItem()) {
                    MvEmptyState(
                        icon = MvIcons.Music,
                        title = stringResource(R.string.search_artist_songs_none),
                        compact = true,
                        modifier = Modifier.padding(horizontal = env.gutter),
                    )
                 }}
            } else {
                item(key = "artist:songs-actions") { Box(mvItem()) {
                    Column(Modifier.padding(horizontal = env.gutter).padding(top = 4.dp)) {
                        ArtistActions(songs, env)
                        FilterField(
                            value = songFilter,
                            onValueChange = onSongFilterChange,
                            placeholder = stringResource(R.string.search_artist_filter_hint),
                            modifier = Modifier.padding(top = 12.dp),
                        )
                        ArtistSortToggle(state.sort, onSort = { runner.setSort(it) }, modifier = Modifier.padding(top = 6.dp))
                    }
                 }}
                val matched = filterSearchIndex(buildSearchIndex(songs, includeAlbum = false), songFilter)
                if (matched.isEmpty()) {
                    item(key = "artist:songs-nomatch") { Box(mvItem()) {
                        BasicText(
                            stringResource(R.string.search_no_match),
                            style = MvTheme.type.body.copy(color = MvTheme.colors.inkMuted),
                            modifier = Modifier.padding(horizontal = env.gutter, vertical = 16.dp),
                        )
                    }}
                } else {
                    trackItems("artist-songs", matched, songs, env)
                }
            }
        }
        else -> Unit
    }
}
