package com.musicverse.shared.domain.audio

/**
 * Info lagu dari pencarian judul (`/api/spotifyplay`, legacy `requestPlayback`). SENGAJA tanpa URL audio: legacy
 * membuang `mp3_url` (cuplikan ~30 detik dari pihak ketiga) dan mengisi `audioUrl` dengan teks kosong; audio hanya
 * boleh berasal dari resolver plugin (`ResolvedAudio`).
 */
data class PlaybackMetadata(
    val title: String,
    val artistText: String,
    val album: String,
    /** Detik; null bila teks durasi kosong atau tidak valid. */
    val durationSeconds: Int?,
    val year: Int?,
    /** null bila kosong/spasi saja. */
    val coverUrl: String?,
    /** Tautan lagu Spotify dari server; null bila kosong. */
    val spotifyUrl: String?,
)
