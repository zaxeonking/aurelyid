package com.musicverse.shared.home

import com.musicverse.shared.domain.history.RecentPlay
import com.musicverse.shared.domain.history.recentKey
import com.musicverse.shared.domain.track.Track

/** Maks. lagu "Terakhir diputar" yang jadi antrean (legacy `MAX`). */
const val RECENTLY_MAX = 15

/** Baris yang tampil di Beranda; sisanya ada di halaman Riwayat (legacy `SHOWN`). */
const val RECENTLY_SHOWN = 5

/**
 * Padanan `HomeRecently`: lagu terbaru dulu (urutan [recent] dipertahankan), satu per [recentKey] (kemunculan
 * pertama), maks. [RECENTLY_MAX]. Kosong = bagian tidak tampil.
 */
fun recentlyPlayed(recent: List<RecentPlay>): List<Track> {
    val seen = HashSet<String>()
    val out = ArrayList<Track>()
    for (entry in recent) {
        if (!seen.add(recentKey(entry.track))) continue
        out += entry.track
        if (out.size >= RECENTLY_MAX) break
    }
    return out
}

/** Kunci lagu yang sedang aktif untuk menyorot baris, atau null bila tidak ada lagu / pemutar diam. */
fun activeRowKey(
    current: Track?,
    playerIdle: Boolean,
): String? = if (current != null && !playerIdle) recentKey(current) else null
