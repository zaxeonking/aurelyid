package com.musicverse.shared.domain.catalog

import com.musicverse.shared.domain.track.Track

/**
 * Artis hasil penelusuran luar (kontrak: docs/migration/05-domain-contracts.md §3.2; legacy `ArtistHit`).
 * ID = ID artis Deezer (teks). [pictureUrl] null bila kosong atau foto bawaan Deezer (siluet).
 */
data class Artist(
    val id: String,
    val name: String,
    val pictureUrl: String?,
    /** Jumlah penggemar; 0 = tidak diketahui (legacy). */
    val fans: Long,
)

/**
 * Album/single/EP (legacy `AlbumHit`). [derivedLocally] = disusun dari lagu yang sudah dimuat (cadangan bila daftar
 * album Deezer kosong/gagal); ID-nya `local:<kunci>`. [kind] adalah teks tampilan legacy ("Album", "Single", "EP",
 * "Kompilasi", jenis lain dengan huruf depan besar, atau "N lagu" untuk album lokal).
 */
data class Album(
    val id: String,
    val title: String,
    val coverUrl: String?,
    /** Empat karakter pertama `release_date`; null bila tidak diketahui. */
    val year: String?,
    val kind: String,
    val derivedLocally: Boolean,
)

/** Genre Deezer (legacy `GenreHit`). Bagian dari 05 §3.2 yang diperluas dengan [pictureUrl] (dipakai tab Cari). */
data class Genre(
    val id: String,
    val name: String,
    val pictureUrl: String?,
)

/**
 * Playlist kurasi/komunitas Deezer untuk Beranda (legacy `PlaylistHit`). [coverXlUrl] (+-1000 px) hanya untuk banner,
 * jangan dipakai di kartu (memori gambar). [description] terisi hanya dari detail playlist.
 */
data class PlaylistHit(
    val id: String,
    val title: String,
    val coverUrl: String?,
    val coverXlUrl: String?,
    /** 0 = tidak diketahui (legacy). */
    val trackCount: Int,
    /** Pembuat playlist (Deezer, editor, atau pengguna); null bila kosong. */
    val createdBy: String?,
    val description: String?,
)

/** Playlist lengkap: deskripsi + paling banyak 100 lagu pertama (legacy `fetchPlaylistDetail`). */
data class PlaylistHitWithTracks(
    val playlist: PlaylistHit,
    val tracks: List<Track>,
)

/** Album/single yang baru rilis, pilihan editor Deezer (legacy `NewAlbumHit`). */
data class NewAlbumHit(
    val id: String,
    val title: String,
    val artistName: String,
    val coverUrl: String?,
)

/**
 * Calon lagu radio beserta id Deezer-nya, untuk menilai kecocokan genre dan tempo (legacy `RadioCandidate`).
 * [deezerTrackId] dan [albumId] null bila Deezer tidak memberi id (atau 0).
 */
data class RadioCandidate(
    val track: Track,
    val deezerTrackId: String?,
    val albumId: String?,
)

/**
 * Baris hasil pencarian lagu Deezer MENTAH untuk dicocokkan pemanggil (legacy `DeezerMatchRow`/`findDeezerSeed`).
 * Pemilihan baris yang cocok (`findDeezerSeed`, `pickDeezerTrackId`) bukan di sini (D9-5: pencocokan = Fase 18).
 * Id bernilai null bila Deezer tidak memberi id atau 0 (legacy `if (row.id)`).
 */
data class TrackLookupRow(
    val deezerTrackId: String?,
    val title: String?,
    val artistName: String?,
    val artistId: String?,
    val albumId: String?,
    /** Detik apa adanya dari Deezer; null bila bukan angka. */
    val durationSeconds: Double?,
)
