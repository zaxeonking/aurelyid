package com.musicverse.shared.domain.player

/** Pilihan crossfade (detik), `CROSSFADE_OPTIONS_S`. 0 = mati. */
val CROSSFADE_OPTIONS_S: List<Int> = listOf(0, 3, 5, 8, 12)

/** Crossfade bawaan bila data tersimpan tidak ada atau bernilai asing. */
const val DEFAULT_CROSSFADE_S: Int = 0

/**
 * Preferensi pemutar yang tersimpan di perangkat (`musicverse.player.prefs.v1`, `PlayerPrefs`).
 * Bawaan = nilai `loadPrefs` untuk data kosong/rusak: acak nyala, ulang mati, crossfade mati (0 dtk).
 */
data class PlayerPrefs(
    val shuffle: Boolean = true,
    val repeat: RepeatMode = RepeatMode.Off,
    val crossfadeSeconds: Int = DEFAULT_CROSSFADE_S,
)

/**
 * Padanan sanitasi di `setCrossfade` legacy: nilai yang bukan salah satu [CROSSFADE_OPTIONS_S] menjadi 0 (mati).
 * Catatan: BERBEDA dengan pembaca data tersimpan, yang memakai [DEFAULT_CROSSFADE_S] untuk nilai asing.
 */
fun sanitizeCrossfadeSeconds(seconds: Int): Int = if (seconds in CROSSFADE_OPTIONS_S) seconds else 0
