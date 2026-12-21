package com.musicverse.shared.search

import com.musicverse.shared.core.text.trimJs
import com.musicverse.shared.domain.track.PlaylistUrlValidation
import com.musicverse.shared.domain.track.extractSpotifyTrackLink
import com.musicverse.shared.domain.track.parseMusicLink
import com.musicverse.shared.domain.track.validateSpotifyPlaylistUrl

/**
 * Isi kolom cari/impor setelah diklasifikasi (legacy `ImportInput` di `utils/spotifyUrl.ts`, PAR-SRCH-01).
 * Sengaja terpisah dari [SearchInputKind]: [Track] membawa URL ternormalisasi, [Search] membawa kueri terpotong.
 */
sealed interface ImportInput {
    data object Empty : ImportInput

    /** Tautan lagu Spotify; [url] sudah `https://open.spotify.com/track/{id}` tanpa query. */
    data class Track(
        val url: String,
    ) : ImportInput

    /** Tautan lain: pemanggil memvalidasinya sebagai tautan playlist. */
    data object Playlist : ImportInput

    /** Bukan tautan: judul lagu (maks. [MAX_QUERY_LENGTH] unit UTF-16). */
    data class Search(
        val query: String,
    ) : ImportInput
}

/** Batas panjang kueri judul (legacy `MAX_QUERY_LENGTH`). */
const val MAX_QUERY_LENGTH = 200

/** Jumlah huruf minimum sebelum judul dicari otomatis (legacy `LIVE_SEARCH_MIN_LENGTH`). */
const val LIVE_SEARCH_MIN_LENGTH = 3

private val SCHEME_START = Regex("^[a-z][a-z0-9+.-]*://", RegexOption.IGNORE_CASE)
private val SPOTIFY_URI_START = Regex("^spotify:", RegexOption.IGNORE_CASE)
private val SPOTIFY_HOST_START = Regex("^(www\\.)?open\\.spotify\\.com/", RegexOption.IGNORE_CASE)
private val OTHER_HOST_START =
    Regex("^((www|m|music|embed|geo|classical)\\.)?(music\\.apple\\.com|youtube\\.com|music\\.youtube\\.com)/|^youtu\\.be/", RegexOption.IGNORE_CASE)

/**
 * Padanan `classifyImportInput`: tautan = diawali skema (`https://`), `spotify:`, atau `open.spotify.com/`
 * (boleh `www.`); selain itu judul. Spasi dipangkas dengan `trim()` JS. `slice(0, 200)` JS dan `take(200)` Kotlin
 * sama-sama menghitung unit UTF-16 (pasangan pengganti bisa terpotong di kedua sisi).
 */
fun classifyImportInput(input: String): ImportInput {
    val value = input.trimJs()
    if (value.isEmpty()) return ImportInput.Empty
    if (SCHEME_START.containsMatchIn(value) || SPOTIFY_URI_START.containsMatchIn(value) ||
        SPOTIFY_HOST_START.containsMatchIn(value) || OTHER_HOST_START.containsMatchIn(value)
    ) {
        val trackUrl = extractSpotifyTrackLink(value)
        return if (trackUrl != null) ImportInput.Track(trackUrl) else ImportInput.Playlist
    }
    return ImportInput.Search(value.take(MAX_QUERY_LENGTH))
}

/** Jenis untuk reducer [reduceSearch]; [ImportInput.Empty] tidak punya jenis (tidak ada yang diminta). */
fun ImportInput.kindOrNull(): SearchInputKind? =
    when (this) {
        ImportInput.Empty -> null
        is ImportInput.Track -> SearchInputKind.Track
        ImportInput.Playlist -> SearchInputKind.Playlist
        is ImportInput.Search -> SearchInputKind.Search
    }

/**
 * Teks yang boleh dimuat otomatis (tanpa menekan tombol) untuk isi kolom saat ini, atau null (legacy
 * `getLiveLoadTarget`): judul minimal [LIVE_SEARCH_MIN_LENGTH] karakter; tautan lagu apa adanya (sudah dinormalkan);
 * tautan lain hanya bila sudah menjadi tautan playlist Spotify yang valid (setengah jadi tidak memunculkan galat).
 */
fun liveLoadTarget(input: String): String? =
    when (val parsed = classifyImportInput(input)) {
        is ImportInput.Search -> parsed.query.takeIf { it.length >= LIVE_SEARCH_MIN_LENGTH }
        is ImportInput.Track -> parsed.url
        ImportInput.Playlist ->
            if (validateSpotifyPlaylistUrl(input) is PlaylistUrlValidation.Valid || parseMusicLink(input) != null) input.trimJs() else null
        ImportInput.Empty -> null
    }
