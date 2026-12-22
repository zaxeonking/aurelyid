package id.my.aurely.shared.home

import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.core.result.getOrNull
import id.my.aurely.shared.core.text.normalizeSearchText
import id.my.aurely.shared.domain.catalog.Artist
import id.my.aurely.shared.domain.catalog.Genre
import id.my.aurely.shared.domain.catalog.NewAlbumHit
import id.my.aurely.shared.domain.catalog.PlaylistHit
import id.my.aurely.shared.domain.catalog.PlaylistHitWithTracks
import id.my.aurely.shared.domain.track.Track
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

private const val CHART_TRACKS_LIMIT = 30
private const val RADIO_LIMIT = 20
private const val GENRE_TRACKS_LIMIT = 50
private const val GENRE_ARTISTS_LIMIT = 12
private const val MOOD_TRACKS_LIMIT = 50
private const val CHART_PLAYLISTS_LIMIT = 14
private const val NEW_RELEASES_LIMIT = 16

class HomeFeedService(
    private val source: HomeDataSource,
    private val cache: HomeCache,
) {
    private val tracksCodec = ListCodec(TrackCodec)
    private val artistsCodec = ListCodec(ArtistCodec)
    private val playlistsCodec = ListCodec(PlaylistHitCodec)

    suspend fun chartTracks(): List<Track>? =
        cache.cached(HomeCacheKeys.CHART_TRACKS, HomeTtl.CHART, tracksCodec) {
            source.chartTracks(CHART_TRACKS_LIMIT).getOrNull()
        }

    suspend fun artistRadio(artistId: String): List<Track>? =
        cache.cached(HomeCacheKeys.radio(artistId), HomeTtl.RADIO, tracksCodec) {
            source.artistRadio(artistId, RADIO_LIMIT).getOrNull()
        }

    suspend fun resolveArtistByName(name: String): Artist? {
        val key = normalizeSearchText(name)
        if (key.isEmpty()) return null
        return cache.cached(HomeCacheKeys.artistByName(key), HomeTtl.ARTIST, ArtistCodec) {
            val results = source.searchArtists(name).getOrNull().orEmpty()
            results.firstOrNull { normalizeSearchText(it.name) == key }
                ?: results.firstOrNull { sameArtist(it.name, name) }
        }
    }

    suspend fun resolveArtistByQuery(query: String): Artist? {
        val key = normalizeSearchText(query)
        if (key.isEmpty()) return null
        return cache.cached(HomeCacheKeys.artistBySeed(key), HomeTtl.ARTIST, ArtistCodec) {
            source.searchTrackArtist(query).getOrNull()
        }
    }

    suspend fun artistGenreIds(
        artist: String,
        sampleTitle: String,
    ): List<Long>? {
        val key = normalizeSearchText(artist)
        if (key.isEmpty() || sampleTitle.isBlank()) return null
        val text =
            cache.cached(HomeCacheKeys.artistGenres(key), HomeTtl.ARTIST, TextCodec) {
                source.artistGenreIds(artist, sampleTitle).getOrNull()?.joinToString(",")?.ifEmpty { "-" }
            } ?: return null
        return text.split(',').mapNotNull { it.toLongOrNull() }
    }

    suspend fun genres(): List<Genre>? =
        cache.cached(HomeCacheKeys.GENRES, HomeTtl.GENRES, ListCodec(GenreCodec)) {
            source.genres().getOrNull()
        }

    suspend fun browseGenres(): List<Genre>? =
        cache.cached("mv:browse:ytm-genres:k1", HomeTtl.LIST, ListCodec(GenreCodec)) {
            source.browseGenres().getOrNull()
        }

    suspend fun genreTracks(genreId: String): List<Track>? =
        cache.cached(HomeCacheKeys.genreTracks(genreId), HomeTtl.LIST, tracksCodec) {
            source.genreTracks(genreId, GENRE_TRACKS_LIMIT).getOrNull()
        }

    suspend fun genreArtists(genreId: String): List<Artist>? =
        cache.cached(HomeCacheKeys.genreArtists(genreId), HomeTtl.LIST, artistsCodec) {
            source.genreArtists(genreId, GENRE_ARTISTS_LIMIT).getOrNull()
        }

    suspend fun moodTracks(query: String): List<Track>? =
        cache.cached(HomeCacheKeys.mood(normalizeSearchText(query)), HomeTtl.MOOD, tracksCodec) {
            source.moodTracks(query, MOOD_TRACKS_LIMIT).getOrNull()?.takeIf { it.isNotEmpty() }
        }

    suspend fun chartPlaylists(): List<PlaylistHit>? =
        cache.cached(HomeCacheKeys.CHART_PLAYLISTS, HomeTtl.CHART, playlistsCodec) {
            source.chartPlaylists(CHART_PLAYLISTS_LIMIT).getOrNull()
        }

    suspend fun newReleases(): List<NewAlbumHit>? =
        cache.cached(HomeCacheKeys.NEW_RELEASES, HomeTtl.CHART, ListCodec(NewAlbumHitCodec)) {
            source.newReleases(NEW_RELEASES_LIMIT).getOrNull()
        }

    suspend fun shelfPlaylists(
        shelfId: String,
        queries: List<String>,
        perQuery: Int,
    ): List<PlaylistHit>? =
        cache.cached(HomeCacheKeys.shelf(shelfId), HomeTtl.SHELF, playlistsCodec) {
            val seen = HashSet<String>()
            val out = ArrayList<PlaylistHit>()
            for (query in queries) {
                when (val found = source.searchPlaylists(query, perQuery)) {
                    is Outcome.Ok ->
                        for (hit in found.value) {
                            if (hit.id in seen || hit.coverUrl.isNullOrEmpty()) continue
                            seen += hit.id
                            out += hit
                        }
                    is Outcome.Err -> currentCoroutineContext().ensureActive()
                }
            }
            out.takeIf { it.isNotEmpty() }
        }

    suspend fun shelfPlaylists(shelf: ShelfDef): List<PlaylistHit>? {
        val def = shelf.source as? ShelfSource.Playlists ?: return null
        return shelfPlaylists(shelf.id, def.queries, def.perQuery)
    }

    suspend fun playlistDetail(playlistId: String): PlaylistHitWithTracks? =
        cache.cached(HomeCacheKeys.playlist(playlistId), HomeTtl.PLAYLIST, PlaylistHitWithTracksCodec) {
            source.playlistDetail(playlistId).getOrNull()?.takeIf { it.tracks.isNotEmpty() }
        }
}
