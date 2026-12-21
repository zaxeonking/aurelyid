package com.musicverse.shared.domain.track

import com.musicverse.shared.core.text.trimJs

/**
 * Padanan `toStoredTrack` legacy: lagu yang disimpan (Koleksi, Baru diputar, Playlist saya) hanya membawa daftar
 * field `PlaylistTrack` (id, judul, artis, album, durasi, sampul, url). Di model ini yang terbuang adalah [Track.isrc];
 * URL audio sementara tidak pernah ada di [Track].
 */
fun toStoredTrack(track: Track): Track = track.copy(isrc = null)

/** Padanan `parseStoredTrack` untuk [Track] yang sudah bertipe: id, judul, dan url wajib terisi (setelah `trim`). */
fun isValidStoredTrack(track: Track): Boolean =
    track.id.value.isNotEmpty() &&
        track.title.trimJs().isNotEmpty() &&
        !track.externalUrl.isNullOrBlank() &&
        track.externalUrl.trimJs().isNotEmpty()
