package com.musicverse.shared.sync

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.result.map
import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.domain.playlist.BulkAddResult
import com.musicverse.shared.domain.playlist.UserPlaylist
import com.musicverse.shared.domain.track.AppleKind
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.extractSpotifyTrackId
import com.musicverse.shared.domain.track.parseAppleMusicLink

/** Akses playlist lokal yang dibutuhkan mesin sinkron (adapter: [RepositorySyncLocalStore]). */
interface SyncLocalStore {
    suspend fun playlist(localId: String): UserPlaylist?

    suspend fun createPlaylist(name: String): AppResult<String>

    suspend fun addTracks(
        localId: String,
        tracks: List<Track>,
    ): AppResult<Unit>

    /**
     * Seperti [addTracks] tetapi mengembalikan rincian yang dilewati (sudah ada / playlist penuh). Bawaan: semua dianggap
     * masuk, tanpa rincian (penyimpanan yang tidak mencatat lewatan).
     */
    suspend fun addTracksCounted(
        localId: String,
        tracks: List<Track>,
    ): AppResult<BulkAddResult> = addTracks(localId, tracks).map { BulkAddResult(tracks.size, 0) }

    /** [trackIds] = ID lagu di playlist lokal. Nilai = jumlah terhapus. Bawaan: tidak didukung. */
    suspend fun removeTracks(
        localId: String,
        trackIds: List<String>,
    ): AppResult<Int> = Outcome.Err(MvError.BadResponse("sync_remove_unsupported"))
}

interface SyncLinkStore {
    suspend fun links(): List<SyncLink>

    suspend fun link(
        localId: String,
        provider: SyncProvider,
    ): SyncLink?

    suspend fun save(link: SyncLink)

    suspend fun delete(
        localId: String,
        provider: SyncProvider,
    )
}

data class SyncReport(
    val addedToLocal: Int,
    val addedToRemote: Int,
    /** Lagu lokal yang tidak ketemu di layanan remote (dicoba lagi pada sinkron berikutnya). Bagian dari [skipped]. */
    val unmatched: Int,
    /** SEMUA lagu yang dilewati beserta alasannya (tidak ketemu, dihapus sebelumnya, kembar, playlist penuh, dst.). */
    val skipped: List<SkippedTrack> = emptyList(),
)

