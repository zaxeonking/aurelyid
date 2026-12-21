package com.musicverse.app.ui.search

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import com.musicverse.app.designsystem.mvClickable
import com.musicverse.app.designsystem.mvFocusRing
import com.musicverse.app.designsystem.mvPressScale
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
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
import com.musicverse.app.designsystem.mvItem
import com.musicverse.app.ui.image.CoverImage
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.search.PodcastPhase
import com.musicverse.shared.search.PodcastSearchRunner
import com.musicverse.shared.search.PodcastSearchState
import com.musicverse.shared.search.PodcastShow
import com.musicverse.shared.search.buildSearchIndex
import com.musicverse.shared.search.filterSearchIndex

/** Episode per halaman di daftar acara (Sebelumnya / Berikutnya). */
const val PODCAST_PAGE_SIZE = 40

@Composable
private fun PodcastRow(
    show: PodcastShow,
    onOpen: () -> Unit,
    gutter: Dp,
) {
    MvTrackRow(
        title = show.title,
        artist = show.author,
        onClick = onOpen,
        modifier = Modifier.padding(horizontal = (gutter - 8.dp).coerceAtLeast(0.dp)),
        cover = { MvCoverArt(size = 48.dp, image = { CoverImage(show.coverUrl, show.title) }) },
    )
}

