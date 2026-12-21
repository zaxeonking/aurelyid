package com.musicverse.shared.library

import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.domain.playlist.UserPlaylist
import com.musicverse.shared.domain.playlist.isBuiltInPlaylistId
import com.musicverse.shared.domain.repository.UserPlaylistRepository
import com.musicverse.shared.domain.track.Track
import kotlinx.coroutines.flow.first

/**
 * Hasil menjadikan playlist Spotify sebagai playlist di "Playlist saya" (legacy `saveDownloadedPlaylist`, PAR-SRCH-07).
 * [existed] = playlist dengan `sourceId` yang sama sudah ada sebelum ini; [added] = lagu baru yang masuk.
 */
data class SourceSaveResult(
    val playlist: UserPlaylist,
    val added: Int,
    val existed: Boolean,
)

/**
 * Satu playlist Spotify = satu playlist di Playlist saya (dikenali lewat `sourceId`, atau NAMA yang sama): dibuat bila
 * belum ada (nama = [title]), lalu lagu yang belum ada ditambahkan (yang sudah ada dilewati repositori). Menekan lagi
 * hanya menambah lagu baru; playlist lain yang namanya sama menerima lagunya (digabung). Galat membuat/menambah dikembalikan apa adanya; playlist yang terlanjur dibuat tetap ada.
 */
suspend fun saveSourcePlaylist(
    mine: UserPlaylistRepository,
    sourceId: String,
    title: String,
    tracks: List<Track>,
): AppResult<SourceSaveResult> {
    val all = mine.playlists().first()
    // Satu sumber = satu playlist; bila belum ada tetapi sudah ada playlist BERNAMA SAMA (dari backup, akun lain, atau
    // dibuat sendiri), lagunya digabung ke playlist itu (yang sudah ada dilewati), tidak dibuat playlist kembar.
    val existing =
        all.firstOrNull { it.sourceId == sourceId }
            ?: all.firstOrNull { !isBuiltInPlaylistId(it.id) && playlistNameKey(it.name) == playlistNameKey(title) }
    val target =
        existing
            ?: when (val made = mine.create(title, sourceId)) {
                is Outcome.Ok -> made.value
                is Outcome.Err -> return Outcome.Err(made.error)
            }
    return when (val added = mine.addTracks(target.id, tracks)) {
        is Outcome.Ok -> Outcome.Ok(SourceSaveResult(target, added.value.added, existed = existing != null))
        is Outcome.Err -> Outcome.Err(added.error)
    }
}

/**
 * Pesan setelah [saveSourcePlaylist]: tombol "Tambah/Perbarui playlist" ([auto] = false) atau "Tambah otomatis"
 * ([auto] = true). Teksnya ada di `LibraryNoticeText`.
 */
fun sourceSaveNotice(
    result: SourceSaveResult,
    auto: Boolean = false,
    album: Boolean = false,
): LibraryNotice = LibraryNotice.PlaylistFromSource(result.playlist.name, result.added, result.existed, auto, album)
