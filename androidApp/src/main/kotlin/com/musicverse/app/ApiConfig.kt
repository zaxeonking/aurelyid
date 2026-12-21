package com.musicverse.app

import com.musicverse.shared.data.remote.ApiEndpoints

/**
 * Menyambungkan konfigurasi build ke [ApiEndpoints] (D9-4 a). `BuildConfig.NEXA_BASE_URL` diisi dari properti
 * Gradle/variabel lingkungan/`local.properties` (lihat `androidApp/build.gradle.kts`); string kosong berarti
 * klien nexadev menjawab `MvError.Unsupported`. Satu-satunya tempat `BuildConfig` dibaca untuk jaringan.
 */
fun apiEndpointsFromBuildConfig(): ApiEndpoints =
    ApiEndpoints(
        nexaBaseUrl = BuildConfig.NEXA_BASE_URL,
        spotifyFetchPlaylistHash = BuildConfig.SPOTIFY_FETCH_PLAYLIST_HASH,
        spotifyQueryPlaylistHash = BuildConfig.SPOTIFY_QUERY_PLAYLIST_HASH,
        youtubeMusicApiKey = BuildConfig.YTM_API_KEY,
        youtubeMusicSuggestApiKey = BuildConfig.YTM_SUGGEST_API_KEY,
        kyzzBaseUrl = BuildConfig.KYZZ_BASE_URL,
    )
