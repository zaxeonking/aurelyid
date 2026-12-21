package com.musicverse.shared.search

import com.musicverse.shared.core.text.trimJs

/** Jeda pencarian live saat mengetik; disetel dekat pola responsif Mochy (120–180 ms). */
const val LIVE_SEARCH_DEBOUNCE_MS = 180L

/** Alias kompatibilitas untuk pemanggil lama. */
const val ARTIST_LIVE_DEBOUNCE_MS = LIVE_SEARCH_DEBOUNCE_MS

/** Huruf minimum sebelum artis dicari otomatis (legacy `text.length < 2`). */
const val ARTIST_LIVE_MIN_LENGTH = 2

/** Yang terjadi saat kolom cari dikirim (legacy `handleSubmit` di `PlaylistImportForm.tsx`). */
sealed interface SubmitPlan {
    /** Kolom kosong: tampilkan pesan validasi menurut [mode]. */
    data class Empty(
        val mode: SearchMode,
    ) : SubmitPlan

    /** Mode Artis + judul: cari daftar artis (tidak menyentuh hasil lagu yang tampil). */
    data class SearchArtist(
        val query: String,
    ) : SubmitPlan

    /** Mode Podcast + judul: cari acara podcast. */
    data class SearchPodcast(
        val query: String,
    ) : SubmitPlan

    /** Kirim ke pelari lagu/playlist; [switchToTrack] bila tautan ditempel saat mode Artis (legacy `onModeChange('track')`). */
    data class Load(
        val switchToTrack: Boolean,
    ) : SubmitPlan
}

fun planSubmit(
    text: String,
    mode: SearchMode,
): SubmitPlan =
    when (val parsed = classifyImportInput(text)) {
        ImportInput.Empty -> SubmitPlan.Empty(mode)
        is ImportInput.Search ->
            when (mode) {
                SearchMode.Artist -> SubmitPlan.SearchArtist(parsed.query)
                SearchMode.Podcast -> SubmitPlan.SearchPodcast(parsed.query)
                SearchMode.Track -> SubmitPlan.Load(switchToTrack = false)
            }
        is ImportInput.Track, ImportInput.Playlist -> SubmitPlan.Load(switchToTrack = mode != SearchMode.Track)
    }

/** Teks tombol kirim (legacy: `Muat playlist` / `Muat lagu` / `Cari artis` / `Cari lagu`; `Memuat…` milik tampilan). */
enum class SubmitLabel { LoadPlaylist, LoadTrack, SearchArtist, SearchPodcast, SearchTrack }

fun submitLabel(
    text: String,
    mode: SearchMode,
): SubmitLabel =
    when (classifyImportInput(text)) {
        ImportInput.Playlist -> SubmitLabel.LoadPlaylist
        is ImportInput.Track -> SubmitLabel.LoadTrack
        else ->
            when (mode) {
                SearchMode.Artist -> SubmitLabel.SearchArtist
                SearchMode.Podcast -> SubmitLabel.SearchPodcast
                SearchMode.Track -> SubmitLabel.SearchTrack
            }
    }

/**
 * Kata kunci artis yang harus dicari otomatis setelah jeda [LIVE_SEARCH_DEBOUNCE_MS], atau null. Hanya mode Artis,
 * hanya judul (bukan tautan), minimal [ARTIST_LIVE_MIN_LENGTH] huruf, dan bukan kata kunci yang sudah dicari
 * ([submitted]; kembali ke tab dengan artis terbuka tidak menimpanya).
 */
fun liveArtistQuery(
    text: String,
    mode: SearchMode,
    submitted: String,
): String? {
    if (mode != SearchMode.Artist) return null
    if (classifyImportInput(text) !is ImportInput.Search) return null
    val trimmed = text.trimJs()
    if (trimmed.length < ARTIST_LIVE_MIN_LENGTH || trimmed == submitted) return null
    return trimmed
}

/**
 * Kata kunci yang dicari otomatis saat mengetik untuk mode APA PUN (Lagu, Artis, Podcast), setelah jeda
 * [LIVE_SEARCH_DEBOUNCE_MS]: hanya judul (bukan tautan), minimal [ARTIST_LIVE_MIN_LENGTH] huruf, dan bukan kata kunci
 * yang sudah dicari ([submitted]). null = jangan cari.
 */
fun liveSearchQuery(
    text: String,
    submitted: String,
): String? {
    if (classifyImportInput(text) !is ImportInput.Search) return null
    val trimmed = text.trimJs()
    if (trimmed.length < ARTIST_LIVE_MIN_LENGTH || trimmed == submitted) return null
    return trimmed
}
