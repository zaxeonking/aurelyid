package id.my.aurely.shared.data.remote

import id.my.aurely.shared.core.result.AppResult
import id.my.aurely.shared.core.result.map
import id.my.aurely.shared.core.text.encodeUriComponent
import id.my.aurely.shared.data.dto.ItunesRowDto
import id.my.aurely.shared.data.dto.ProviderListKey
import id.my.aurely.shared.data.dto.parseItunesRows
import id.my.aurely.shared.data.mapper.mapItunesTracks
import id.my.aurely.shared.data.mapper.pickItunesProfileIds
import id.my.aurely.shared.domain.track.Track

internal const val ITUNES_STOREFRONT = "ID"

internal const val ITUNES_ALIAS_TIMEOUT_MS = 6_000L

class ItunesApi(
    private val http: ApiHttp,
) {
    suspend fun artistProfileIds(artistName: String): AppResult<List<String>> {
        val url =
            "$ITUNES_BASE_URL/search?term=${encodeUriComponent(artistName)}" +
                "&media=music&entity=musicArtist&limit=10&country=$ITUNES_STOREFRONT"
        return http
            .getProviderList(url, ProviderListKey.ITUNES)
            .map { rows -> pickItunesProfileIds(parseItunesRows(rows), artistName) }
    }

    suspend fun profileSongs(profileId: String): AppResult<List<Track>> {
        val url =
            "$ITUNES_BASE_URL/lookup?id=${encodeUriComponent(profileId)}" +
                "&entity=song&limit=200&country=$ITUNES_STOREFRONT"
        return http
            .getProviderList(url, ProviderListKey.ITUNES)
            .map { rows -> mapItunesTracks(parseItunesRows(rows), profileId) }
    }

    suspend fun searchSongRows(
        term: String,
        country: String,
    ): AppResult<List<ItunesRowDto>> {
        val url =
            "$ITUNES_BASE_URL/search?term=${encodeUriComponent(term)}" +
                "&country=${encodeUriComponent(country)}&media=music&entity=song&limit=10"
        return http
            .getProviderList(url, ProviderListKey.ITUNES, ITUNES_ALIAS_TIMEOUT_MS)
            .map { rows -> parseItunesRows(rows) }
    }

    suspend fun searchPodcastEpisodeRows(
        term: String,
        country: String,
    ): AppResult<List<ItunesRowDto>> {
        val url =
            "$ITUNES_BASE_URL/search?term=${encodeUriComponent(term)}" +
                "&country=${encodeUriComponent(country)}&media=podcast&entity=podcastEpisode&limit=10"
        return http
            .getProviderList(url, ProviderListKey.ITUNES, ITUNES_ALIAS_TIMEOUT_MS)
            .map { rows -> parseItunesRows(rows) }
    }

    suspend fun lookupRows(
        id: String,
        country: String,
    ): AppResult<List<ItunesRowDto>> {
        val url = "$ITUNES_BASE_URL/lookup?id=${encodeUriComponent(id)}&country=${encodeUriComponent(country)}"
        return http
            .getProviderList(url, ProviderListKey.ITUNES, ITUNES_ALIAS_TIMEOUT_MS)
            .map { rows -> parseItunesRows(rows) }
    }

    suspend fun searchMusicVideoRows(
        term: String,
        country: String,
    ): AppResult<List<ItunesRowDto>> {
        val url =
            "$ITUNES_BASE_URL/search?term=${encodeUriComponent(term)}" +
                "&country=${encodeUriComponent(country)}&media=musicVideo&entity=musicVideo&limit=10"
        return http
            .getProviderList(url, ProviderListKey.ITUNES, ITUNES_ALIAS_TIMEOUT_MS)
            .map { rows -> parseItunesRows(rows) }
    }

    suspend fun searchPodcastRows(
        term: String,
        country: String,
    ): AppResult<List<ItunesRowDto>> {
        val url =
            "$ITUNES_BASE_URL/search?term=${encodeUriComponent(term)}" +
                "&country=${encodeUriComponent(country)}&media=podcast&entity=podcast&limit=10"
        return http
            .getProviderList(url, ProviderListKey.ITUNES, ITUNES_ALIAS_TIMEOUT_MS)
            .map { rows -> parseItunesRows(rows) }
    }

    suspend fun podcastEpisodeRows(
        collectionId: String,
        country: String,
    ): AppResult<List<ItunesRowDto>> {
        val url =
            "$ITUNES_BASE_URL/lookup?id=${encodeUriComponent(collectionId)}" +
                "&country=${encodeUriComponent(country)}&media=podcast&entity=podcastEpisode&limit=200"
        return http
            .getProviderList(url, ProviderListKey.ITUNES, ITUNES_ALIAS_TIMEOUT_MS)
            .map { rows -> parseItunesRows(rows) }
    }
}
