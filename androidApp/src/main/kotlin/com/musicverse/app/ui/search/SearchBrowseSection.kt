package com.musicverse.app.ui.search

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import com.musicverse.app.designsystem.mvItem
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvIcons
import com.musicverse.app.designsystem.MvSectionHeader
import com.musicverse.app.ui.home.HomeIcons
import com.musicverse.app.ui.image.toComposeColor
import com.musicverse.shared.domain.catalog.Genre
import com.musicverse.shared.home.MOODS
import com.musicverse.shared.home.fallbackCover
import com.musicverse.shared.navigation.AppRoute
import com.musicverse.shared.navigation.NavFeatures
import com.musicverse.shared.navigation.SearchView
import com.musicverse.shared.search.BrowseHints
import com.musicverse.shared.search.BrowseIcon
import com.musicverse.shared.search.SURPRISE_TILE_FROM
import com.musicverse.shared.search.SURPRISE_TILE_SHAPE
import com.musicverse.shared.search.SURPRISE_TILE_TO
import com.musicverse.shared.search.localTiles

private fun BrowseIcon.vector(): ImageVector =
    when (this) {
        BrowseIcon.Songs -> MvIcons.Music
        BrowseIcon.ArtistsAlbums -> HomeIcons.UserRound
        BrowseIcon.History -> SearchIcons.History
        BrowseIcon.Recap -> SearchIcons.BarChart
        BrowseIcon.Playlists -> SearchIcons.Library
        BrowseIcon.Downloads -> SearchIcons.Download
        BrowseIcon.Surprise -> SearchIcons.Sparkles
    }

private class TileSpec(
    val key: String,
    val title: String,
    val from: Long,
    val to: Long,
    val shape: com.musicverse.shared.home.MoodShape?,
    val icon: ImageVector?,
    val imageUrl: String?,
    val onClick: () -> Unit,
)

/** Grid 2 kolom jarak 12 dp (horizontal: spacedBy; vertikal: padding bawah tiap baris) (legacy `grid grid-cols-2 gap-3`); satu baris = satu item `LazyColumn`. */
private fun LazyListScope.tileGrid(
    keyPrefix: String,
    specs: List<TileSpec>,
    gutter: androidx.compose.ui.unit.Dp,
) {
    items(specs.chunked(2), contentType = { "SearchBrowseSection:items:62" }, key = { "$keyPrefix:${it.first().key}" }) { pair -> Box(mvItem()) {
        Row(
            Modifier.padding(horizontal = gutter).padding(bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            for (spec in pair) {
                BrowseTile(
                    title = spec.title,
                    from = spec.from.toComposeColor(),
                    to = spec.to.toComposeColor(),
                    shape = spec.shape,
                    onClick = spec.onClick,
                    icon = spec.icon,
                    imageUrl = spec.imageUrl,
                    modifier = Modifier.weight(1f),
                )
            }
            if (pair.size == 1) Spacer(Modifier.weight(1f))
        }
     }}
}

@Composable
fun rememberSearchBrowseTitles(): BrowseTitles =
    BrowseTitles(
        deviceTitle = stringResource(R.string.search_device_title),
        deviceSubtitle = stringResource(R.string.search_device_subtitle),
        moodsTitle = stringResource(R.string.search_moods_title),
        moodsSubtitle = stringResource(R.string.search_moods_subtitle),
        genresTitle = stringResource(R.string.search_genres_title),
        surprise = stringResource(R.string.search_surprise),
    )

class BrowseTitles(
    val deviceTitle: String,
    val deviceSubtitle: String,
    val moodsTitle: String,
    val moodsSubtitle: String,
    val genresTitle: String,
    val surprise: String,
)

/**
 * Isi tab Cari saat kosong (legacy `SearchBrowse.tsx`): Kejutkan aku, pintasan perangkat, suasana, genre (hanya
 * bila ada). Genre mengisi [BrowseHints] (nama) sebelum berpindah halaman.
 */
fun LazyListScope.browseItems(
    titles: BrowseTitles,
    env: SearchEnv,
    features: NavFeatures,
    hints: BrowseHints,
    genres: List<Genre>,
    surprising: Boolean,
    onSurprise: () -> Unit,
) {
    item(key = "browse:surprise") { Box(mvItem()) {
        BrowseTile(
            title = titles.surprise,
            from = androidx.compose.ui.graphics.Color(SURPRISE_TILE_FROM),
            to = androidx.compose.ui.graphics.Color(SURPRISE_TILE_TO),
            shape = SURPRISE_TILE_SHAPE,
            onClick = onSurprise,
            wide = true,
            busy = surprising,
            icon = SearchIcons.Sparkles,
            modifier = Modifier.padding(horizontal = env.gutter).padding(bottom = 4.dp),
        )
     }}
    item(key = "browse:device-header") { Box(mvItem()) {
        MvSectionHeader(
            title = titles.deviceTitle,
            subtitle = titles.deviceSubtitle,
            modifier = Modifier.padding(horizontal = env.gutter).padding(top = 20.dp, bottom = 12.dp),
        )
     }}
    tileGrid(
        "device",
        localTiles(features).map { tile ->
            TileSpec(tile.title, tile.title, tile.from, tile.to, tile.shape, tile.icon.vector(), null) { env.navigate(tile.route) }
        },
        env.gutter,
    )
    item(key = "browse:moods-header") { Box(mvItem()) {
        MvSectionHeader(
            title = titles.moodsTitle,
            subtitle = titles.moodsSubtitle,
            modifier = Modifier.padding(horizontal = env.gutter).padding(top = 20.dp, bottom = 12.dp),
        )
     }}
    tileGrid(
        "mood",
        MOODS.map { mood ->
            TileSpec(mood.id, mood.title, mood.from, mood.to, mood.shape, null, null) {
                env.navigate(AppRoute.Search(SearchView.Mood, mood.id))
            }
        },
        env.gutter,
    )
    if (genres.isNotEmpty()) {
        item(key = "browse:genres-header") { Box(mvItem()) {
            MvSectionHeader(
                title = titles.genresTitle,
                modifier = Modifier.padding(horizontal = env.gutter).padding(top = 20.dp, bottom = 12.dp),
            )
         }}
        tileGrid(
            "genre",
            genres.map { genre ->
                val cover = fallbackCover(genre.name)
                TileSpec(genre.id, genre.name, cover.from, cover.to, cover.shape, SearchIcons.Disc, genre.pictureUrl) {
                    hints.put(SearchView.Genre, genre.id, BrowseHints.Hint(name = genre.name))
                    env.navigate(AppRoute.Search(SearchView.Genre, genre.id))
                }
            },
            env.gutter,
        )
    }
}
