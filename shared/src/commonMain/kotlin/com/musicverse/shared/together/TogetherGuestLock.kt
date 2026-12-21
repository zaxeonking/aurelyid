package com.musicverse.shared.together

import com.musicverse.shared.domain.player.PlayerEvent
import com.musicverse.shared.domain.player.UserAction

/**
 * Tamu di room tidak boleh mengatur pemutarnya: jeda/lanjut, berikutnya/sebelumnya, geser (seek), pindah lagu dari
 * antrean, acak, dan ulang. Hanya host yang menentukan apa yang didengar. Fungsi ini dipakai `PlaybackHost.dispatch`
 * untuk membuang aksi pengguna tersebut; perintah dari room sendiri dan aksi sistem lewat jalur terpisah (tidak dikunci).
 *
 * Sengaja TIDAK dikunci: `Stop` (menutup pemutar = keluar dari room), `Retry`, `PlayQueue` (memutar lagu lain dari
 * Cari/Pustaka; tamu lalu \"Tidak sinkron\" dan bisa menyusul lagi), pengaturan lokal (crossfade, timer tidur).
 */
fun isGuestLockedAction(event: PlayerEvent): Boolean =
    when (event) {
        UserAction.Pause,
        UserAction.Resume,
        UserAction.TogglePlayPause,
        UserAction.Next,
        UserAction.Previous,
        UserAction.ToggleShuffle,
        UserAction.CycleRepeat,
        is UserAction.Seek,
        is UserAction.PlayQueueItem,
        -> true
        else -> false
    }

/** True bila status ini berarti kita TAMU di sebuah room (termasuk saat menyambung ulang): kontrol pemutar dikunci. */
fun TogetherStatus.locksGuestControls(): Boolean =
    when (this) {
        is TogetherStatus.InRoom -> role == TogetherRole.Guest
        is TogetherStatus.Reconnecting -> role == TogetherRole.Guest
        else -> false
    }
