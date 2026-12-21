package com.musicverse.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import com.musicverse.shared.domain.track.Track

/**
 * Menu lagu umum (Putar sekarang/berikutnya, antrean, simpan ke playlist, radio, unduh) yang dibuka TAHAN LAMA pada baris
 * lagu di layar mana pun KECUALI detail "Playlist saya" (di sana tahan = mode pilih). Dipasang sekali di `AppRoot`;
 * `null` = tidak ada (pratinjau/galeri), jadi tahan lama tidak berbuat apa-apa.
 */
val LocalTrackMenu = staticCompositionLocalOf<((Track) -> Unit)?> { null }

/** Pembuka menu untuk [track] bila ada pemasangnya, atau `null` supaya baris tahu tidak perlu menangkap tahan lama. */
@Composable
fun rememberTrackLongPress(track: Track): (() -> Unit)? {
    val open = LocalTrackMenu.current ?: return null
    return { open(track) }
}
