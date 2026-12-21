package com.musicverse.shared.domain.track

import kotlin.jvm.JvmInline

/** Identitas lagu. Skema ID legacy dipertahankan persis (keputusan O1, `05` §7.1); bukan ID global. */
@JvmInline
value class TrackId(
    val value: String,
)

/**
 * Lagu (kontrak: docs/migration/05-domain-contracts.md §3.1).
 *
 * Sampul cadangan (`fallbackCover`) adalah urusan tampilan dan bukan bagian model ini.
 */
data class Track(
    val id: TrackId,
    val title: String,
    /** Legacy: satu string, artis dipisah koma. */
    val artistText: String,
    val album: String,
    /** Detik; null = tidak diketahui (keputusan O3). */
    val durationSeconds: Int?,
    /** null bila sumber memberi string kosong. */
    val coverUrl: String?,
    /** Tautan lagu Spotify, atau `local:<id>` untuk lagu lokal. */
    val externalUrl: String?,
    /** Hanya bila sumber menyediakan; jalur Spotify/Koleksi legacy tidak membawanya. */
    val isrc: String?,
)
