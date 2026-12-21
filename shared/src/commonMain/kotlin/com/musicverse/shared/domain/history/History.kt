package com.musicverse.shared.domain.history

import com.musicverse.shared.core.text.trimJs
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.extractSpotifyTrackId

/** Maksimum entri "Baru diputar" (legacy `MAX_RECENT_PLAYS`). */
const val MAX_RECENT_PLAYS = 20

/** Maksimum entri log pemutaran lengkap (legacy `MAX_LOG`); yang lebih lama dibuang saat menulis. */
const val MAX_PLAY_LOG_ENTRIES = 1500

/**
 * Satu lagu di "Baru diputar" (legacy `RecentPlay`; kontrak `05` §3). Digabung per lagu ([recentKey]).
 * [playedAt] = epoch ms saat lagu mulai terdengar; 0 bila data lama tak punya waktu.
 * [playlistTitle] hanya ada bila [playlistId] ada.
 */
data class RecentPlay(
    val track: Track,
    val playedAt: Long,
    val playlistId: String?,
    val playlistTitle: String?,
)

/**
 * Satu pemutaran di log lengkap untuk halaman Riwayat dan statistik (legacy `PlayLogEntry`; tidak digabung per lagu).
 * [at] = epoch ms. [fromNativeJournal] = dicatat dari jurnal native saat JS beku/mati. Karena app Kotlin cuma
 * punya satu pemilik antrean (`05` §9), penulis baru kemungkinan tak memakainya, tetapi data legacy masih membawanya.
 */
data class PlayLogEntry(
    val track: Track,
    val at: Long,
    val fromNativeJournal: Boolean,
)

/**
 * Padanan `recentKey` (keputusan O2: salah satu dari empat definisi "lagu yang sama"): ID lagu Spotify dari URL
 * bila ada; cadangan `judul|artis`, masing-masing dipangkas (spasi JS) lalu huruf kecil. Tanpa URL = cadangan.
 */
fun recentKey(track: Track): String {
    val spotifyId = track.externalUrl?.let { extractSpotifyTrackId(it) }
    return spotifyId ?: "${track.title.trimJs().lowercase()}|${track.artistText.trimJs().lowercase()}"
}
