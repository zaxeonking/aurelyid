package com.musicverse.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import com.musicverse.app.R
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.library.TrackPlaylistIndex

/**
 * Indeks "lagu ini ada di playlist mana", dipasang sekali di `AppRoot` dari daftar Playlist saya. Dengan begini SETIAP
 * baris lagu (hasil Cari, artis, album, jelajah, Beranda, Pustaka, Riwayat, dll.) bisa menampilkan "Sudah ada di ..."
 * tanpa tiap layar mengenal repositori playlist. Bawaan kosong (pratinjau/galeri): tidak ada label.
 */
val LocalTrackPlaylists = compositionLocalOf { TrackPlaylistIndex.Empty }

/**
 * Indeks "tersimpan di mana pun di MusicVerse": Playlist saya + Koleksi + Lagu Disukai + Unduhan. Dipakai halaman sync
 * Spotify / YouTube Music (label di baris lagu akun); layar lain tetap memakai [LocalTrackPlaylists].
 */
val LocalTrackSavedAnywhere = compositionLocalOf { TrackPlaylistIndex.Empty }

/** Seperti [rememberTrackPlaylistLabel], tetapi dari [LocalTrackSavedAnywhere] (Lagu Disukai dan Unduhan ikut dihitung). */
@Composable
fun rememberSavedAnywhereLabel(track: Track): String? {
    val index = LocalTrackSavedAnywhere.current
    if (index.isEmpty) return null
    val label = remember(index, track.id, track.externalUrl) { index.labelOf(track) } ?: return null
    return if (label.more > 0) {
        stringResource(R.string.track_in_playlist_more, label.first, label.more)
    } else {
        stringResource(R.string.track_in_playlist, label.first)
    }
}

/** Teks "Sudah ada di <playlist>" untuk [track], atau null bila belum ada di playlist mana pun. */
@Composable
fun rememberTrackPlaylistLabel(track: Track): String? {
    val index = LocalTrackPlaylists.current
    if (index.isEmpty) return null
    val label = remember(index, track.id, track.externalUrl) { index.labelOf(track) } ?: return null
    return if (label.more > 0) {
        stringResource(R.string.track_in_playlist_more, label.first, label.more)
    } else {
        stringResource(R.string.track_in_playlist, label.first)
    }
}
