package com.musicverse.shared.home

import com.musicverse.shared.domain.catalog.Artist
import com.musicverse.shared.navigation.AppRoute

/** Yang terjadi saat kartu "Sering kamu dengar" diketuk (legacy `HomeSections`). */
sealed interface FavPlaylistAction {
    /** Playlist saya: buka halamannya (`/my/<id>`). */
    data class OpenMine(
        val id: String,
    ) : FavPlaylistAction

    /** Playlist Koleksi: muat lewat tautan di tab Cari (mode lagu). Pemuatnya milik 21.5. */
    data class LoadSaved(
        val url: String,
    ) : FavPlaylistAction

    data object None : FavPlaylistAction
}

/** `if (p.mineId) ... else if (p.savedUrl) ...` legacy: string kosong sama dengan tidak ada. */
fun FavPlaylist.action(): FavPlaylistAction =
    when {
        !mineId.isNullOrEmpty() -> FavPlaylistAction.OpenMine(mineId)
        !savedUrl.isNullOrEmpty() -> FavPlaylistAction.LoadSaved(savedUrl)
        else -> FavPlaylistAction.None
    }

/** Tujuan navigasi untuk [FavPlaylistAction.OpenMine]; aksi lain tidak langsung berpindah halaman. */
fun FavPlaylistAction.route(): AppRoute? =
    when (this) {
        is FavPlaylistAction.OpenMine -> AppRoute.MyPlaylist(id)
        is FavPlaylistAction.LoadSaved, FavPlaylistAction.None -> null
    }

/**
 * Membuka halaman artis dari Beranda (legacy `openArtistFromFeed` / `searchArtistFromFeed`): artis yang fotonya sudah
 * ketemu dibuka langsung; yang belum dicari dengan namanya. Tampilannya milik tab Cari (21.5), jadi pemanggil
 * menyusul dengan `navigate(AppRoute.Search())`.
 */
sealed interface ArtistOpen {
    data class Profile(
        val artist: Artist,
    ) : ArtistOpen

    data class ByName(
        val name: String,
    ) : ArtistOpen

    /** "Artis" yang ternyata podcast: buka halaman acaranya (mode Podcast di Cari), bukan profil artis. */
    data class Podcast(
        val name: String,
    ) : ArtistOpen
}

fun FavArtist.openTarget(): ArtistOpen =
    if (podcast) ArtistOpen.Podcast(name) else hit?.let { ArtistOpen.Profile(it) } ?: ArtistOpen.ByName(name)

/** Subjudul kartu playlist favorit dan teks artis teratas (legacy: `{plays} lagu didengar`, `{plays} lagu kamu putar`). */
fun favPlaylistSubtitle(plays: Int): String = "$plays ${if (plays == 1) "song" else "songs"} played"

fun topArtistCaption(plays: Int): String = if (plays > 0) "You played $plays ${if (plays == 1) "song" else "songs"}" else "Open profile"
