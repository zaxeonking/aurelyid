package com.musicverse.shared.search

import com.musicverse.shared.navigation.AppRoute
import com.musicverse.shared.navigation.SearchView

/** Isi di bawah kolom cari (legacy `SearchPage.tsx`, variabel `body`). */
sealed interface SearchBody {
    /** Mode Artis aktif: panel artis (daftar, lagu, album). */
    data object ArtistResults : SearchBody

    /** Mode Podcast aktif: daftar acara -> episode. */
    data object PodcastResults : SearchBody

    /** Mode Lagu dengan hasil yang DIBUKA pengguna (memuat, galat, atau berhasil dari permintaan baru). */
    data object TrackResults : SearchBody

    /** `?view=all`: semua lagu di perangkat. */
    data object AllSongs : SearchBody

    /** `?view=mood|genre|playlist|album&id=...`. */
    data class Detail(
        val view: SearchView,
        val id: String,
    ) : SearchBody

    /** Kosong: Kejutkan aku, pintasan perangkat, suasana, genre. */
    data object Browse : SearchBody
}

/**
 * Padanan percabangan `SearchPage`: hasil menang atas alamat; lalu `view=all`; lalu detail (butuh `id` tidak kosong);
 * selain itu jelajah. [trackResultsOpened] = `SearchState.opened` (`fresh && status != Idle`): playlist yang hanya
 * dipulihkan saat aplikasi dibuka (`fresh = false`) tidak menutup jelajah (komentar legacy `fresh`).
 *
 * `SearchView.All` dengan `id` tetap `AllSongs`; `Mood/Genre/Playlist/Album` tanpa `id` jatuh ke jelajah.
 */
fun searchBody(
    mode: SearchMode,
    trackResultsOpened: Boolean,
    route: AppRoute.Search,
): SearchBody {
    if (mode == SearchMode.Artist) return SearchBody.ArtistResults
    if (mode == SearchMode.Podcast) return SearchBody.PodcastResults
    if (trackResultsOpened) return SearchBody.TrackResults
    val view = route.view ?: return SearchBody.Browse
    if (view == SearchView.All) return SearchBody.AllSongs
    val id = route.id
    return if (id.isNullOrEmpty()) SearchBody.Browse else SearchBody.Detail(view, id)
}
