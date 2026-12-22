package id.my.aurely.shared.search

import id.my.aurely.shared.core.error.MvError
import id.my.aurely.shared.core.result.AppResult
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.data.remote.AppleMusicLinkApi
import id.my.aurely.shared.data.remote.DeezerApi
import id.my.aurely.shared.data.dto.YoutubeHitDto
import id.my.aurely.shared.data.remote.SpotifySourceApi
import id.my.aurely.shared.data.remote.YOUTUBE_MUSIC_ORIGIN
import id.my.aurely.shared.data.remote.YoutubeApi
import id.my.aurely.shared.domain.audio.PlaybackMetadata
import id.my.aurely.shared.domain.playlist.RemotePlaylist
import id.my.aurely.shared.domain.track.ImportLink
import id.my.aurely.shared.domain.track.PlaylistUrlValidation
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.domain.track.extractSpotifyTrackId
import id.my.aurely.shared.sync.remote.SpotifyOembedCovers
import id.my.aurely.shared.sync.remote.YoutubeMusicLinkApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit

interface SearchSource {
    suspend fun searchTop(query: String): AppResult<PlaybackMetadata>

    suspend fun trackByLink(url: String): AppResult<PlaybackMetadata>

    suspend fun fetchPlaylist(target: PlaylistUrlValidation.Valid): AppResult<RemotePlaylist>

    suspend fun related(query: String): List<PlaybackMetadata>

    suspend fun fetchLink(link: ImportLink): AppResult<RemotePlaylist> = Outcome.Err(MvError.Unsupported)
}

class SpotifySearchSource(
    private val api: SpotifySourceApi,
    private val deezer: DeezerApi? = null,
    private val oembed: SpotifyOembedCovers? = null,
    private val apple: AppleMusicLinkApi? = null,
    private val youtube: YoutubeMusicLinkApi? = null,
    private val youtubeSearch: YoutubeApi? = null,
) : SearchSource {
    private val songsLock = Mutex()

    private val songsCache = LinkedHashMap<String, List<PlaybackMetadata>>()

    private suspend fun youtubeSongs(query: String): List<PlaybackMetadata> {
        val api = youtubeSearch ?: return emptyList()
        val key = query.trim().lowercase()
        return songsLock.withLock {
            songsCache[key] ?: (api.searchSongs(query, YOUTUBE_SEARCH_TIMEOUT_MS) as? Outcome.Ok)
                ?.value
                .orEmpty()
                .map { it.toMetadata() }
                .also { found ->
                    if (found.isNotEmpty()) {
                        if (songsCache.size >= SONGS_CACHE_MAX) songsCache.remove(songsCache.keys.first())
                        songsCache[key] = found
                    }
                }
        }
    }

    override suspend fun fetchLink(link: ImportLink): AppResult<RemotePlaylist> =
        when (link) {
            is ImportLink.Apple -> apple?.fetch(link) ?: Outcome.Err(MvError.Unsupported)
            is ImportLink.Youtube -> youtube?.fetch(link) ?: Outcome.Err(MvError.Unsupported)
        }

    override suspend fun searchTop(query: String): AppResult<PlaybackMetadata> {
        youtubeSongs(query).firstOrNull()?.let { return Outcome.Ok(it) }
        val primary = api.searchTrackByTitle(query)
        if (primary is Outcome.Ok || deezer == null) return primary
        if ((primary as Outcome.Err).error == MvError.Cancelled) return primary
        val hit = (deezer.searchTracks(query, 1) as? Outcome.Ok)?.value?.firstOrNull()
        return if (hit != null) Outcome.Ok(hit.toMetadata()) else primary
    }

    override suspend fun trackByLink(url: String): AppResult<PlaybackMetadata> = api.trackByLink(url)

    override suspend fun fetchPlaylist(target: PlaylistUrlValidation.Valid): AppResult<RemotePlaylist> {
        val result = api.fetchPlaylist(target)
        if (result !is Outcome.Ok) return result
        var playlist = result.value
        if (playlist.tracks.any { it.coverUrl.isNullOrBlank() }) {
            playlist = applyCovers(playlist, api.coversViaNexa(target))
        }
        if (oembed != null) {
            val ids = playlist.tracks.filter { it.coverUrl.isNullOrBlank() }.mapNotNull { it.externalUrl?.let(::extractSpotifyTrackId) }
            if (ids.isNotEmpty()) playlist = applyCovers(playlist, oembed.trackCovers(ids))
        }
        return Outcome.Ok(if (deezer == null) playlist else fillMissingCovers(playlist, deezer))
    }

    override suspend fun related(query: String): List<PlaybackMetadata> {
        val viaYoutube = youtubeSongs(query)
        if (viaYoutube.isNotEmpty()) return viaYoutube
        val viaSpotify = api.searchRelatedTracks(query)
        if (viaSpotify.isNotEmpty() || deezer == null) return viaSpotify
        return (deezer.searchTracks(query, 10) as? Outcome.Ok)?.value.orEmpty().map { it.toMetadata() }
    }
}

