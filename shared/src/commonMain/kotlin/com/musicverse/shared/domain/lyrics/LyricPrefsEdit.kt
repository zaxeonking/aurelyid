package com.musicverse.shared.domain.lyrics

/**
 * Ubahan murni atas [LyricProviderPrefs] untuk layar Pengaturan > Pemutaran > Lirik (padanan `move`/`toggle`/`isDefault`
 * di `LyricProviderSettings.tsx` legacy). Tidak menyimpan apa pun.
 */
object LyricPrefsEdit {
    val Default = LyricProviderPrefs()

    /** Bawaan APLIKASI: sama dengan [Default] tetapi mode "cari di semua sumber dulu" menyala (dipakai tombol Reset). */
    val AppDefault = LyricProviderPrefs(bestMatch = true)

    /** Geser provider di [index] sebanyak [delta] (-1 naik, +1 turun); di luar batas = tidak berubah. */
    fun move(
        prefs: LyricProviderPrefs,
        index: Int,
        delta: Int,
    ): LyricProviderPrefs {
        val to = index + delta
        if (index !in prefs.order.indices || to !in prefs.order.indices) return prefs
        val order = prefs.order.toMutableList()
        val item = order.removeAt(index)
        order.add(to, item)
        return prefs.copy(order = order)
    }

    /** Nyalakan/matikan satu provider. */
    fun toggle(
        prefs: LyricProviderPrefs,
        id: WordProviderId,
    ): LyricProviderPrefs =
        prefs.copy(disabled = if (id in prefs.disabled) prefs.disabled - id else prefs.disabled + id)

    fun isDefault(prefs: LyricProviderPrefs): Boolean =
        prefs.priority == Default.priority &&
            prefs.wordSync == Default.wordSync &&
            prefs.disabled.isEmpty() &&
            prefs.order == Default.order &&
            prefs.bestMatch == Default.bestMatch &&
            prefs.wordFirst == Default.wordFirst &&
            prefs.sourceOrder == Default.sourceOrder &&
            prefs.legacyDisabled.isEmpty()

    /** Seperti [isDefault] tetapi terhadap [AppDefault]: dipakai layar untuk menampilkan tombol Reset. */
    fun isAppDefault(prefs: LyricProviderPrefs): Boolean = isDefault(prefs.copy(bestMatch = Default.bestMatch)) && prefs.bestMatch

    fun setBestMatch(
        prefs: LyricProviderPrefs,
        on: Boolean,
    ): LyricProviderPrefs = prefs.copy(bestMatch = on)

    fun setWordFirst(
        prefs: LyricProviderPrefs,
        on: Boolean,
    ): LyricProviderPrefs = prefs.copy(wordFirst = on)

    /**
     * Geser sumber di [index] pada daftar prioritas SEMUA sumber ([LyricProviderPrefs.sourceOrder]) sebanyak [delta];
     * di luar batas = tidak berubah. Urutan provider kata lama ([LyricProviderPrefs.order]) ikut disamakan supaya mode
     * lama memakai urutan yang sama.
     */
    fun moveSource(
        prefs: LyricProviderPrefs,
        index: Int,
        delta: Int,
    ): LyricProviderPrefs {
        val list = LyricSourceOrder.normalize(prefs.sourceOrder)
        val to = index + delta
        if (index !in list.indices || to !in list.indices) return prefs
        val next = list.toMutableList()
        val item = next.removeAt(index)
        next.add(to, item)
        return prefs.copy(sourceOrder = next, order = next.mapNotNull { LyricSourceOrder.wordProviderOf(it) })
    }

    /** Nyalakan/matikan satu sumber (provider kata lewat [LyricProviderPrefs.disabled], sumber per baris lewat `legacyDisabled`). */
    fun toggleSource(
        prefs: LyricProviderPrefs,
        origin: LyricOrigin,
    ): LyricProviderPrefs {
        val word = LyricSourceOrder.wordProviderOf(origin)
        if (word != null) return toggle(prefs, word)
        return prefs.copy(
            legacyDisabled = if (origin in prefs.legacyDisabled) prefs.legacyDisabled - origin else prefs.legacyDisabled + origin,
        )
    }

    /** Sumber ini dimatikan (satu per satu, atau provider kata saat saklar "Lirik per kata" mati)? */
    fun isSourceOff(
        prefs: LyricProviderPrefs,
        origin: LyricOrigin,
    ): Boolean = origin !in prefs.activeSources()

    /** Nomor prioritas (1, 2, ...) di antara sumber yang menyala; null bila sumber ini mati. */
    fun sourceRank(
        prefs: LyricProviderPrefs,
        origin: LyricOrigin,
    ): Int? = prefs.activeSources().indexOf(origin).takeIf { it >= 0 }?.plus(1)

    /** Urutan percobaan (1, 2, ...) di antara provider yang masih menyala; null bila provider ini dimatikan. */
    fun attemptNumber(
        prefs: LyricProviderPrefs,
        id: WordProviderId,
    ): Int? {
        if (id in prefs.disabled) return null
        return prefs.order.filter { it !in prefs.disabled }.indexOf(id).takeIf { it >= 0 }?.plus(1)
    }
}
