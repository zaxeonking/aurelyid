package com.musicverse.shared.sync.remote

/**
 * Jenis isi pustaka Spotify selain playlist biasa. Hanya dipakai sebagai AWALAN pada [com.musicverse.shared.sync.RemotePlaylistRef.id]
 * ("album:<id>", "artist:<id>", "show:<id>") supaya satu `playlistTracks(id)` tahu harus membuka apa. Playlist biasa
 * tidak berawalan (dan "liked" tetap [LIKED_ID]). Jangan diubah: id ini tersimpan sebagai tanda "sudah dibuka/ditambah".
 */
internal enum class SpotifyKind(
    val prefix: String,
) {
    Album("album:"),
    Artist("artist:"),
    Show("show:"),
}

internal fun spotifyKindOf(id: String): SpotifyKind? = SpotifyKind.entries.firstOrNull { id.startsWith(it.prefix) }

/** ID Spotify asli tanpa awalan jenis. */
internal fun spotifyRawId(id: String): String = spotifyKindOf(id)?.let { id.removePrefix(it.prefix) } ?: id

/** True bila [id] playlist Spotify biasa (bukan album/artis/podcast). "liked" dihitung playlist biasa. */
fun isSpotifyPlaylistId(id: String): Boolean = spotifyKindOf(id) == null

/** True bila [id] artis Spotify (isinya semua lagu artis dari diskografinya, bukan koleksi milik pengguna). */
fun isSpotifyArtistId(id: String): Boolean = spotifyKindOf(id) == SpotifyKind.Artist
