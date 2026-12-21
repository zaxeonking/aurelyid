package com.musicverse.shared.data.remote

import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.map
import com.musicverse.shared.core.text.encodeUriComponent
import com.musicverse.shared.data.dto.ItunesRowDto
import com.musicverse.shared.data.dto.ProviderListKey
import com.musicverse.shared.data.dto.parseItunesRows
import com.musicverse.shared.data.mapper.mapItunesTracks
import com.musicverse.shared.data.mapper.pickItunesProfileIds
import com.musicverse.shared.domain.track.Track

/** Storefront iTunes legacy (`STORE = 'ID'`): artis Indonesia sering tidak ada di katalog US. */
internal const val ITUNES_STOREFRONT = "ID"

/** Batas waktu pencarian nama lain judul di legacy (`titleAliases.ts`: `timeoutMs: 6000`). */
internal const val ITUNES_ALIAS_TIMEOUT_MS = 6_000L

/**
 * Klien iTunes Search/Lookup (`https://itunes.apple.com`, kelas A). Padanan `itunesProfiles`/`itunesSongs`
 * (`artistApi.ts`) dan `searchStorefront` (`titleAliases.ts`). Batas waktu 10 dtk (6 dtk untuk nama lain judul),
 * tanpa coba-ulang, galat sama dengan [DeezerApi].
 *
 * Catatan: legacy `titleAliases.ts` tidak memeriksa kunci `error`; di sini [searchSongRows] memakai pembaca yang
 * sama dengan lainnya, jadi badan `{"error": <truthy>}` menjadi `BadResponse("provider_error")`. iTunes memakai
 * `errorMessage`, bukan `error`, jadi perbedaan ini belum pernah teramati [I].
 */
class ItunesApi(
    private val http: ApiHttp,
) {
    /**
     * `/search?term={nama}&media=music&entity=musicArtist&limit=10&country=ID`, lalu ID profil dengan nama SAMA PERSIS
     * dengan [artistName] (maks. 3, `pickItunesProfileIds`).
     */
    suspend fun artistProfileIds(artistName: String): AppResult<List<String>> {
        val url =
            "$ITUNES_BASE_URL/search?term=${encodeUriComponent(artistName)}" +
                "&media=music&entity=musicArtist&limit=10&country=$ITUNES_STOREFRONT"
        return http
            .getProviderList(url, ProviderListKey.ITUNES)
            .map { rows -> pickItunesProfileIds(parseItunesRows(rows), artistName) }
    }

    /** `/lookup?id={profil}&entity=song&limit=200&country=ID`: lagu profil (baris artis dibuang). */
    suspend fun profileSongs(profileId: String): AppResult<List<Track>> {
        val url =
            "$ITUNES_BASE_URL/lookup?id=${encodeUriComponent(profileId)}" +
                "&entity=song&limit=200&country=$ITUNES_STOREFRONT"
        return http
            .getProviderList(url, ProviderListKey.ITUNES)
            .map { rows -> mapItunesTracks(parseItunesRows(rows), profileId) }
    }

    /**
     * `/search?term={term}&country={country}&media=music&entity=song&limit=10`: baris mentah untuk pencarian nama
     * lain judul (`titleAliases.ts`, storefront us/jp/kr). Penyaringan (durasi, artis, aksara) = Fase 18 (D9-5).
     */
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

    /** `/search?entity=podcastEpisode`: episode (judul, nama acara, durasi, `episodeUrl` audio penuh). */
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

    /** `/lookup?id={trackId}`: satu baris (episode/video) menurut id; dipakai bila `episodeUrl` belum diingat. */
    suspend fun lookupRows(
        id: String,
        country: String,
    ): AppResult<List<ItunesRowDto>> {
        val url = "$ITUNES_BASE_URL/lookup?id=${encodeUriComponent(id)}&country=${encodeUriComponent(country)}"
        return http
            .getProviderList(url, ProviderListKey.ITUNES, ITUNES_ALIAS_TIMEOUT_MS)
            .map { rows -> parseItunesRows(rows) }
    }

    /** `/search?entity=musicVideo`: klip video musik resmi (`previewUrl` = cuplikan video). */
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

    /** `/search?entity=podcast`: acara podcast (`collectionId`, nama acara, pembuat, sampul). */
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

    /** `/lookup?id={acara}&entity=podcastEpisode`: episode terbaru satu acara (baris pertama = acaranya sendiri). */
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
