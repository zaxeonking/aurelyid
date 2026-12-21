package com.musicverse.shared.domain.download

import com.musicverse.shared.domain.track.LOCAL_KEY_PREFIX
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import com.musicverse.shared.domain.track.localUrlFor

/**
 * Judul bawaan lagu lokal tanpa judul (legacy menyimpannya di data, bukan di tampilan). Teks tampilan di model,
 * seperti M9; UI bisa menggantinya di Fase 19/21.
 */
const val DEFAULT_LOCAL_TITLE = "Untitled"

/**
 * Lagu lokal: audio yang sudah ada di perangkat KECUALI milik MusicVerse (kontrak `05` §3.8; legacy `LocalTrack`,
 * `native/localMusic.ts`). Hanya dibaca: tidak disalin, diubah, atau dihapus.
 *
 * [id] = id MediaStore, 1-18 angka ([com.musicverse.shared.domain.track.isValidLocalId]). [durationSeconds] =
 * `durationMs / 1000` dibulatkan ke bawah (satuan domain = detik, O3), null bila kurang dari 1 detik. Legacy
 * menyimpan milidetik, tetapi hanya memakainya untuk tampilan `formatTime(ms / 1000)` (lantai), jadi tidak ada
 * yang hilang. [bytes] dan [addedAt] (epoch ms) tak pernah negatif.
 */
data class LocalTrack(
    val id: String,
    val title: String,
    val artistText: String,
    val album: String,
    val durationSeconds: Int?,
    val bytes: Long,
    val addedAt: Long,
)

/**
 * Status pemindaian folder Lokal (legacy `LocalStatus`).
 * Idle belum pernah dipindai; Scanning sedang memindai (daftar lama tetap tampil); Ready daftar siap (kosong pun
 * Ready); Denied izin audio belum diberikan atau dicabut; Unsupported platform/versi tanpa fitur ini; Error gagal.
 */
enum class LocalScanStatus { Idle, Scanning, Ready, Denied, Unsupported, Error }

/** Keadaan folder Lokal (legacy `LocalState`); [scannedAt] = epoch ms pemindaian terakhir yang berhasil, 0 = belum. */
data class LocalMediaState(
    val status: LocalScanStatus,
    val tracks: List<LocalTrack>,
    val scannedAt: Long,
) {
    companion object {
        val Initial = LocalMediaState(LocalScanStatus.Idle, emptyList(), 0L)
    }
}

/** Padanan `toLocalPlaylistTrack`: id `lc-<id>`, URL `local:<id>`, tanpa sampul (sampul diambil terpisah). */
fun LocalTrack.toTrack(): Track =
    Track(
        id = TrackId("$LOCAL_KEY_PREFIX$id"),
        title = title,
        artistText = artistText,
        album = album,
        durationSeconds = durationSeconds,
        coverUrl = null,
        externalUrl = localUrlFor(id),
        isrc = null,
    )

/** Padanan `totalLocalBytes`. */
fun List<LocalTrack>.totalBytes(): Long = sumOf { it.bytes }

/**
 * Urutan daftar Lokal legacy: judul, lalu artis (keduanya dengan [text]), lalu `addedAt` naik; stabil.
 * Legacy memakai `Intl.Collator('id', { sensitivity: 'base', numeric: true })` (ICU). Pembanding teks itu SENGAJA
 * disuntikkan, bukan ditulis ulang di sini: perbandingan menurut locale adalah urusan platform (`05` §7, diuji di
 * Fase 22). Pembanding bawaan platform harus mengabaikan huruf besar/kecil dan aksen dan mengurutkan angka secara
 * numerik ("2" sebelum "10").
 */
fun sortLocalTracks(
    tracks: List<LocalTrack>,
    text: Comparator<String>,
): List<LocalTrack> =
    tracks.sortedWith(
        compareBy<LocalTrack, String>(text) { it.title }
            .thenBy(text) { it.artistText }
            .thenBy { it.addedAt },
    )
