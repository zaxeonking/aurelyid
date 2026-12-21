package com.musicverse.shared.library

import com.musicverse.shared.domain.playlist.LIKED_PODCASTS_ID
import com.musicverse.shared.domain.playlist.MAX_USER_PLAYLIST_TRACKS
import com.musicverse.shared.domain.playlist.TransferResult
import com.musicverse.shared.domain.playlist.UserPlaylist
import com.musicverse.shared.domain.playlist.isPodcastEpisodeTrack
import com.musicverse.shared.domain.playlist.trackIdentity
import com.musicverse.shared.domain.track.Track

/**
 * Logika murni sheet pilih-playlist (Fase 22.4; PAR-MYPL-12): "Tambah ke playlist", salin/pindah, pindahkan unduhan.
 * Tidak tahu tampilan. Aturan "lagu sama" = [trackIdentity] (O2). Teks petunjuk per baris ada di `strings.xml`.
 * Legacy (`AddToPlaylistSheet`, `TrackTransferSheet`, `PlaylistTransferPanel`, `MoveDownloadSheet`) belum dibaca:
 * pemblokiran baris di bawah adalah keputusan D22-9/D22-10 **[?]**.
 */
enum class PickerBlock {
    /** Baris bisa dipilih. */
    None,

    /** Semua lagu yang akan ditambahkan sudah ada di playlist itu (tambah = `Duplicate`). */
    AlreadyHas,

    /** Playlist sudah 1.000 lagu dan tidak ada lagu yang bisa menumpang. */
    Full,
}

/** Satu baris pilihan. [present] = jumlah lagu (berbeda) yang sudah ada di [playlist]; [wanted] = jumlah lagu berbeda yang diminta. */
data class PickerRow(
    val playlist: UserPlaylist,
    val present: Int,
    val wanted: Int,
    val block: PickerBlock,
) {
    val enabled: Boolean get() = block == PickerBlock.None
}

/** "Liked Podcasts" hanya ditawarkan bila SEMUA [tracks] episode podcast; untuk lagu biasa ia disembunyikan. */
private fun List<UserPlaylist>.offeredFor(tracks: List<Track>): List<UserPlaylist> {
    val onlyEpisodes = tracks.isNotEmpty() && tracks.all { isPodcastEpisodeTrack(it) }
    return if (onlyEpisodes) this else filter { it.id != LIKED_PODCASTS_ID }
}

private fun distinctIdentities(tracks: List<Track>): List<String> = tracks.map { trackIdentity(it) }.distinct()

private fun presentCount(
    playlist: UserPlaylist,
    identities: List<String>,
): Int {
    val known = playlist.tracks.mapTo(HashSet()) { trackIdentity(it) }
    return identities.count { it in known }
}

/**
 * Baris "Tambah ke playlist" untuk [tracks] (D22-9): urutan tampil sama dengan Pustaka (Lagu Disukai, sematan, sisanya).
 * [PickerBlock.AlreadyHas] bila semua lagu sudah ada; [PickerBlock.Full] bila penuh (dan masih ada yang belum ada).
 * Sebagian sudah ada tetap bisa dipilih (yang sudah ada dilewati, `BulkAddResult.skipped`). [tracks] kosong: tidak ada baris
 * `AlreadyHas`; pemanggil tidak membuka sheet tanpa lagu.
 */
fun addPickerRows(
    playlists: List<UserPlaylist>,
    tracks: List<Track>,
): List<PickerRow> {
    val identities = distinctIdentities(tracks)
    return arrangeUserPlaylists(playlists.offeredFor(tracks)).map { p ->
        val present = presentCount(p, identities)
        val block =
            when {
                identities.isNotEmpty() && present == identities.size -> PickerBlock.AlreadyHas
                p.tracks.size >= MAX_USER_PLAYLIST_TRACKS -> PickerBlock.Full
                else -> PickerBlock.None
            }
        PickerRow(p, present, identities.size, block)
    }
}

/**
 * Baris tujuan salin/pindah (D22-10): playlist asal [fromId] dibuang dari daftar. [PickerBlock.Full] hanya bila tujuan
 * penuh DAN tak ada satu pun lagu [wanted] yang sudah ada di sana (tidak ada yang bisa terjadi). Bila tujuan penuh tetapi
 * sebagian lagu sudah ada, tetap bisa dipilih: yang sudah ada dihitung duplikat (dan pada Pindah ikut keluar dari asal).
 */
fun transferPickerRows(
    playlists: List<UserPlaylist>,
    fromId: String,
    wanted: List<Track>,
): List<PickerRow> {
    val identities = distinctIdentities(wanted)
    return arrangeUserPlaylists(playlists.filter { it.id != fromId }.offeredFor(wanted)).map { p ->
        val present = presentCount(p, identities)
        val block = if (p.tracks.size >= MAX_USER_PLAYLIST_TRACKS && present == 0) PickerBlock.Full else PickerBlock.None
        PickerRow(p, present, identities.size, block)
    }
}

/** Lagu yang dimaksud salin/pindah: [trackIds] null = seluruh playlist; selain itu hanya yang ID-nya ada. */
fun transferWanted(
    from: UserPlaylist,
    trackIds: Set<String>?,
): List<Track> = if (trackIds == null) from.tracks else from.tracks.filter { it.id.value in trackIds }

/** Nada pesan salin/pindah (menentukan kalimat di UI). */
enum class TransferTone {
    /** Ada yang ditambahkan. */
    Done,

    /** Tidak ada yang ditambahkan karena tujuan penuh (lagu tetap di asal). */
    NoRoom,

    /** Tidak ada yang ditambahkan karena semuanya sudah ada di tujuan. */
    AllDuplicates,
}

fun transferTone(result: TransferResult): TransferTone =
    when {
        result.added > 0 -> TransferTone.Done
        result.kept > 0 -> TransferTone.NoRoom
        else -> TransferTone.AllDuplicates
    }
