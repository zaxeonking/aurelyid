package com.musicverse.app.ui.home

import com.musicverse.app.designsystem.mvPressScale
import com.musicverse.app.designsystem.mvIn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvCoverArt
import com.musicverse.app.designsystem.MvIcon
import com.musicverse.app.designsystem.MvIcons
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvSurface
import com.musicverse.app.designsystem.MvSurfaceRole
import com.musicverse.app.designsystem.mvClickable
import com.musicverse.app.designsystem.mvFocusRing
import com.musicverse.app.designsystem.mvStagger
import com.musicverse.app.ui.image.CoverImage
import com.musicverse.app.ui.image.toComposeColor
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.home.FavArtist
import com.musicverse.shared.home.FavPlaylist
import com.musicverse.shared.home.RecSection
import com.musicverse.shared.home.RowActivity
import com.musicverse.shared.home.favPlaylistSubtitle
import com.musicverse.shared.home.fallbackCover
import com.musicverse.shared.home.splitFavArtists
import com.musicverse.shared.home.topArtistCaption
import com.musicverse.shared.navigation.AppRoute

/** Bungkus blok Beranda: jarak atas [HomeBlockSpacing]. */
@Composable
internal fun HomeBlock(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Column(modifier.fillMaxWidth().padding(top = HomeBlockSpacing)) { content() }
}

