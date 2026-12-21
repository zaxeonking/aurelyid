package com.musicverse.shared.domain.playlist

import com.musicverse.shared.core.error.StorageError
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import com.musicverse.shared.domain.track.extractSpotifyTrackId
import com.musicverse.shared.domain.track.toStoredTrack

/** Satu lagu yang dilewati saat tambah banyak: [overLimit] true = playlist penuh (batas 1.000), false = sudah ada di playlist itu. */
data class BulkSkip(
    val track: Track,
    val overLimit: Boolean,
)

/**
 * Hasil tambah banyak lagu (legacy `BulkAddResult`): [skipped] = sudah ada di playlist itu atau melewati batas.
 * [items] = rincian per lagu yang dilewati beserta alasannya (kosong bila pembuat hasil tidak mencatatnya);
 * [overLimit] = berapa dari [skipped] yang karena playlist penuh, sisanya karena sudah ada.
 */
data class BulkAddResult(
    val added: Int,
    val skipped: Int,
    val items: List<BulkSkip> = emptyList(),
) {
    val overLimit: Int get() = items.count { it.overLimit }
}

enum class TransferMode { Copy, Move }

/** Hasil salin/pindah (legacy `TransferResult`). */
data class TransferResult(
    /** Lagu yang benar-benar ditambahkan ke playlist tujuan. */
    val added: Int,
    /** Lagu yang sudah ada di tujuan (tidak ditambah dua kali). */
    val duplicates: Int,
    /** Lagu yang tak muat karena tujuan penuh; tetap di playlist asal. */
    val kept: Int,
)

/** Kedua playlist sesudah [transferUserTracks] beserta ringkasannya. */
data class TransferOutcome(
    val from: UserPlaylist,
    val to: UserPlaylist,
    val result: TransferResult,
)

/**
 * Pengubah murni "Playlist saya": port `myPlaylistStorage.ts` (fungsi pengubah di bawah baris "Pengubah murni"),
 * dengan satu playlist sebagai masukan (bukan seluruh daftar). Tidak menyentuh penyimpanan; ID baru dari [newId]
 * (satu panggilan per lagu yang disalin, seperti `uid()` legacy). Galat memakai [StorageError] seperti `05` §6.
 */
private fun copyForPlaylist(
    track: Track,
    newId: () -> String,
): Track {
    // Episode podcast tetap berid `ytpod:<videoId>`: id itu satu-satunya petunjuk sumber audio/video-nya. Id acak membuat
    // episode di playlist tak ketemu sumbernya saat diputar/diunduh. Aman: playlist sudah membuang episode kembar
    // (identitas sama), jadi id ini tetap unik di dalam satu playlist.
    if (isPodcastEpisodeTrack(track)) return toStoredTrack(track)
    val spotifyId = track.externalUrl?.let { extractSpotifyTrackId(it) } ?: "track"
    return toStoredTrack(track).copy(id = TrackId("${newId()}-$spotifyId"))
}

fun renameUserPlaylist(
    playlist: UserPlaylist,
    rawName: String,
    now: Long,
): Outcome<UserPlaylist, StorageError> {
    if (isBuiltInPlaylistId(playlist.id)) return Outcome.Err(StorageError.Protected)
    val name = cleanPlaylistName(rawName) ?: return Outcome.Err(StorageError.Invalid)
    return Outcome.Ok(playlist.copy(name = name, updatedAt = now))
}

/** Tidak mengubah `updatedAt`. "Lagu Disukai" tidak bisa disematkan. */
fun pinUserPlaylist(
    playlist: UserPlaylist,
    pinned: Boolean,
): Outcome<UserPlaylist, StorageError> {
    if (isBuiltInPlaylistId(playlist.id)) return Outcome.Err(StorageError.Protected)
    return Outcome.Ok(playlist.copy(pinned = pinned))
}

/** Menambah salinan lagu di AKHIR. Lagu sama ([trackIdentity]) = `Duplicate`; penuh (1.000) = `Limit`. */
fun addTrackToUserPlaylist(
    playlist: UserPlaylist,
    track: Track,
    now: Long,
    newId: () -> String,
): Outcome<UserPlaylist, StorageError> {
    if (TrackDedupIndex(playlist.tracks).contains(track)) return Outcome.Err(StorageError.Duplicate)
    if (playlist.tracks.size >= MAX_USER_PLAYLIST_TRACKS) return Outcome.Err(StorageError.Limit)
    return Outcome.Ok(playlist.copy(tracks = playlist.tracks + copyForPlaylist(track, newId), updatedAt = now))
}

