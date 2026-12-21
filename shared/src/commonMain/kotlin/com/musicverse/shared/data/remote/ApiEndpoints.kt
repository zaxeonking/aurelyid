package com.musicverse.shared.data.remote

/**
 * Konfigurasi endpoint (keputusan D9-4 a, `docs/migration/09-networking.md`): host publik berdokumen menjadi
 * konstanta di kode; host CADANGAN pihak ketiga hanya lewat konfigurasi build supaya bisa diganti atau dimatikan
 * tanpa mengubah kode. Tidak ada kunci/token di sini (P4-R2: kunci tertanam legacy tidak disalin).
 *
 * @property nexaBaseUrl basis `api.nexadev.my.id` (legacy: `VITE_API_BASE_URL`, bawaan `https://api.nexadev.my.id`).
 *   `null` atau kosong = klien nexadev mengembalikan `MvError.Unsupported`. Bawaan sengaja `null`: legacy
 *   mengisinya langsung di kode; di sini pemilik menyuplainya dari konfigurasi build (belum disambungkan, 9.1).
 * @property spotifyFetchPlaylistHash hash persisted-query `fetchPlaylist` API partner Spotify (irisan 9.5). Legacy
 *   menanamnya di kode; D9-4 melarang menyalin hash tertanam, jadi pemilik menyuplainya dari konfigurasi build
 *   (`SPOTIFY_FETCH_PLAYLIST_HASH`, 64 heksadesimal). `null` = jalur partner dilewati (API resmi + embed tetap jalan).
 * @property spotifyQueryPlaylistHash sama untuk `queryPlaylist` lawas (`SPOTIFY_QUERY_PLAYLIST_HASH`).
 * @property youtubeMusicApiKey kunci `key=` untuk `youtubei/v1/search`, `next`, dan `browse` YouTube Music/YouTube
 *   (irisan 9.5c; `YTM_API_KEY`). Legacy menanamnya di kode; D9-4 melarang menyalinnya. `null` = pencarian dan lirik
 *   YouTube mengembalikan `MvError.Unsupported`. Pengambilan stream (`player`) TIDAK memakai kunci.
 * @property youtubeMusicSuggestApiKey kunci `music/get_search_suggestions` (`YTM_SUGGEST_API_KEY`; legacy memakai
 *   nilai yang BERBEDA dari kunci pencarian). `null` = saran YouTube Music dilewati (iTunes/MusicBrainz tetap jalan).
 * @property kyzzBaseUrl basis backend audio cadangan `app.kyzznekoo.my.id` (irisan 9.5d; `KYZZ_BASE_URL`, host pihak
 *   ketiga = konfigurasi build, D9-4). `null`/kosong = [KyzzApi] mengembalikan `MvError.Unsupported`.
 */
data class ApiEndpoints(
    val nexaBaseUrl: String? = null,
    val spotifyFetchPlaylistHash: String? = null,
    val spotifyQueryPlaylistHash: String? = null,
    val youtubeMusicApiKey: String? = null,
    val youtubeMusicSuggestApiKey: String? = null,
    val kyzzBaseUrl: String? = null,
) {
    /** Basis tanpa spasi dan tanpa garis miring penutup (legacy: `replace(/\/+$/, '')`); `null` bila kosong. */
    fun nexaBase(): String? = nexaBaseUrl?.trim()?.trimEnd('/')?.takeIf { it.isNotEmpty() }

    fun kyzzBase(): String? = kyzzBaseUrl?.trim()?.trimEnd('/')?.takeIf { it.isNotEmpty() }

    fun fetchPlaylistHash(): String? = spotifyFetchPlaylistHash?.trim()?.takeIf { it.isNotEmpty() }

    fun queryPlaylistHash(): String? = spotifyQueryPlaylistHash?.trim()?.takeIf { it.isNotEmpty() }

    fun youtubeMusicKey(): String? = youtubeMusicApiKey?.trim()?.takeIf { it.isNotEmpty() }

    fun youtubeSuggestKey(): String? = youtubeMusicSuggestApiKey?.trim()?.takeIf { it.isNotEmpty() }
}
