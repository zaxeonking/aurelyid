package com.musicverse.shared.sync

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.time.Clock
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Hasil sinkron satu layanan pada satu putaran. */
enum class ProviderSyncStatus {
    /** Semua tautan layanan ini selesai disinkron. */
    Done,

    /** Belum masuk, atau sesi ditolak (kedaluwarsa/dicabut): pengguna harus masuk lagi. Tidak dicoba lagi otomatis. */
    NeedsLogin,

    /** Jaringan bermasalah: layak dicoba lagi nanti (Worker minta `retry`). */
    NetworkError,

    /** Galat lain (respons tak terduga, penyimpanan). */
    Failed,

    /** Tidak ada tautan untuk layanan ini, jadi tidak ada yang dikerjakan. */
    NothingToDo,
}

data class ProviderSyncResult(
    val provider: SyncProvider,
    val status: ProviderSyncStatus,
    val linksTotal: Int,
    val linksDone: Int,
    val addedToLocal: Int,
    val addedToRemote: Int,
    val unmatched: Int,
    /** Semua lagu yang dilewati beserta alasannya, dari semua tautan layanan ini. */
    val skipped: List<SkippedTrack> = emptyList(),
)

data class SyncRunSummary(
    val results: List<ProviderSyncResult>,
    val finishedAtMs: Long,
) {
    val addedToLocal: Int get() = results.sumOf { it.addedToLocal }
    val addedToRemote: Int get() = results.sumOf { it.addedToRemote }
    val skipped: List<SkippedTrack> get() = results.flatMap { it.skipped }
    val needsLogin: List<SyncProvider> get() = results.filter { it.status == ProviderSyncStatus.NeedsLogin }.map { it.provider }

    /** Ada galat jaringan sementara: Worker memakainya untuk memutuskan `Result.retry()`. */
    val shouldRetry: Boolean get() = results.any { it.status == ProviderSyncStatus.NetworkError }
}

/** [PlaylistSyncEngine.sync] tidak menemukan playlist lokalnya (sudah dihapus pengguna). */
internal fun MvError.isLocalPlaylistMissing(): Boolean = this is MvError.BadResponse && detail == "sync_local_missing"

/** Galat yang artinya "sesi tidak berlaku lagi", bukan gangguan sementara. */
internal fun MvError.isAuthFailure(): Boolean =
    this == MvError.PermissionDenied || (this is MvError.BadResponse && (detail == "http_401" || detail == "http_403"))

/**
 * Menyinkron SEMUA playlist tertaut, satu layanan demi satu. Dipakai tombol "Sinkron sekarang" dan Worker periodik;
 * [Mutex] menjamin keduanya tidak berjalan bersamaan (dua penambahan ke playlist remote yang sama = duplikat).
 *
 * Aturan:
 * - layanan belum masuk -> [ProviderSyncStatus.NeedsLogin], tanpa satu pun panggilan jaringan;
 * - galat sesi pada satu tautan menghentikan sisa tautan layanan itu (percuma, token sama), layanan lain jalan terus;
 * - galat jaringan juga menghentikan sisa tautan layanan itu, tetapi dilaporkan beda ([ProviderSyncStatus.NetworkError]);
 * - galat selain itu pada satu tautan TIDAK menghentikan tautan lain (satu playlist rusak tak boleh memblokir sisanya).
 * Sinkron hanya MENAMBAH lagu (lihat `PlaylistSyncEngine`), jadi mengulang putaran selalu aman.
 */
class SyncCoordinator(
    private val links: SyncLinkStore,
    private val providers: Map<SyncProvider, RemoteLibraryProvider>,
    private val isSignedIn: suspend (SyncProvider) -> Boolean,
    private val syncLink: suspend (SyncLink, RemoteLibraryProvider) -> AppResult<SyncReport>,
    private val clock: Clock,
) {
    private val lock = Mutex()

    /**
     * Menjalankan [block] dengan kunci yang sama dengan [syncAll]. Dipakai pembuatan tautan (ekspor/tautkan) supaya
     * tidak berjalan bersamaan dengan sinkron penuh: dua penambahan ke playlist remote yang sama = duplikat.
     * [block] TIDAK BOLEH memanggil [syncAll] (kunci tidak reentrant).
     */
    suspend fun <T> exclusive(block: suspend () -> T): T = lock.withLock { block() }

    suspend fun syncAll(): SyncRunSummary =
        lock.withLock {
            val all = links.links()
            val results =
                SyncProvider.entries.map { provider ->
                    syncProvider(provider, all.filter { it.provider == provider })
                }
            SyncRunSummary(results, clock.nowMs())
        }

    private suspend fun syncProvider(
        provider: SyncProvider,
        mine: List<SyncLink>,
    ): ProviderSyncResult {
        fun result(
            status: ProviderSyncStatus,
            done: Int = 0,
            local: Int = 0,
            remote: Int = 0,
            unmatched: Int = 0,
            skipped: List<SkippedTrack> = emptyList(),
        ) = ProviderSyncResult(provider, status, mine.size, done, local, remote, unmatched, skipped)

        if (mine.isEmpty()) return result(ProviderSyncStatus.NothingToDo)
        val remoteApi = providers[provider] ?: return result(ProviderSyncStatus.Failed)
        if (!isSignedIn(provider)) return result(ProviderSyncStatus.NeedsLogin)

        var done = 0
        var local = 0
        var remote = 0
        var unmatched = 0
        val skipped = ArrayList<SkippedTrack>()
        var firstFailure: ProviderSyncStatus? = null
        for (link in mine) {
            when (val r = syncLink(link, remoteApi)) {
                is Outcome.Ok -> {
                    done++
                    local += r.value.addedToLocal
                    remote += r.value.addedToRemote
                    unmatched += r.value.unmatched
                    skipped += r.value.skipped
                }
                is Outcome.Err -> {
                    if (r.error.isLocalPlaylistMissing()) {
                        // Playlist lokal sudah dihapus: tautannya yatim dan akan gagal selamanya. Buang, bukan galat.
                        links.delete(link.localId, link.provider)
                        continue
                    }
                    val status =
                        when {
                            r.error.isAuthFailure() -> ProviderSyncStatus.NeedsLogin
                            r.error is MvError.Network -> ProviderSyncStatus.NetworkError
                            r.error == MvError.Cancelled -> return result(ProviderSyncStatus.Failed, done, local, remote, unmatched, skipped)
                            else -> ProviderSyncStatus.Failed
                        }
                    if (firstFailure == null) firstFailure = status
                    // Sesi/jaringan sama untuk semua tautan layanan ini: berhenti. Galat lain: lanjut ke tautan berikutnya.
                    if (status != ProviderSyncStatus.Failed) {
                        return result(status, done, local, remote, unmatched, skipped)
                    }
                }
            }
        }
        return result(firstFailure ?: ProviderSyncStatus.Done, done, local, remote, unmatched, skipped)
    }
}