private const val SONGS_CACHE_MAX = 20
private const val YOUTUBE_SEARCH_TIMEOUT_MS = 6_000L
private val SMALL_THUMBNAIL = Regex("=w\\d+-h\\d+")

private fun YoutubeHitDto.toMetadata(): PlaybackMetadata =
    PlaybackMetadata(
        title = title,
        artistText = artist,
        album = album,
        durationSeconds = durationSec?.toInt(),
        year = null,
        coverUrl = cover.replace(SMALL_THUMBNAIL, "=w544-h544").ifBlank { null },
        spotifyUrl = "$YOUTUBE_MUSIC_ORIGIN/watch?v=$id",
    )

private fun Track.toMetadata(): PlaybackMetadata =
    PlaybackMetadata(
        title = title,
        artistText = artistText,
        album = album,
        durationSeconds = durationSeconds,
        year = null,
        coverUrl = coverUrl,
        spotifyUrl = externalUrl,
    )

private fun applyCovers(
    playlist: RemotePlaylist,
    covers: Map<String, String>,
): RemotePlaylist {
    if (covers.isEmpty()) return playlist
    val tracks =
        playlist.tracks.map { track ->
            if (!track.coverUrl.isNullOrBlank()) {
                track
            } else {
                track.externalUrl
                    ?.let(::extractSpotifyTrackId)
                    ?.let(covers::get)
                    ?.let { track.copy(coverUrl = it) }
                    ?: track
            }
        }
    val cover = playlist.coverUrl?.takeIf { it.isNotBlank() } ?: tracks.firstNotNullOfOrNull { it.coverUrl }
    return playlist.copy(tracks = tracks, coverUrl = cover)
}

private const val COVER_FILL_MAX = 200
private const val COVER_FILL_PARALLEL = 5

private suspend fun fillMissingCovers(
    playlist: RemotePlaylist,
    deezer: DeezerApi,
): RemotePlaylist {
    val missing = playlist.tracks.withIndex().filter { it.value.coverUrl.isNullOrBlank() }.take(COVER_FILL_MAX)
    if (missing.isEmpty()) return playlist
    val gate = Semaphore(COVER_FILL_PARALLEL)
    val found: Map<Int, String> =
        coroutineScope {
            missing
                .map { (index, track) ->
                    async {
                        gate.withPermit {
                            val hit =
                                (deezer.searchTracks("${track.artistText} ${track.title}", 5) as? Outcome.Ok)
                                    ?.value
                                    ?.firstOrNull { !it.coverUrl.isNullOrBlank() && sameSong(track, it) }
                            hit?.coverUrl?.let { index to it }
                        }
                    }
                }.awaitAll()
                .filterNotNull()
                .toMap()
        }
    if (found.isEmpty()) return playlist
    val tracks = playlist.tracks.mapIndexed { i, t -> found[i]?.let { t.copy(coverUrl = it) } ?: t }
    val cover = playlist.coverUrl?.takeIf { it.isNotBlank() } ?: tracks.firstNotNullOfOrNull { it.coverUrl }
    return playlist.copy(tracks = tracks, coverUrl = cover)
}

private fun normalizeForMatch(text: String): String =
    text
        .lowercase()
        .replace(Regex("\\(.*?\\)|\\[.*?]"), " ")
        .replace(Regex("[^\\p{L}\\p{N}]+"), "")

private fun sameSong(
    wanted: Track,
    hit: Track,
): Boolean {
    val t1 = normalizeForMatch(wanted.title)
    val t2 = normalizeForMatch(hit.title)
    if (t1.isEmpty() || t2.isEmpty()) return false
    val titleOk = t1 == t2 || t1.contains(t2) || t2.contains(t1)
    val a1 = normalizeForMatch(wanted.artistText.substringBefore(','))
    val a2 = normalizeForMatch(hit.artistText)
    val artistOk = a1.isEmpty() || a2.isEmpty() || a2.contains(a1) || a1.contains(a2)
    return titleOk && artistOk
}
