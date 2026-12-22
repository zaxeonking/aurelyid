package id.my.aurely.app

import id.my.aurely.shared.data.remote.ApiEndpoints

fun apiEndpointsFromBuildConfig(): ApiEndpoints =
    ApiEndpoints(
        nexaBaseUrl = BuildConfig.NEXA_BASE_URL,
        spotifyFetchPlaylistHash = BuildConfig.SPOTIFY_FETCH_PLAYLIST_HASH,
        spotifyQueryPlaylistHash = BuildConfig.SPOTIFY_QUERY_PLAYLIST_HASH,
        youtubeMusicApiKey = BuildConfig.YTM_API_KEY,
        youtubeMusicSuggestApiKey = BuildConfig.YTM_SUGGEST_API_KEY,
        kyzzBaseUrl = BuildConfig.KYZZ_BASE_URL,
    )