/** "Sering kamu dengar": petak 2 kolom playlist yang paling sering dibuka (legacy, maks. 6 diatur `homeBlocks`). */
@Composable
fun HomeFavPlaylists(
    items: List<FavPlaylist>,
    gutter: Dp,
    onOpen: (FavPlaylist) -> Unit,
    modifier: Modifier = Modifier,
) {
    HomeBlock(modifier) {
        HomeSectionTitle(
            title = stringResource(R.string.home_fav_playlists_title),
            subtitle = stringResource(R.string.home_fav_playlists_subtitle),
            modifier = Modifier.padding(horizontal = gutter),
        )
        Column(Modifier.padding(horizontal = gutter), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            for (pair in items.chunked(2)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    for ((col, item) in pair.withIndex()) FavPlaylistCard(item, { onOpen(item) }, Modifier.weight(1f).mvStagger(col))
                    if (pair.size == 1) Box(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun FavPlaylistCard(
    item: FavPlaylist,
    onOpen: () -> Unit,
    modifier: Modifier,
) {
    val c = MvTheme.colors
    val shape = MvTheme.shapes.leaf(19.2.dp, 8.dp)
    val coverShape = MvTheme.shapes.leaf(14.4.dp, 5.6.dp)
    val source = remember { MutableInteractionSource() }
    val label = stringResource(R.string.home_open_playlist, item.title)
    Row(
        modifier =
            modifier
                .clip(shape)
                .mvSurface(MvSurfaceRole.Card, shape)
                .border(1.dp, c.veil(0.06f), shape)
                .mvFocusRing(source, shape)
                .mvClickable(source, true, onOpen)
                .semantics(mergeDescendants = true) { contentDescription = label }
                .padding(start = 6.dp, top = 6.dp, bottom = 6.dp, end = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MvCoverArt(size = 48.dp, shape = coverShape, image = { CoverImage(item.coverUrl, item.title) })
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            BasicText(
                item.title,
                style = MvTheme.type.cardTitle.copy(fontSize = 14.4.sp, lineHeight = 1.25.em, letterSpacing = (-0.025).em, color = c.ink),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            BasicText(
                favPlaylistSubtitle(item.plays),
                style = MvTheme.type.caption.copy(color = c.inkMuted),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * "Terakhir diputar": petak lagu 3 baris yang digeser; ketuk = putar dari lagu itu dengan [tracks] (maks. 15) sebagai
 * antrean. Ketuk judul = halaman Riwayat.
 */
@Composable
fun HomeRecentlyBlock(
    tracks: List<Track>,
    gutter: Dp,
    currentKey: String?,
    activity: RowActivity,
    onPlay: (Int) -> Unit,
    onHistory: () -> Unit,
    modifier: Modifier = Modifier,
) {
    HomeBlock(modifier) {
        HomeSectionTitle(
            title = stringResource(R.string.home_recent_title),
            modifier = Modifier.padding(horizontal = gutter),
            onClick = onHistory,
        )
        HomeTrackGrid(tracks, gutter, currentKey, activity, onPlay)
    }
}

/**
 * "Artis favoritmu": artis teratas tampil besar (foto bulat menjorok di kanan), sisanya gelembung kecil menyamping
 * (legacy `HomeArtists`). [onOpen] menerima artis yang diketuk.
 */
@Composable
fun HomeArtistsBlock(
    artists: List<FavArtist>,
    gutter: Dp,
    onOpen: (FavArtist) -> Unit,
    modifier: Modifier = Modifier,
) {
    val (top, rest) = splitFavArtists(artists) ?: return
    HomeBlock(modifier) {
        HomeSectionTitle(
            // Ada podcast di daftar = judul ikut menyebut podcast.
            title = stringResource(if (artists.any { it.podcast }) R.string.home_artists_podcasts_title else R.string.home_artists_title),
            subtitle = stringResource(if (artists.any { it.podcast }) R.string.home_artists_podcasts_subtitle else R.string.home_artists_subtitle),
            modifier = Modifier.padding(horizontal = gutter),
        )
        TopArtistCard(top, { onOpen(top) }, Modifier.padding(horizontal = gutter))
        if (rest.isNotEmpty()) {
            HomeHorizontalRow(gutter, Modifier.padding(top = 16.dp)) {
                itemsIndexed(rest, contentType = { _, _ -> "HomeSections:itemsIndexed:234" }, key = { _, entry -> entry.name }) { index, artist ->
                    val artistLabel = stringResource(R.string.home_open_artist, artist.name)
                    MvShelfCard(
                        title = artist.name,
                        subtitle = stringResource(R.string.home_artist_caption),
                        onClick = { onOpen(artist) },
                        round = true,
                        modifier = (if (index < 5) Modifier.mvIn(index) else Modifier).semantics { contentDescription = artistLabel },
                        image = { CoverImage(artist.hit?.pictureUrl ?: artist.cover, artist.name) },
                    )
                }
            }
        }
    }
}

@Composable
private fun TopArtistCard(
    artist: FavArtist,
    onOpen: () -> Unit,
    modifier: Modifier,
) {
    val c = MvTheme.colors
    val shape = MvTheme.shapes.leaf(12.8.dp, 32.dp)
    val tint = remember(artist.name) { fallbackCover(artist.name).to.toComposeColor() }
    val source = remember { MutableInteractionSource() }
    val label = stringResource(R.string.home_open_artist, artist.name)
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val boxWidth = maxWidth
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .mvPressScale(source, pressedScale = 0.98f)
                    .clip(shape)
                    .background(Brush.linearGradient(listOf(tint, c.card)), shape)
                    .border(1.dp, c.veil(0.07f), shape)
                    .mvFocusRing(source, shape)
                    .mvClickable(source, true, onOpen)
                    .semantics(mergeDescendants = true) { contentDescription = label }
                    .padding(start = 20.dp, top = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                BasicText(
                    artist.name,
                    style =
                        MvTheme.type.pageTitle.copy(
                            fontSize = 32.sp,
                            lineHeight = 0.98.em,
                            letterSpacing = (-0.035).em,
                            color = c.ink,
                        ),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    BasicText(
                        topArtistCaption(artist.plays),
                        style = MvTheme.type.button.copy(color = c.coral),
                    )
                    MvIcon(MvIcons.ChevronRight, contentDescription = null, tint = c.coral, size = MvTheme.dims.iconSmall)
                }
            }
            val side = minOf(boxWidth * 0.42f, 160.dp)
            MvCoverArt(
                modifier =
                    Modifier
                        .size(side)
                        .shadow(24.dp, MvTheme.shapes.control, ambientColor = Color.Black.copy(alpha = 0.6f), spotColor = Color.Black.copy(alpha = 0.6f))
                        .border(2.dp, Color.White.copy(alpha = 0.10f), MvTheme.shapes.control),
                round = true,
                image = { CoverImage(artist.hit?.pictureUrl ?: artist.cover, artist.name) },
            )
        }
    }
}

/**
 * Rekomendasi dari riwayat: yang pertama = petak lagu 3 baris, sisanya deretan kartu menyamping, supaya ritme tampilan
 * berganti.
 */
@Composable
fun HomeRecommendationBlock(
    section: RecSection,
    compact: Boolean,
    gutter: Dp,
    currentKey: String?,
    activity: RowActivity,
    onPlay: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    HomeBlock(modifier) {
        HomeSectionTitle(section.title, Modifier.padding(horizontal = gutter), subtitle = section.subtitle)
        if (compact) {
            HomeTrackGrid(section.tracks, gutter, currentKey, activity, onPlay)
        } else {
            TrackRow(section.tracks, gutter, onPlay)
        }
    }
}

/** "Dengar lagi": lagu yang sudah beberapa hari tidak diputar (legacy; tampil bila >= 4 lagu, diatur `homeBlocks`). */
@Composable
fun HomeReplayBlock(
    tracks: List<Track>,
    gutter: Dp,
    onPlay: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    HomeBlock(modifier) {
        HomeSectionTitle(
            title = stringResource(R.string.home_replay_title),
            subtitle = stringResource(R.string.home_replay_subtitle),
            modifier = Modifier.padding(horizontal = gutter),
        )
        TrackRow(tracks, gutter, onPlay)
    }
}

/** "Favorit yang terlupakan": lagu yang dulu sering diputar tetapi sebulan terakhir hampir tidak (diatur `homeBlocks`). */
@Composable
fun HomeForgottenBlock(
    tracks: List<Track>,
    gutter: Dp,
    currentKey: String?,
    activity: RowActivity,
    onPlay: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    HomeBlock(modifier) {
        HomeSectionTitle(
            title = stringResource(R.string.home_forgotten_title),
            subtitle = stringResource(R.string.home_forgotten_subtitle),
            modifier = Modifier.padding(horizontal = gutter),
        )
        HomeTrackGrid(tracks, gutter, currentKey, activity, onPlay)
    }
}

@Composable
private fun TrackRow(
    tracks: List<Track>,
    gutter: Dp,
    onPlay: (Int) -> Unit,
) {
    HomeHorizontalRow(gutter) {
        items(tracks.size, contentType = { "HomeSections:items:534" }, key = { "${tracks[it].id.value}-$it" }) { index ->
            // Lima kartu pertama masuk bertingkat; sisanya langsung ada supaya gulir tidak diperlambat.
            Box(if (index < 5) Modifier.mvIn(index) else Modifier) {
                TrackMediaCard(tracks[index], onPlay = { onPlay(index) })
            }
        }
    }
}

/** Pembungkus blok "Pilih suasanamu" dengan gutter (judul + grid memakai lebar halaman). */
@Composable
fun HomeMoodsBlock(
    gutter: Dp,
    onNavigate: (AppRoute) -> Unit,
    modifier: Modifier = Modifier,
    taste: com.musicverse.shared.home.TasteProfile = com.musicverse.shared.home.TasteProfile.EMPTY,
) {
    Box(modifier.fillMaxWidth().padding(horizontal = gutter)) {
        HomeMoods(onNavigate = onNavigate, gutter = gutter, taste = taste)
    }
}