class PlaylistSyncEngine(
    private val local: SyncLocalStore,
    private val links: SyncLinkStore,
    private val clock: Clock,
) {
    /** Tautkan playlist lokal yang SUDAH ada ke playlist remote yang sudah ada, lalu sinkron pertama. */
    suspend fun linkExisting(
        localId: String,
        remote: RemoteLibraryProvider,
        ref: RemotePlaylistRef,
        direction: SyncDirection = SyncDirection.TwoWay,
    ): AppResult<SyncReport> =
        sync(SyncLink(localId, remote.provider, ref.id, ref.name, direction, emptySet(), 0L), remote)

    /** Impor playlist remote sebagai playlist lokal baru, lalu tautkan (tarik saja, tanpa mengubah remote). */
    suspend fun importRemote(
        remote: RemoteLibraryProvider,
        ref: RemotePlaylistRef,
        direction: SyncDirection = SyncDirection.TwoWay,
    ): AppResult<SyncReport> {
        val localId =
            when (val created = local.createPlaylist(ref.name)) {
                is Outcome.Ok -> created.value
                is Outcome.Err -> return created
            }
        return syncNewLink(SyncLink(localId, remote.provider, ref.id, ref.name, direction, emptySet(), 0L), remote)
    }

    /** Ekspor playlist lokal ke playlist remote BARU, lalu tautkan. */
    suspend fun exportLocal(
        localId: String,
        remote: RemoteLibraryProvider,
        direction: SyncDirection = SyncDirection.TwoWay,
    ): AppResult<SyncReport> {
        val playlist = local.playlist(localId) ?: return Outcome.Err(MvError.BadResponse("sync_local_missing"))
        val ref =
            when (val created = remote.createPlaylist(playlist.name)) {
                is Outcome.Ok -> created.value
                is Outcome.Err -> return created
            }
        return syncNewLink(SyncLink(localId, remote.provider, ref.id, ref.name, direction, emptySet(), 0L), remote)
    }

    /**
     * Playlist (lokal atau remote) BARU saja dibuat: tautannya disimpan SEBELUM sinkron pertama. Bila sinkron pertama
     * gagal, tidak ada playlist yatim tanpa tautan dan percobaan ulang tidak membuat playlist kedua (kini ditolak
     * [LinkResult.AlreadyLinked]; lanjutkan lewat "Sinkron sekarang").
     */
    private suspend fun syncNewLink(
        link: SyncLink,
        remote: RemoteLibraryProvider,
    ): AppResult<SyncReport> {
        links.save(link)
        return sync(link, remote)
    }

    /** Sinkron ulang satu tautan yang sudah ada. */
    suspend fun sync(
        link: SyncLink,
        remote: RemoteLibraryProvider,
    ): AppResult<SyncReport> {
        val playlist = local.playlist(link.localId) ?: return Outcome.Err(MvError.BadResponse("sync_local_missing"))
        val remoteTracks =
            when (val fetched = remote.playlistTracks(link.remoteId)) {
                is Outcome.Ok -> fetched.value
                is Outcome.Err -> return fetched
            }
        val dropped = remote.lastDroppedRows
        val plan = planPlaylistSync(playlist.tracks, remoteTracks, link.baseKeys, link.direction)
        val skipped = ArrayList<SkippedTrack>(plan.skipped)
        // Baris yang tak terbaca dari layanan: judulnya tidak diketahui, tetapi tetap dilaporkan supaya jumlahnya tidak hilang diam-diam.
        repeat(dropped) { skipped += SkippedTrack("", "", SkipReason.Unreadable) }

        var addedLocal = 0
        if (plan.addToLocal.isNotEmpty()) {
            when (val added = local.addTracksCounted(link.localId, plan.addToLocal.map { it.track })) {
                is Outcome.Err -> return added
                is Outcome.Ok -> {
                    addedLocal = added.value.added
                    for (item in added.value.items) {
                        skipped += skippedOf(item.track, if (item.overLimit) SkipReason.PlaylistFull else SkipReason.AlreadyInPlaylist)
                    }
                }
            }
        }

        val ids = ArrayList<String>()
        val chosen = HashSet<String>()
        val unmatchedIds = HashSet<String>()
        var unmatched = 0
        var searchOk = 0
        var searchError: MvError? = null
        for (track in plan.addToRemote) {
            var id = directIdOf(remote.provider, track)
            var why = SkipReason.NoSearchResult
            if (id == null) {
                when (val found = remote.searchCandidates(track)) {
                    is Outcome.Ok -> {
                        searchOk++
                        id = TrackMatcher.best(track, found.value)?.providerId
                        // Ada hasil tetapi tak ada yang cukup mirip (LowMatch) dibedakan dari hasil kosong (NoSearchResult).
                        if (id == null && found.value.isNotEmpty()) why = SkipReason.LowMatch
                    }
                    is Outcome.Err -> {
                        if (searchError == null) searchError = found.error
                        why = SkipReason.SearchFailed
                    }
                }
            }
            val resolved = id
            if (resolved == null) {
                unmatched++
                unmatchedIds += TrackMatcher.ids(track)
                skipped += skippedOf(track, why)
            } else if (chosen.add(resolved)) {
                ids += resolved
            } else {
                // Dua lagu lokal cocok ke lagu layanan yang sama: dikirim sekali saja, yang kedua dilaporkan kembar.
                skipped += skippedOf(track, SkipReason.DuplicateInList)
            }
        }
        // Pencarian GAGAL untuk semua lagu (bukan "tidak ketemu"): jangan melapor berhasil. Galatnya dikembalikan
        // supaya terlihat di layar; dasar tautan tidak disimpan, jadi sinkron berikutnya mencoba lagi.
        val failedSearch = searchError
        if (ids.isEmpty() && unmatched > 0 && searchOk == 0 && failedSearch != null) return Outcome.Err(failedSearch)
        if (ids.isNotEmpty()) {
            val pushed = remote.addTracks(link.remoteId, ids.distinct())
            if (pushed is Outcome.Err) return pushed
        }

        links.save(
            link.copy(
                baseKeys = plan.nextBase - unmatchedIds,
                lastSyncedAt = clock.nowMs(),
            ),
        )
        return Outcome.Ok(SyncReport(addedLocal, ids.distinct().size, unmatched, skipped))
    }

    /** Calon lagu lokal hasil salah impor dari remote (hanya membaca; tidak mengubah apa pun). */
    suspend fun staleImports(
        link: SyncLink,
        remote: RemoteLibraryProvider,
    ): AppResult<List<Track>> {
        val playlist = local.playlist(link.localId) ?: return Outcome.Err(MvError.BadResponse("sync_local_missing"))
        val remoteTracks =
            when (val fetched = remote.playlistTracks(link.remoteId)) {
                is Outcome.Ok -> fetched.value
                is Outcome.Err -> return fetched
            }
        return Outcome.Ok(staleRemoteImports(playlist.tracks, remoteTracks))
    }

    /**
     * Hapus dari playlist LOKAL lagu [trackIds] yang masih calon ([staleImports] dihitung ulang, jadi ID yang sudah
     * tidak cocok dilewati). Playlist remote tidak disentuh. Identitas lagu yang dihapus ikut dibuang dari "dasar"
     * supaya bila ditambahkan lagi kelak tidak dianggap "sengaja dihapus".
     */
    suspend fun removeStaleImports(
        link: SyncLink,
        remote: RemoteLibraryProvider,
        trackIds: Set<String>,
    ): AppResult<Int> {
        val candidates =
            when (val r = staleImports(link, remote)) {
                is Outcome.Ok -> r.value.filter { it.id.value in trackIds }
                is Outcome.Err -> return r
            }
        if (candidates.isEmpty()) return Outcome.Ok(0)
        val removed =
            when (val r = local.removeTracks(link.localId, candidates.map { it.id.value })) {
                is Outcome.Ok -> r.value
                is Outcome.Err -> return r
            }
        val dropped = HashSet<String>()
        for (track in candidates) dropped += TrackMatcher.ids(track)
        links.save(link.copy(baseKeys = link.baseKeys - dropped))
        return Outcome.Ok(removed)
    }
}