/** Gelembung acara untuk "Terakhir dibuka" (sama dengan [ArtistBubble]; sampul persegi membulat, bukan lingkaran). */
@Composable
private fun PodcastBubble(
    show: PodcastShow,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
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
                .semantics(mergeDescendants = true) { contentDescription = show.title }
                .padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(80.dp).clip(MvTheme.shapes.control)) { CoverImage(show.coverUrl, show.title) }
        BasicText(
            show.title,
            style = MvTheme.type.caption.copy(color = MvTheme.colors.ink, textAlign = TextAlign.Center),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Lingkungan baris episode: tanpa geser/menu lagu (rows = null) dan memutar lewat [onPlayEpisodes] supaya video episode
 * dipasang dulu sebagai pilihan manual. Dipakai daftar episode acara DAN bagian "Episode" hasil cari.
 */
private fun podcastEnv(
    env: SearchEnv,
    onPlayEpisodes: (List<Track>, Int) -> Unit,
) = SearchEnv(
    gutter = env.gutter,
    currentKey = env.currentKey,
    activity = env.activity,
    navigate = env.navigate,
    up = env.up,
    playTracks = onPlayEpisodes,
    showToast = env.showToast,
    rows = null,
)

/**
 * Panel pil Podcast di Jelajah (pola sama dengan `artistPanelItems`): Idle = petunjuk; Searching = kerangka; List =
 * acara hasil cari (+ bagian "Episode" bila judul episode cocok, maks. ~10, ketuk = putar); acara terbuka =
 * episodenya (ketuk = putar, dengan video episode dipasang persis lewat [onPlayEpisodes]). Semua keputusan status ada
 * di [PodcastSearchRunner]; fungsi ini hanya menggambar.
 */
fun LazyListScope.podcastPanelItems(
    state: PodcastSearchState,
    runner: PodcastSearchRunner,
    env: SearchEnv,
    onPlayEpisodes: (List<Track>, Int) -> Unit,
    onBack: () -> Unit = {},
    onSaveToPodcasts: (List<Track>) -> Unit = {},
    /** Halaman daftar episode yang sedang tampil (mulai 0); [PODCAST_PAGE_SIZE] episode per halaman. */
    page: Int = 0,
    onPageChange: (Int) -> Unit = {},
    /** Kolom cari episode (di bawah "Save to Podcasts"): menyaring judul episode; antrean tetap SEMUA episode. */
    filter: String = "",
    onFilterChange: (String) -> Unit = {},
) {
    val selected = state.selected
    if (selected == null) {
        when (state.phase) {
            PodcastPhase.Idle ->
                if (state.recent.isNotEmpty()) {
                    // "Terakhir dibuka": acara yang pernah dibuka, sama seperti baris artis di mode Artis.
                    item(key = "podcast:recent") { Box(mvItem()) {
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
                                items(state.recent, contentType = { "PodcastPanelSection:items:161" }, key = { it.id }) { show -> Box(mvItem()) {
                                    PodcastBubble(show, onOpen = { runner.open(show) })
                                }}
                            }
                        }
                    }}
                } else {
                    item(key = "podcast:hint") { Box(mvItem()) {
                        BasicText(
                            stringResource(R.string.search_podcast_hint),
                            style = MvTheme.type.body.copy(color = MvTheme.colors.inkMuted),
                            modifier = Modifier.padding(horizontal = env.gutter),
                        )
                    }}
                }
            PodcastPhase.Searching -> item(key = "podcast:searching") { Box(mvItem()) { TrackSkeletonRows(env.gutter) } }
            PodcastPhase.List -> {
                val hits = state.episodeHits
                if (state.shows.isEmpty() && hits.isEmpty()) {
                    item(key = "podcast:none") { Box(mvItem()) {
                        MvEmptyState(
                            icon = MvIcons.Search,
                            title = stringResource(R.string.search_podcast_none),
                            description = stringResource(R.string.search_podcast_none_body, state.submitted),
                            compact = true,
                            modifier = Modifier.padding(horizontal = env.gutter),
                        )
                    }}
                } else {
                    items(state.shows, contentType = { "PodcastPanelSection:items:190" }, key = { "podcast:${it.id}" }) { show -> Box(mvItem()) {
                        PodcastRow(show, onOpen = { runner.open(show) }, gutter = env.gutter)
                    }}
                    if (hits.isNotEmpty()) {
                        item(key = "podcast:hits-header") { Box(mvItem()) {
                            Row(Modifier.padding(start = env.gutter, end = env.gutter, top = 16.dp, bottom = 4.dp)) {
                                MvSectionHeader(stringResource(R.string.search_podcast_episodes_section))
                            }
                        }}
                        val hitsIndex = buildSearchIndex(hits, includeAlbum = false)
                        trackItems("podcast-hits", hitsIndex, hits, podcastEnv(env, onPlayEpisodes))
                    }
                }
            }
            PodcastPhase.Error ->
                item(key = "podcast:error") { Box(mvItem()) {
                    ErrorCard(
                        stringResource(R.string.search_podcast_error),
                        stringResource(R.string.search_artist_error_body),
                        env.gutter,
                        runner::retry,
                    )
                }}
            PodcastPhase.Loading, PodcastPhase.Episodes -> Unit
        }
        return
    }

    // Tombol Kembali ada di stickyHeader kolom cari (SearchScreen.backSpec), bukan di sini, supaya ikut menempel saat digulir.
    item(key = "podcast:header") { Box(mvItem()) {
        Box(Modifier.padding(horizontal = env.gutter)) {
            PodcastHero(selected, episodeCount = if (state.phase == PodcastPhase.Episodes) state.episodes.size else 0)
        }
    }}
    when (state.phase) {
        PodcastPhase.Error ->
            item(key = "podcast:episodes-error") { Box(mvItem()) {
                ErrorCard(
                    stringResource(R.string.search_podcast_episodes_error),
                    stringResource(R.string.search_artist_error_body),
                    env.gutter,
                    runner::retry,
                )
            }}
        PodcastPhase.Episodes -> {
            val episodes = state.episodes
            if (episodes.isEmpty()) {
                item(key = "podcast:episodes-none") { Box(mvItem()) {
                    MvEmptyState(
                        icon = MvIcons.Music,
                        title = stringResource(R.string.search_podcast_episodes_none),
                        compact = true,
                        modifier = Modifier.padding(horizontal = env.gutter),
                    )
                }}
            } else {
                val podEnv = podcastEnv(env, onPlayEpisodes)
                item(key = "podcast:actions") { Box(mvItem()) {
                    Column(Modifier.padding(horizontal = env.gutter), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        ArtistActions(episodes, podEnv)
                        PodcastSaveButton(onClick = { onSaveToPodcasts(episodes) })
                        FilterField(
                            value = filter,
                            onValueChange = onFilterChange,
                            placeholder = stringResource(R.string.search_podcast_filter_hint),
                        )
                    }
                }}
                // Disaring: entri membawa indeks aslinya, jadi antrean tetap SEMUA episode dan memutar dari hasil saringan terus berlanjut.
                val matched = filterSearchIndex(buildSearchIndex(episodes, includeAlbum = false), filter)
                if (matched.isEmpty()) {
                    item(key = "podcast:nomatch") { Box(mvItem()) {
                        BasicText(
                            stringResource(R.string.search_podcast_no_match),
                            style = MvTheme.type.body.copy(color = MvTheme.colors.inkMuted),
                            modifier = Modifier.padding(horizontal = env.gutter, vertical = 16.dp),
                        )
                    }}
                    return
                }
                val pageCount = (matched.size + PODCAST_PAGE_SIZE - 1) / PODCAST_PAGE_SIZE
                val current = page.coerceIn(0, pageCount - 1)
                val entries = matched.subList(current * PODCAST_PAGE_SIZE, minOf(matched.size, (current + 1) * PODCAST_PAGE_SIZE))
                trackItems("podcast-episodes", entries, episodes, podEnv)
                if (pageCount > 1) {
                    item(key = "podcast:pager") { Box(mvItem()) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = env.gutter),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            MvButton(
                                text = stringResource(R.string.search_podcast_prev),
                                onClick = { onPageChange(current - 1) },
                                enabled = current > 0,
                                variant = MvButtonVariant.Secondary,
                            )
                            BasicText(
                                stringResource(R.string.search_podcast_page, current + 1, pageCount),
                                style = MvTheme.type.body.copy(color = MvTheme.colors.inkMuted),
                            )
                            MvButton(
                                text = stringResource(R.string.search_podcast_next),
                                onClick = { onPageChange(current + 1) },
                                enabled = current < pageCount - 1,
                                variant = MvButtonVariant.Secondary,
                            )
                        }
                    }}
                }
            }
        }
        else -> item(key = "podcast:episodes-loading") { Box(mvItem()) { TrackSkeletonRows(env.gutter) } }
    }
}
