package com.musicverse.shared.search

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.error.PlayerErrorCode
import com.musicverse.shared.data.remote.LINK_UNAVAILABLE
import com.musicverse.shared.data.remote.SPOTIFY_INVALID_LINK
import com.musicverse.shared.data.remote.SPOTIFY_INVALID_QUERY
import com.musicverse.shared.domain.track.PlaylistUrlInvalidReason

/** Kode galat tautan tidak valid (legacy: `invalid_url`). Pesannya milik pengguna, bukan "server bermasalah". */
const val SEARCH_INVALID_URL = "invalid_url"

/**
 * Pesan validasi tautan playlist (legacy `validateSpotifyPlaylistUrl`). Dipakai kolom cari (galat di bawah kolom,
 * PAR-SRCH) dan [SearchRunner]. Legacy punya dua pesan untuk `format` ("Gunakan tautan yang diawali https://" bila
 * skema bukan http/https) dan dua untuk `id` (tanpa ID vs ID salah); Kotlin menyatukan alasannya, jadi pesan PERTAMA
 * yang dipakai (selisih kecil, tidak mengubah arti).
 */
fun PlaylistUrlInvalidReason.userMessage(): String =
    when (this) {
        PlaylistUrlInvalidReason.Empty -> "Paste a Spotify, Apple Music or YouTube Music link first."
        PlaylistUrlInvalidReason.Format -> "Invalid link format. Example: https://open.spotify.com/playlist/…"
        PlaylistUrlInvalidReason.Host -> "The link must come from Spotify, Apple Music or YouTube Music."
        PlaylistUrlInvalidReason.NotPlaylist ->
            "This link is not a Spotify playlist or song. Albums and artists are not supported yet."
        PlaylistUrlInvalidReason.Id -> "Invalid playlist ID. Copy the link from Spotify again."
    }

/** Host Apple Music / YouTube Music benar, tetapi bentuk tautannya tidak bisa diimpor (mis. playlist pribadi, campuran). */
fun unsupportedLinkFailure(): SearchFailure =
    SearchFailure(
        code = SEARCH_INVALID_URL,
        message = "This Apple Music or YouTube Music link can't be imported. Use a public playlist, album, artist or song link.",
    )

fun invalidUrlFailure(reason: PlaylistUrlInvalidReason): SearchFailure =
    SearchFailure(code = SEARCH_INVALID_URL, message = reason.userMessage())

/**
 * `MvError` -> [SearchFailure] untuk pelari cari. Sama dengan [failureOf] kecuali galat yang di legacy menampilkan
 * pesan aslinya (bukan "Server sedang bermasalah"): tautan lagu tidak valid, kata kunci kosong, dan `no_audio`.
 * `Cancelled` tetap `null` (bukan galat).
 *
 * Galat yang BISA keluar dari `SpotifySourceApi` (diperiksa terhadap kodenya): `Network`, `BadResponse` (termasuk dua
 * galat masukan di atas), `Cancelled`, `Playback(NoAudio)` (`mp3_url` kosong), `Unexpected` (dari `guarded`), dan
 * `Unsupported`. `Unsupported` hanya lolos lewat `trackByLink` untuk tautan yang ID-nya tidak lolos
 * `extractSpotifyTrackId`: jalur itu langsung ke nexadev tanpa galat jalur langsung sebagai cadangan, sedangkan
 * `NEXA_BASE_URL` bawaan kosong. Bagi pengguna itu sama dengan server cadangan yang tak terjangkau, jadi dipetakan
 * ke kode `network` ("Server sedang bermasalah"), seperti legacy yang memanggil host bawaannya lalu gagal.
 * `Playback` selain `NoAudio`, `Storage`, dan `PermissionDenied` tidak pernah keluar dari jalur ini; tetap jatuh ke
 * [failureOf] (tak terduga) dan dikunci oleh tes agar perubahan di hulu terlihat.
 */
fun searchFailureOf(error: MvError): SearchFailure? =
    when {
        error is MvError.BadResponse && error.detail == SPOTIFY_INVALID_LINK ->
            SearchFailure(code = SEARCH_INVALID_URL, message = "Invalid Spotify song link.")
        error is MvError.BadResponse && error.detail == SPOTIFY_INVALID_QUERY ->
            SearchFailure(code = SPOTIFY_INVALID_QUERY, message = "The song title is empty, so audio cannot be searched.")
        // Legacy `no_audio` ("The server has no audio for this song.") menampilkan pesan aslinya.
        error is MvError.Playback && error.code == PlayerErrorCode.NoAudio ->
            SearchFailure(code = "no_audio", message = "The server has no audio for this song.")
        error is MvError.BadResponse && error.detail == LINK_UNAVAILABLE ->
            SearchFailure(
                code = LINK_UNAVAILABLE,
                message = "This link can't be opened. It may be private, removed, or unavailable in your region.",
            )
        error == MvError.Unsupported -> SearchFailure(code = "network")
        else -> failureOf(error)
    }
