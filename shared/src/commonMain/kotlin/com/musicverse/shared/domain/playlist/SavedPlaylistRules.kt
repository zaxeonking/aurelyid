package com.musicverse.shared.domain.playlist

import com.musicverse.shared.core.text.trimJs
import com.musicverse.shared.domain.track.PlaylistUrlValidation
import com.musicverse.shared.domain.track.isValidStoredTrack
import com.musicverse.shared.domain.track.toStoredTrack
import com.musicverse.shared.domain.track.parseMusicLink
import com.musicverse.shared.domain.track.validateSpotifyPlaylistUrl

/**
 * Aturan `upsertSavedPlaylist` + `parseSavedPlaylist` (`libraryStorage.ts`) untuk playlist yang MAU disimpan:
 * id tidak kosong; judul tidak kosong setelah `trim`; URL harus tautan playlist Spotify yang valid dan id-nya sama
 * dengan [RemotePlaylist.id] (URL disimpan dalam bentuk ternormalisasi); lagu rusak dan ID lagu ganda dibuang diam-diam
 * (yang pertama dipertahankan); `author` kosong menjadi null. Hasil pencarian ([PlaylistKind.SearchResult]) ditolak.
 * Mengembalikan null bila tidak boleh disimpan.
 */
fun normalizeForCollection(playlist: RemotePlaylist): RemotePlaylist? {
    if (playlist.kind != PlaylistKind.Remote || playlist.id.isEmpty()) return null
    val title = playlist.title.trimJs()
    if (title.isEmpty()) return null
    val spotify = validateSpotifyPlaylistUrl(playlist.url) as? PlaylistUrlValidation.Valid
    val normalizedUrl =
        if (spotify != null && spotify.playlistId == playlist.id) {
            spotify.normalizedUrl
        } else {
            // Apple Music / YouTube Music: id = kunci tautan.
            parseMusicLink(playlist.url)?.takeIf { it.key == playlist.id }?.normalizedUrl ?: return null
        }

    val seen = HashSet<String>()
    val tracks = playlist.tracks.filter { isValidStoredTrack(it) && seen.add(it.id.value) }.map { toStoredTrack(it) }
    return playlist.copy(
        url = normalizedUrl,
        title = title,
        coverUrl = playlist.coverUrl?.takeIf { it.isNotBlank() },
        author = playlist.author?.takeIf { it.isNotEmpty() },
        tracks = tracks,
        related = emptyList(),
    )
}
