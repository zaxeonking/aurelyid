package com.musicverse.shared.sync

import com.musicverse.shared.domain.track.Track

/**
 * Hasil rencana sinkron satu playlist (murni, tanpa I/O).
 * [nextBase] = identitas lagu ([TrackMatcher.ids]) yang disimpan sebagai "dasar" untuk sinkron berikutnya.
 */
data class PlaylistSyncPlan(
    val addToLocal: List<RemoteTrack>,
    val addToRemote: List<Track>,
    val nextBase: Set<String>,
    /**
     * Lagu yang SENGAJA tidak dipindahkan beserta alasannya (dihapus sebelumnya, kembar dalam daftar, tanpa judul).
     * Lagu yang sudah ada di kedua sisi BUKAN lewatan: itu hanya "sudah sama", jadi tidak dicatat.
     */
    val skipped: List<SkippedTrack> = emptyList(),
)

/**
 * Gabungan tiga arah yang HANYA MENAMBAH:
 * - lagu remote yang belum ada di lokal -> [PlaylistSyncPlan.addToLocal];
 * - lagu lokal yang belum ada di remote -> [PlaylistSyncPlan.addToRemote];
 * - lagu yang ada di [base] tetapi hilang di satu sisi dianggap SENGAJA dihapus di sisi itu: tidak dihidupkan
 *   kembali, dan penghapusan TIDAK diteruskan ke sisi lain (aman terhadap salah cocok / playlist kosong sesaat).
 *
 * Arah [SyncDirection.PullOnly] / [SyncDirection.PushOnly] hanya mengisi satu sisi dan hanya mencatat identitas
 * sisi yang ikut disinkronkan, supaya pindah ke [SyncDirection.TwoWay] kelak tidak salah mengira "sudah dihapus".
 */
fun planPlaylistSync(
    local: List<Track>,
    remote: List<RemoteTrack>,
    base: Set<String>,
    direction: SyncDirection = SyncDirection.TwoWay,
): PlaylistSyncPlan {
    val localIds = HashSet<String>()
    for (track in local) localIds += TrackMatcher.ids(track)
    val remoteIds = HashSet<String>()
    for (item in remote) remoteIds += TrackMatcher.ids(item.track)

    val skipped = ArrayList<SkippedTrack>()

    val addLocal = ArrayList<RemoteTrack>()
    if (direction != SyncDirection.PushOnly) {
        val seen = HashSet<String>()
        for (item in remote) {
            val ids = TrackMatcher.ids(item.track)
            when {
                ids.isEmpty() -> skipped += skippedOf(item.track, SkipReason.NoTitle)
                ids.any { it in localIds } -> Unit // sudah ada di sini: bukan lewatan
                ids.any { it in base } -> skipped += skippedOf(item.track, SkipReason.RemovedHere)
                ids.any { it in seen } -> skipped += skippedOf(item.track, SkipReason.DuplicateInList)
                else -> {
                    seen += ids
                    addLocal += item
                }
            }
        }
    }

    val addRemote = ArrayList<Track>()
    if (direction != SyncDirection.PullOnly) {
        val seen = HashSet<String>()
        for (track in local) {
            val ids = TrackMatcher.ids(track)
            when {
                ids.isEmpty() -> skipped += skippedOf(track, SkipReason.NoTitle)
                ids.any { it in remoteIds } -> Unit // sudah ada di layanan: bukan lewatan
                ids.any { it in base } -> skipped += skippedOf(track, SkipReason.RemovedThere)
                ids.any { it in seen } -> skipped += skippedOf(track, SkipReason.DuplicateInList)
                else -> {
                    seen += ids
                    addRemote += track
                }
            }
        }
    }

    val next = HashSet<String>()
    if (direction != SyncDirection.PushOnly) {
        next += remoteIds
        for (item in addLocal) next += TrackMatcher.ids(item.track)
    }
    if (direction != SyncDirection.PullOnly) {
        next += localIds
        for (track in addRemote) next += TrackMatcher.ids(track)
    }
    return PlaylistSyncPlan(addLocal, addRemote, next, skipped)
}

/**
 * Lagu lokal yang JELAS hasil tarikan dari YouTube Music (ID lokal berawalan "ytm-") tetapi tidak ada di playlist
 * remote sekarang. Dipakai untuk membersihkan hasil salah impor lama (mis. lagu rak "Suggestions").
 * Hanya CALON: pemanggil wajib meminta persetujuan pengguna, karena lagu yang sengaja dihapus di YouTube Music
 * atau yang ditambah dari pencarian YouTube Music juga cocok. Remote kosong = hasil meragukan = tidak ada calon.
 */
fun staleRemoteImports(
    local: List<Track>,
    remote: List<RemoteTrack>,
): List<Track> {
    if (remote.isEmpty()) return emptyList()
    val remoteIds = HashSet<String>()
    for (item in remote) remoteIds += TrackMatcher.ids(item.track)
    val remoteVideoIds = remote.map { it.providerId }.toSet()
    return local.filter { track ->
        track.id.value.startsWith("ytm-") &&
            track.id.value.removePrefix("ytm-") !in remoteVideoIds &&
            TrackMatcher.ids(track).none { it in remoteIds }
    }
}