/** ID lagu di layanan [provider] bila [track] sudah membawanya lewat [Track.externalUrl]; selain itu null. */
internal fun directIdOf(
    provider: SyncProvider,
    track: Track,
): String? {
    val url = track.externalUrl ?: return null
    return when (provider) {
        SyncProvider.Spotify -> extractSpotifyTrackId(url)
        SyncProvider.YoutubeMusic -> youtubeVideoIdOf(url)
        SyncProvider.AppleMusic -> appleSongIdOf(url)
    }
}

/** ID lagu KATALOG Apple Music (angka) dari tautan lagu; tautan pustaka/non-lagu = null (dicari lewat [RemoteLibraryProvider.searchCandidates]). */
internal fun appleSongIdOf(url: String): String? =
    parseAppleMusicLink(url)?.takeIf { it.kind == AppleKind.Song }?.id?.takeIf { id -> id.isNotEmpty() && id.all { it.isDigit() } }

internal fun youtubeVideoIdOf(url: String): String? {
    if (!url.contains("youtube.com/watch") && !url.contains("youtu.be/")) return null
    val fromQuery = Regex("""[?&]v=([A-Za-z0-9_-]{11})""").find(url)?.groupValues?.get(1)
    return fromQuery ?: Regex("""youtu\.be/([A-Za-z0-9_-]{11})""").find(url)?.groupValues?.get(1)
}
