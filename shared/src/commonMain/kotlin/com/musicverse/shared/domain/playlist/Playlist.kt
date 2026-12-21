package com.musicverse.shared.domain.playlist

import com.musicverse.shared.domain.track.Track

/** Asal daftar lagu (legacy: `source?: 'search'`). Bukan penyedia audio (`05` §3.6). */
enum class PlaylistKind {
    /** Playlist Spotify yang dimuat dari tautan. */
    Remote,

    /** Hasil pencarian judul: `url` berisi kata kunci, tidak masuk Koleksi. */
    SearchResult,
}

/** Playlist hasil muat dari tautan/pencarian (legacy `PlaylistDetail`; kontrak `05` §3.3). */
data class RemotePlaylist(
    val id: String,
    val url: String,
    val title: String,
    val coverUrl: String?,
    val author: String?,
    val tracks: List<Track>,
    val kind: PlaylistKind,
    /** Hanya hasil cari judul: lagu mirip di bawah hasil teratas. */
    val related: List<Track>,
)

/** Playlist di Koleksi. Tidak pernah memuat URL audio. [savedAt] = epoch ms; 0 bila data lama tak punya waktu. */
data class SavedPlaylist(
    val playlist: RemotePlaylist,
    val savedAt: Long,
)
