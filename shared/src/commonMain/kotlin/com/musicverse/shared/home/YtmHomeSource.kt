package com.musicverse.shared.home

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.domain.catalog.Artist
import com.musicverse.shared.domain.catalog.Genre
import com.musicverse.shared.domain.catalog.NewAlbumHit
import com.musicverse.shared.domain.catalog.PlaylistHit
import com.musicverse.shared.domain.catalog.PlaylistHitWithTracks
import com.musicverse.shared.domain.track.ImportLink
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import com.musicverse.shared.domain.track.YoutubeKind
import com.musicverse.shared.sync.remote.YTM_ORIGIN
import com.musicverse.shared.sync.remote.YoutubeMusicLinkApi
import com.musicverse.shared.sync.remote.YtmFeedApi
import com.musicverse.shared.sync.remote.YtmFeedParser
import com.musicverse.shared.sync.remote.YtmItem
import com.musicverse.shared.sync.remote.YtmItemKind
import com.musicverse.shared.sync.remote.tidyCoverUrl
import kotlinx.serialization.json.JsonElement

private const val GENRE_PREFIX = "ytm-"

/**
 * Rilis baru, playlist chart, genre Jelajah, dan isi playlist/album dari YouTube Music. Sisanya (dan bila YouTube
 * Music gagal atau kosong untuk rilis/chart/genre) tetap dari [fallback] (Deezer).
 */
class YtmHomeSource(
    private val fallback: HomeDataSource,
    private val feed: YtmFeedApi,
    private val links: YoutubeMusicLinkApi,
) : HomeDataSource by fallback {
    override suspend fun newReleases(limit: Int): AppResult<List<NewAlbumHit>> {
        val hits =
            items(feed.newReleases(), YtmItemKind.Album).take(limit).map {
                NewAlbumHit(it.id, it.title, it.subtitle.substringAfter("• "), it.coverUrl)
            }
        return if (hits.isEmpty()) fallback.newReleases(limit) else Outcome.Ok(hits)
    }

    override suspend fun chartPlaylists(limit: Int): AppResult<List<PlaylistHit>> {
        val hits =
            items(feed.charts(), YtmItemKind.Playlist).take(limit).map {
                PlaylistHit(it.id, it.title, it.coverUrl, it.coverUrl, 0, "YouTube Music", null)
            }
        return if (hits.isEmpty()) fallback.chartPlaylists(limit) else Outcome.Ok(hits)
    }

    override suspend fun browseGenres(): AppResult<List<Genre>> {
        val page = (feed.moodsAndGenres() as? Outcome.Ok)?.value ?: return fallback.genres()
        val all = YtmFeedParser.categories(page)
        // Halaman berisi dua kelompok: mood lebih dulu, genre terakhir.
        val genres = all.filter { it.group == all.last().group }.map { Genre(GENRE_PREFIX + it.params, it.title, null) }
        return if (genres.isEmpty()) fallback.genres() else Outcome.Ok(genres)
    }

    override suspend fun genreTracks(
        genreId: String,
        limit: Int,
    ): AppResult<List<Track>> {
        if (!genreId.startsWith(GENRE_PREFIX)) return fallback.genreTracks(genreId, limit)
        return when (val r = feed.category(genreId.removePrefix(GENRE_PREFIX))) {
            is Outcome.Ok -> Outcome.Ok(items(r, YtmItemKind.Song).take(limit).map(::track))
            is Outcome.Err -> r
        }
    }

    override suspend fun genreArtists(
        genreId: String,
        limit: Int,
    ): AppResult<List<Artist>> =
        if (genreId.startsWith(GENRE_PREFIX)) Outcome.Ok(emptyList()) else fallback.genreArtists(genreId, limit)

    override suspend fun playlistDetail(playlistId: String): AppResult<PlaylistHitWithTracks?> {
        val link =
            when {
                playlistId.startsWith("VL") -> link(YoutubeKind.Playlist, playlistId.removePrefix("VL"), "playlist?list=")
                playlistId.startsWith("MPRE") -> link(YoutubeKind.Album, playlistId, "browse/")
                else -> return fallback.playlistDetail(playlistId)
            }
        return when (val r = links.fetch(link)) {
            is Outcome.Ok -> {
                val p = r.value
                val hit = PlaylistHit(playlistId, p.title, p.coverUrl, p.coverUrl, p.tracks.size, p.author, null)
                Outcome.Ok(PlaylistHitWithTracks(hit, p.tracks))
            }
            is Outcome.Err -> Outcome.Err(MvError.BadResponse("ytm_playlist"))
        }
    }

    private fun link(
        kind: YoutubeKind,
        id: String,
        path: String,
    ) = ImportLink.Youtube(kind, id, "$YTM_ORIGIN/$path$id")

    /** Rak pertama yang berisi [kind]; kosong bila permintaan gagal. */
    private fun items(
        page: AppResult<JsonElement>,
        kind: YtmItemKind,
    ): List<YtmItem> =
        (page as? Outcome.Ok)
            ?.value
            ?.let { YtmFeedParser.sections(it) }
            ?.map { section -> section.items.filter { it.kind == kind } }
            ?.firstOrNull { it.isNotEmpty() }
            .orEmpty()

    private fun track(item: YtmItem) =
        Track(
            id = TrackId("ytm-${item.id}"),
            title = item.title,
            artistText = item.subtitle.substringBefore(" •"),
            album = "",
            durationSeconds = null,
            coverUrl = tidyCoverUrl(item.coverUrl),
            externalUrl = "$YTM_ORIGIN/watch?v=${item.id}",
            isrc = null,
        )
}
