package com.musicverse.shared.library

/**
 * Mode multi-pilih (PAR-LIB-06), tidak tahu tampilan. [active] = mode pilih menyala (tombol "Batal"); mode tetap menyala
 * walau pilihan jadi kosong sampai [exit]. Urutan [selected] = urutan dipilih. Berlaku untuk playlist (kunci = id) dan
 * lagu (kunci = id lagu di playlist).
 */
data class SelectionState<K>(
    val active: Boolean = false,
    val selected: Set<K> = emptySet(),
) {
    val count: Int get() = selected.size

    fun isSelected(key: K): Boolean = key in selected

    /** Tombol "Pilih" (tanpa memilih apa pun). */
    fun enter(): SelectionState<K> = if (active) this else copy(active = true)

    /** Tombol "Batal": keluar dan kosongkan. */
    fun exit(): SelectionState<K> = SelectionState()

    /** Tahan lama pada [key]: masuk mode dan pilih [key] (bila sudah mode, hanya memilih; tidak membatalkan). */
    fun longPress(key: K): SelectionState<K> = SelectionState(true, selected + key)

    /** Ketuk saat mode menyala membalik pilihan; di luar mode tidak berbuat apa-apa (ketukan = buka/putar). */
    fun toggle(key: K): SelectionState<K> =
        when {
            !active -> this
            key in selected -> copy(selected = selected - key)
            else -> copy(selected = selected + key)
        }

    /**
     * Geser pada baris saat mode pilih menyala: KEDUA arah membalik pilihan (legacy `useTrackSwipe`, `selecting`). Di luar
     * mode pilih geser bukan urusan pilihan (kanan = antrean, kiri = suka; lihat [swipeActionFor]), jadi tidak berbuat apa-apa.
     */
    fun swipeToggle(key: K): SelectionState<K> = toggle(key)

    fun selectAll(keys: Collection<K>): SelectionState<K> = SelectionState(true, LinkedHashSet(keys))

    /** Buang kunci yang sudah tidak ada (daftar berubah di bawah mode pilih). Mode tetap. */
    fun retain(existing: Collection<K>): SelectionState<K> {
        val keep = existing.toSet()
        val next = selected.filterTo(LinkedHashSet()) { it in keep }
        return if (next.size == selected.size) this else copy(selected = next)
    }
}