/** Tambah banyak: yang sudah ada atau melewati batas dilewati (bukan galat). Tanpa yang baru, playlist tak berubah. */
fun addTracksToUserPlaylist(
    playlist: UserPlaylist,
    tracks: List<Track>,
    now: Long,
    newId: () -> String,
): Pair<UserPlaylist, BulkAddResult> {
    val index = TrackDedupIndex(playlist.tracks)
    val next = ArrayList(playlist.tracks)
    var added = 0
    var skipped = 0
    val skippedItems = ArrayList<BulkSkip>()
    for (track in tracks) {
        val full = next.size >= MAX_USER_PLAYLIST_TRACKS
        if (full || !index.add(track)) {
            skipped++
            skippedItems += BulkSkip(track, overLimit = full)
            continue
        }
        next.add(copyForPlaylist(track, newId))
        added++
    }
    val result = BulkAddResult(added, skipped, skippedItems)
    return if (added == 0) playlist to result else playlist.copy(tracks = next, updatedAt = now) to result
}

/** Hapus banyak lagu (ID lagu di playlist). Tidak ada yang terhapus = `Missing`. Nilai = jumlah terhapus. */
fun removeTracksFromUserPlaylist(
    playlist: UserPlaylist,
    trackIds: Set<String>,
    now: Long,
): Outcome<Pair<UserPlaylist, Int>, StorageError> {
    val kept = playlist.tracks.filter { it.id.value !in trackIds }
    val removed = playlist.tracks.size - kept.size
    if (removed == 0) return Outcome.Err(StorageError.Missing)
    return Outcome.Ok(playlist.copy(tracks = kept, updatedAt = now) to removed)
}

/** Pindah lagu dari indeks [from] ke [to] (0-based). Indeks di luar rentang = `Invalid`; sama = tak berubah. */
fun moveTrackInUserPlaylist(
    playlist: UserPlaylist,
    from: Int,
    to: Int,
    now: Long,
): Outcome<UserPlaylist, StorageError> {
    val max = playlist.tracks.size - 1
    if (from < 0 || to < 0 || from > max || to > max) return Outcome.Err(StorageError.Invalid)
    if (from == to) return Outcome.Ok(playlist)
    val tracks = playlist.tracks.toMutableList()
    tracks.add(to, tracks.removeAt(from))
    return Outcome.Ok(playlist.copy(tracks = tracks, updatedAt = now))
}

/**
 * Suka/batal suka di playlist "Lagu Disukai" ([liked]). Sudah ada ([trackIdentity]) = dihapus; belum = salinan
 * ditaruh di PALING ATAS (legacy: "seperti Spotify"), `Limit` bila sudah 1.000. `updatedAt` = [now] di kedua arah.
 * Nilai = `true` bila sekarang disukai.
 */
fun toggleLikeInUserPlaylist(
    liked: UserPlaylist,
    track: Track,
    now: Long,
    newId: () -> String,
): Outcome<Pair<UserPlaylist, Boolean>, StorageError> {
    val probe = TrackDedupIndex(listOf(track))
    val exists = liked.tracks.any { probe.contains(it) }
    if (!exists && liked.tracks.size >= MAX_USER_PLAYLIST_TRACKS) return Outcome.Err(StorageError.Limit)
    val tracks =
        if (exists) {
            // Batal suka membuang SEMUA salinan lagu yang sama (juga versi layanan lain), bukan hanya satu.
            liked.tracks.filter { !probe.contains(it) }
        } else {
            listOf(copyForPlaylist(track, newId)) + liked.tracks
        }
    return Outcome.Ok(liked.copy(tracks = tracks, updatedAt = now) to !exists)
}

/**
 * Salin/pindah lagu antar playlist dalam SATU perubahan. [trackIds] = ID lagu di playlist asal; null = semua.
 * Sama persis dengan `transferTracks` legacy: lagu yang sudah ada di tujuan dihitung duplikat (pada Move ikut
 * dihapus dari asal); lagu yang tak muat tetap di asal; tujuan hanya berubah bila `added > 0`.
 */
fun transferUserTracks(
    from: UserPlaylist,
    to: UserPlaylist,
    trackIds: Set<String>?,
    mode: TransferMode,
    now: Long,
    newId: () -> String,
): Outcome<TransferOutcome, StorageError> {
    if (from.id == to.id) return Outcome.Err(StorageError.Invalid)
    val wanted = if (trackIds == null) from.tracks else from.tracks.filter { it.id.value in trackIds }
    if (wanted.isEmpty()) return Outcome.Err(StorageError.Missing)

    val known = TrackDedupIndex(to.tracks)
    val nextTo = ArrayList(to.tracks)
    val leaving = HashSet<String>()
    var added = 0
    var duplicates = 0
    var kept = 0
    for (track in wanted) {
        if (known.contains(track)) {
            duplicates++
            leaving.add(track.id.value)
        } else if (nextTo.size >= MAX_USER_PLAYLIST_TRACKS) {
            kept++
        } else {
            known.add(track)
            nextTo.add(copyForPlaylist(track, newId))
            added++
            leaving.add(track.id.value)
        }
    }

    val newTo = if (added > 0) to.copy(tracks = nextTo, updatedAt = now) else to
    val newFrom =
        if (mode == TransferMode.Move && leaving.isNotEmpty()) {
            from.copy(tracks = from.tracks.filter { it.id.value !in leaving }, updatedAt = now)
        } else {
            from
        }
    return Outcome.Ok(TransferOutcome(newFrom, newTo, TransferResult(added, duplicates, kept)))
}
