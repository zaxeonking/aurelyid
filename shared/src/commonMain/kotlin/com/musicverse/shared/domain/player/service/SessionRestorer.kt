package com.musicverse.shared.domain.player.service

import com.musicverse.shared.domain.player.PlayerEvent
import com.musicverse.shared.domain.player.UserAction
import com.musicverse.shared.domain.repository.PlayerSessionRepository

/**
 * Pemulihan sesi setelah proses mati / aplikasi dibuka lagi (Fase 12, irisan 12.6): baca antrean + posisi +
 * preferensi dari [sessions] lalu kirim [UserAction.RestoreSession] (mesin memulihkannya sebagai `Paused` TANPA
 * memuat audio dan hanya bila masih `Idle`; Play kemudian meminta tautan baru). Mengembalikan true bila dikirim.
 *
 * Tidak ada sesi (kosong/rusak/tidak konsisten, `load()` = null) = tidak ada yang dikirim. Tidak memakai
 * `savedPositionAt` (di legacy hanya untuk memilih antara posisi JS dan catatan native; native sudah dibuang).
 */
suspend fun restoreSavedSession(
    sessions: PlayerSessionRepository,
    dispatch: (PlayerEvent) -> Unit,
): Boolean {
    val session = sessions.load() ?: return false
    dispatch(UserAction.RestoreSession(session, sessions.prefs()))
    return true
}
