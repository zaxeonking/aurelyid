package com.musicverse.shared.data.remote

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.result.flatMap
import com.musicverse.shared.core.result.getOrNull
import com.musicverse.shared.core.result.map
import com.musicverse.shared.core.text.encodeUriComponent
import com.musicverse.shared.core.text.trimJs
import com.musicverse.shared.data.dto.DEFAULT_SUGGESTION_LIMIT
import com.musicverse.shared.data.dto.escapeLucene
import com.musicverse.shared.data.dto.mergeSuggestions
import com.musicverse.shared.data.dto.parseItunesSuggestions
import com.musicverse.shared.data.dto.parseJsonText
import com.musicverse.shared.data.dto.parseMusicBrainzSuggestions
import com.musicverse.shared.data.dto.parseYtmSuggestions
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import kotlin.math.min

private const val MUSICBRAINZ_BASE_URL = "https://musicbrainz.org/ws/2/recording"
private const val YTM_SUGGEST_URL = "$YOUTUBE_MUSIC_ORIGIN/youtubei/v1/music/get_search_suggestions"
private const val YTM_SUGGEST_CLIENT_VERSION = "1.20260222.01.00"
private const val SUGGEST_USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) " +
        "Chrome/131.0.0.0 Safari/537.36"

/**
 * `User-Agent` MusicBrainz persis legacy. MusicBrainz mewajibkan UA yang jelas DENGAN kontak pengembang
 * (https://musicbrainz.org/doc/MusicBrainz_API/Rate_Limiting); legacy sendiri menandainya "isi kontak Anda sebelum
 * merilis". Pemilik mengisinya lewat parameter konstruktor bila akan dirilis.
 */
const val MUSICBRAINZ_DEFAULT_USER_AGENT = "MusicVerse/0.4 (Android app; search suggestions)"

private const val YTM_TIMEOUT_MS = 6_000L
private const val ITUNES_TIMEOUT_MS = 5_000L
private const val MUSICBRAINZ_TIMEOUT_MS = 6_000L
private const val MIN_QUERY_LENGTH = 2
private const val MAX_PROVIDER_ROWS = 25
private const val ROWS_PER_SUGGESTION = 3

/**
 * Saran pencarian (padanan `plugins/suggestions.ts`): YouTube Music `get_search_suggestions` (utama), iTunes Search
 * dan MusicBrainz (pelengkap). Setiap penyedia mengembalikan daftar teks atau galat; [suggest] meniru
 * `getSearchSuggestions`: utama dahulu, bila kurang dari `limit` kedua pelengkap dipanggil BERSAMAAN, hasil digabung
 * berurutan tanpa duplikat, dan galat apa pun menjadi daftar kosong ("saran hanyalah bonus").
 *
 * Tidak dipindah: cache hasil (legacy `Map` 50 entri; N10 untuk semua cache), `listSuggestionProviders`,
 * cek `isNativeApp()` (N40).
 */
class SearchSuggestionsApi(
    private val http: ApiHttp,
    private val endpoints: ApiEndpoints,
    private val musicBrainzUserAgent: String = MUSICBRAINZ_DEFAULT_USER_AGENT,
) {
    /** `music/get_search_suggestions`; tanpa kunci saran = `Unsupported` (tanpa permintaan). Batas 6 dtk. */
    suspend fun ytmSuggestions(
        query: String,
        limit: Int = DEFAULT_SUGGESTION_LIMIT,
    ): AppResult<List<String>> {
        val key = endpoints.youtubeSuggestKey() ?: return Outcome.Err(MvError.Unsupported)
        val body =
            buildJsonObject {
                putJsonObject("context") {
                    putJsonObject("client") {
                        put("clientName", "WEB_REMIX")
                        put("clientVersion", YTM_SUGGEST_CLIENT_VERSION)
                        put("hl", "en")
                        put("gl", "US")
                    }
                }
                put("input", query)
            }
        val headers =
            mapOf(
                "User-Agent" to SUGGEST_USER_AGENT,
                "Accept" to "application/json",
                "Accept-Language" to "en-US,en;q=0.9",
                "Origin" to YOUTUBE_MUSIC_ORIGIN,
                "Referer" to "$YOUTUBE_MUSIC_ORIGIN/",
                "X-Goog-Api-Key" to key,
            )
        return http
            .postJson("$YTM_SUGGEST_URL?key=$key", body.toString(), YTM_TIMEOUT_MS, headers)
            .flatMap { parseJsonText(it) }
            .map { parseYtmSuggestions(it, limit) }
    }

    /** iTunes Search (`media=music&entity=song`), maks. `min(25, limit * 3)` baris; batas 5 dtk. */
    suspend fun itunesSuggestions(
        query: String,
        limit: Int = DEFAULT_SUGGESTION_LIMIT,
    ): AppResult<List<String>> {
        val rows = min(MAX_PROVIDER_ROWS, limit * ROWS_PER_SUGGESTION)
        val url = "$ITUNES_BASE_URL/search?term=${encodeUriComponent(query)}&media=music&entity=song&limit=$rows"
        return http
            .getText(url, ITUNES_TIMEOUT_MS, mapOf("Accept" to "application/json"))
            .flatMap { parseJsonText(it) }
            .map { parseItunesSuggestions(it, limit) }
    }

    /** MusicBrainz `recording` (kueri di-escape Lucene), maks. `min(25, limit * 3)` baris; batas 6 dtk. */
    suspend fun musicBrainzSuggestions(
        query: String,
        limit: Int = DEFAULT_SUGGESTION_LIMIT,
    ): AppResult<List<String>> {
        val rows = min(MAX_PROVIDER_ROWS, limit * ROWS_PER_SUGGESTION)
        val url = "$MUSICBRAINZ_BASE_URL?query=${encodeUriComponent(escapeLucene(query))}&fmt=json&limit=$rows"
        val headers = mapOf("User-Agent" to musicBrainzUserAgent, "Accept" to "application/json")
        return http
            .getText(url, MUSICBRAINZ_TIMEOUT_MS, headers)
            .flatMap { parseJsonText(it) }
            .map { parseMusicBrainzSuggestions(it, limit) }
    }

    /** Saran cepat dari provider utama saja; cocok untuk UI live saat pengguna masih mengetik. */
    suspend fun suggestPrimary(
        query: String,
        limit: Int = DEFAULT_SUGGESTION_LIMIT,
    ): List<String> {
        val text = query.trimJs()
        if (text.length < MIN_QUERY_LENGTH) return emptyList()
        return ytmSuggestions(text, limit).getOrNull().orEmpty()
    }

    /** Padanan `getSearchSuggestions`; selalu mengembalikan daftar. Kueri < 2 karakter (setelah `trim()`) = kosong. */
    suspend fun suggest(
        query: String,
        limit: Int = DEFAULT_SUGGESTION_LIMIT,
    ): List<String> {
        val text = query.trimJs()
        if (text.length < MIN_QUERY_LENGTH) return emptyList()
        val first = mergeSuggestions(listOf(ytmSuggestions(text, limit).orEmpty()), text, limit)
        if (first.size >= limit) return first
        val rest =
            coroutineScope {
                listOf(
                    async { itunesSuggestions(text, limit).orEmpty() },
                    async { musicBrainzSuggestions(text, limit).orEmpty() },
                ).awaitAll()
            }
        return mergeSuggestions(listOf(first) + rest, text, limit)
    }

    private fun AppResult<List<String>>.orEmpty(): List<String> = getOrNull() ?: emptyList()
}
