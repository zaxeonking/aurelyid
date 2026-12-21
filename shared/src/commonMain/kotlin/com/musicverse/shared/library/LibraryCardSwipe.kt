package com.musicverse.shared.library

import com.musicverse.shared.core.error.StorageHealth

/**
 * Geser dan ketuk pada kartu playlist di Pustaka (legacy `PlaylistsSection`: `useSwipeSelect` + `toggleSelected`).
 * Mode pilih playlist TIDAK punya tombol "Pilih": geser kanan atau kiri pada kartu memulainya dan memilih kartu itu
 * (atau membatalkan pilihan bila sudah terpilih). Pilihan terakhir dibatalkan = mode ditutup (beda dari mode pilih
 * lagu, [SelectionState.toggle], yang tetap menyala). [locked] = Lagu Disukai (bawaan): tidak bisa dipilih, tidak berbuat apa-apa.
 */
fun <K> SelectionState<K>.swipeSelect(
    key: K,
    locked: Boolean,
): SelectionState<K> {
    if (locked) return this
    val next = enter().toggle(key)
    return if (next.count == 0) next.exit() else next
}

/** Ketuk kartu saat mode pilih menyala = sama dengan geser; di luar mode pilih tidak berbuat apa-apa (ketukan = buka). */
fun <K> SelectionState<K>.tapSelect(
    key: K,
    locked: Boolean,
): SelectionState<K> = if (active) swipeSelect(key, locked) else this

/** Petunjuk geser pada kartu (legacy `getHint` di `PlaylistsSection`): bawaan = diblokir, terpilih = Batal, selain itu Pilih. */
fun playlistSwipeHint(
    selecting: Boolean,
    selected: Boolean,
    locked: Boolean,
): SwipeHint =
    when {
        locked -> SwipeHint.Builtin
        selecting && selected -> SwipeHint.Unselect
        else -> SwipeHint.Select
    }

/** Gabungan kondisi penyimpanan (legacy `mergeHealth`): Unavailable mengalahkan Recovered, yang mengalahkan Ok. */
fun mergeStorageHealth(
    a: StorageHealth,
    b: StorageHealth,
): StorageHealth =
    when {
        a == StorageHealth.Unavailable || b == StorageHealth.Unavailable -> StorageHealth.Unavailable
        a == StorageHealth.Recovered || b == StorageHealth.Recovered -> StorageHealth.Recovered
        else -> StorageHealth.Ok
    }
