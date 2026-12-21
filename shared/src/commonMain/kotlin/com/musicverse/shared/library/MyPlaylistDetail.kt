package com.musicverse.shared.library

import com.musicverse.shared.domain.playlist.UserPlaylist
import com.musicverse.shared.domain.playlist.isBuiltInPlaylistId
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.search.isSameSong
import com.musicverse.shared.search.songRef

/** Satu baris lagu di detail "Playlist saya" dengan keadaan tombol naik/turun (PAR-MYPL-08). */
data class TrackRowState(
    val index: Int,
    val track: Track,
    /** Redup di baris pertama (screenshot #25). */
    val canMoveUp: Boolean,
    /** Redup di baris terakhir. */
    val canMoveDown: Boolean,
)

/** Kepala halaman: label, tombol yang boleh tampil. "Lagu Disukai" tak bisa diganti nama/disematkan/dihapus. */
data class MyPlaylistHeader(
    val name: String,
    val trackCount: Int,
    /** `true` = label "Playlist bawaan"; `false` = "Playlist saya" (screenshot #25). */
    val builtIn: Boolean,
    val pinned: Boolean,
    val canRename: Boolean,
    val canPin: Boolean,
    val canDelete: Boolean,
)

/** Percabangan isi `/my/<id>` (PAR-MYPL-11). */
sealed interface MyPlaylistBody {
    /** "Playlist tidak ditemukan" */
    data object NotFound : MyPlaylistBody

    /** "Playlist ini masih kosong" */
    data class Empty(
        val header: MyPlaylistHeader,
    ) : MyPlaylistBody

    data class Tracks(
        val header: MyPlaylistHeader,
        val rows: List<TrackRowState>,
    ) : MyPlaylistBody
}

fun myPlaylistHeader(playlist: UserPlaylist): MyPlaylistHeader {
    val builtIn = isBuiltInPlaylistId(playlist.id)
    return MyPlaylistHeader(
        name = playlist.name,
        trackCount = playlist.tracks.size,
        builtIn = builtIn,
        pinned = playlist.pinned && !builtIn,
        canRename = !builtIn,
        canPin = !builtIn,
        canDelete = !builtIn,
    )
}

fun trackRows(tracks: List<Track>): List<TrackRowState> =
    tracks.mapIndexed { i, t -> TrackRowState(i, t, canMoveUp = i > 0, canMoveDown = i < tracks.lastIndex) }

fun myPlaylistBody(
    id: String,
    playlists: List<UserPlaylist>,
): MyPlaylistBody {
    val playlist = playlists.firstOrNull { it.id == id } ?: return MyPlaylistBody.NotFound
    val header = myPlaylistHeader(playlist)
    return if (playlist.tracks.isEmpty()) MyPlaylistBody.Empty(header) else MyPlaylistBody.Tracks(header, trackRows(playlist.tracks))
}

/** Baris tombol utama di detail playlist (legacy `usePlaylistPlayback`): "Putar semua" / "Jeda" / "Lanjutkan". */
enum class PlayButtonKind { PlayAll, Pause, Resume }

/**
 * Tombol utama ikut keadaan pemutar: bila lagu aktif ada di daftar ini, memutar/memuat = "Jeda" (ketuk menjeda), dijeda =
 * "Lanjutkan" (ketuk melanjutkan, bukan dari awal). Daftar lain, pemutar berhenti/selesai/galat = "Putar semua".
 * [resumable] = ketuk memanggil play/pause, bukan memutar dari awal.
 */
data class PlayButtonState(
    val kind: PlayButtonKind,
    val resumable: Boolean,
)

fun playButtonState(
    tracks: List<Track>,
    current: Track?,
    status: com.musicverse.shared.domain.player.PlaybackStatus,
): PlayButtonState {
    val inThisList = current != null && tracks.any { isSameSong(it.songRef(), current.songRef()) }
    val activity = if (inThisList) com.musicverse.shared.home.rowActivityOf(status) else com.musicverse.shared.home.RowActivity.None
    val running = activity == com.musicverse.shared.home.RowActivity.Playing || activity == com.musicverse.shared.home.RowActivity.Loading
    val paused = activity == com.musicverse.shared.home.RowActivity.Paused
    return PlayButtonState(
        kind = if (running) PlayButtonKind.Pause else if (paused) PlayButtonKind.Resume else PlayButtonKind.PlayAll,
        resumable = running || paused,
    )
}
