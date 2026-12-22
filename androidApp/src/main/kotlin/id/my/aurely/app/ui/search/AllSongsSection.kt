@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package id.my.aurely.app.ui.search

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import id.my.aurely.app.designsystem.mvItem
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import id.my.aurely.shared.domain.catalog.Artist
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import id.my.aurely.app.R
import id.my.aurely.app.designsystem.MvButton
import id.my.aurely.app.designsystem.MvEmptyState
import id.my.aurely.app.designsystem.MvIcons
import id.my.aurely.app.designsystem.MvSectionHeader
import id.my.aurely.app.designsystem.MvTheme
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.navigation.AppRoute
import id.my.aurely.shared.search.buildSearchIndex
import id.my.aurely.shared.search.filterSearchIndex

/**
 * "Semua lagu" (legacy `AllSongsView.tsx`): satu daftar dari lagu yang benar-benar ada di perangkat (playlist aktif +
 * Koleksi + riwayat putar; digabung `collectAllSongs` oleh pemanggil) dengan kolom saring judul/artis. Memutar
 * mengantre SELURUH daftar dari indeks aslinya, walau sedang disaring.

 * Blok "Artis" ([artistMatches], maks. 3) tampil di atas daftar; ketuk membuka halaman artis.
 */
fun LazyListScope.allSongsItems(
    songs: List<Track>,
    query: String,
    onQueryChange: (String) -> Unit,
    loading: Boolean,
    env: SearchEnv,
    artistMatches: List<Artist>,
    onOpenArtist: (Artist) -> Unit,
) {
    item(key = "all:header") { Box(mvItem()) {
        Column(Modifier.padding(horizontal = env.gutter), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            FilterField(
                value = query,
                onValueChange = onQueryChange,
                placeholder = stringResource(R.string.search_filter_hint),
            )
            MvSectionHeader(
                title = stringResource(R.string.search_all_title),
                subtitle = if (songs.isNotEmpty()) stringResource(R.string.search_song_count, songs.size) else null,
            )
        }
     }}
    if (artistMatches.isNotEmpty()) {
        item(key = "all:artists-header") { Box(mvItem()) {
            MvSectionHeader(
                title = stringResource(R.string.search_mode_artist),
                modifier = Modifier.padding(horizontal = env.gutter).padding(top = 12.dp),
            )
         }}
        items(artistMatches, contentType = { "AllSongsSection:items:64" }, key = { "all:artist:${it.id}" }) { artist -> Box(mvItem()) {
            ArtistRow(artist, onOpen = { onOpenArtist(artist) }, gutter = env.gutter)
         }}
    }
    if (songs.isEmpty()) {
        item(key = "all:empty") { Box(mvItem()) {
            MvEmptyState(
                icon = MvIcons.Music,
                title = stringResource(if (loading) R.string.search_all_loading else R.string.search_all_empty),
                modifier = Modifier.padding(horizontal = env.gutter),
                action =
                    if (loading) {
                        null
                    } else {
                        @androidx.compose.runtime.Composable {
                            MvButton(
                                text = stringResource(R.string.search_all_find),
                                onClick = { env.navigate(AppRoute.Search()) },
                            )
                        }
                    },
            )
         }}
        return
    }
    val index = buildSearchIndex(songs, includeAlbum = false)
    val shown = filterSearchIndex(index, query)
    if (shown.isEmpty()) {
        item(key = "all:nomatch") { Box(mvItem()) {
            BasicText(
                stringResource(R.string.search_no_match),
                style = MvTheme.type.body.copy(color = MvTheme.colors.inkMuted),
                modifier = Modifier.padding(horizontal = env.gutter, vertical = 16.dp),
            )
         }}
    } else {
        trackItems("all", shown, songs, env)
    }
}
