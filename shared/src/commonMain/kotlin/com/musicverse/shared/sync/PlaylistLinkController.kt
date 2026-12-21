package com.musicverse.shared.sync

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.domain.track.Track

/** Hasil satu operasi tautan. Teks untuk pengguna = string resource di UI; di sini hanya kode. */
sealed interface LinkResult<out T> {
    data class Ok<out T>(
        val value: T,
    ) : LinkResult<T>

    /** Belum masuk, atau sesi ditolak. Tidak ada panggilan jaringan bila karena belum masuk. */
    data object NeedsLogin : LinkResult<Nothing>

    /** Playlist lokal ini sudah tertaut ke layanan itu (satu tautan per playlist per layanan). */
    data object AlreadyLinked : LinkResult<Nothing>

    data object Network : LinkResult<Nothing>

    data object Failed : LinkResult<Nothing>

    /** Dibatalkan: UI tidak menampilkan pesan. */
    data object Cancelled : LinkResult<Nothing>
}

/**
 * Logika di balik menu playlist Pustaka > "Tautkan ke Spotify/YouTube Music": melihat tautan sebuah playlist,
 * membuat tautan (ekspor ke playlist remote baru, atau tautkan ke playlist remote yang sudah ada), dan melepasnya.
 *
 * Aturan:
 * - semua operasi yang membuat tautan berjalan di bawah kunci [SyncCoordinator.exclusive], jadi tidak bisa
 *   berbarengan dengan "Sinkron sekarang" atau Worker;
 * - belum masuk = [LinkResult.NeedsLogin] tanpa satu pun panggilan jaringan;
 * - playlist yang sudah tertaut ke layanan itu DITOLAK ([LinkResult.AlreadyLinked]); tanpa ini ekspor kedua membuat
 *   playlist remote kedua dan menimpa tautan lama;
 * - melepas tautan hanya menghapus baris tautan; playlist lokal dan playlist remote tidak disentuh.
 */
class PlaylistLinkController(
    private val engine: PlaylistSyncEngine,
    private val links: SyncLinkStore,
    private val providers: Map<SyncProvider, RemoteLibraryProvider>,
    private val isSignedIn: suspend (SyncProvider) -> Boolean,
    private val coordinator: SyncCoordinator,
) {
    /**
     * Kode galat terakhir operasi tautan (mis. `http_400`, `network`, `unsupported`) HANYA untuk diagnosis di layar;
     * tanpa isi respons, token, atau cookie. Null bila belum ada galat. Dihapus di awal tiap operasi.
     */
    var lastFailure: String? = null
        private set

    private fun noteFailure(result: AppResult<*>) {
        if (result is Outcome.Err) lastFailure = result.error.code()
    }

    /** Tautan playlist [localId] (0..2 baris, satu per layanan), urut menurut [SyncProvider]. */
    suspend fun linksOf(localId: String): List<SyncLink> =
        links.links().filter { it.localId == localId }.sortedBy { it.provider.ordinal }

    suspend fun signedIn(provider: SyncProvider): Boolean = isSignedIn(provider)

    /** Daftar playlist milik pengguna di layanan [provider], untuk memilih yang akan ditautkan. */
    suspend fun remotePlaylists(provider: SyncProvider): LinkResult<List<RemotePlaylistRef>> {
        val remote = providers[provider] ?: return LinkResult.Failed
        if (!isSignedIn(provider)) return LinkResult.NeedsLogin
        lastFailure = null
        return remote.listPlaylists().also { noteFailure(it) }.toLinkResult()
    }

    /** Buat playlist remote BARU bernama sama dengan playlist lokal, tautkan, dan sinkron pertama. */
    suspend fun exportNew(
        localId: String,
        provider: SyncProvider,
        direction: SyncDirection = SyncDirection.TwoWay,
    ): LinkResult<SyncReport> =
        create(localId, provider) { remote -> engine.exportLocal(localId, remote, direction) }

    /** Tautkan playlist lokal ke playlist remote [ref] yang sudah ada, lalu sinkron pertama. */
    suspend fun linkExisting(
        localId: String,
        provider: SyncProvider,
        ref: RemotePlaylistRef,
        direction: SyncDirection = SyncDirection.TwoWay,
    ): LinkResult<SyncReport> =
        create(localId, provider) { remote -> engine.linkExisting(localId, remote, ref, direction) }

    /**
     * "Sinkron sekarang" untuk SATU playlist: semua tautannya (YouTube Music dan/atau Spotify) disinkronkan berurutan,
     * jadi lagu yang baru ditambah di MusicVerse ikut ditambahkan ke playlist remote. Hanya menambah lagu.
     * Semua tautan selalu dicoba (galat Spotify tidak menghentikan YouTube Music); bila TIDAK ada yang berhasil,
     * galat pertama dikembalikan.
     */
    suspend fun syncNow(localId: String): LinkResult<SyncReport> =
        coordinator.exclusive<LinkResult<SyncReport>> {
            lastFailure = null
            val mine = links.links().filter { it.localId == localId }
            if (mine.isEmpty()) return@exclusive LinkResult.Failed
            var toLocal = 0
            var toRemote = 0
            var unmatched = 0
            val skipped = ArrayList<SkippedTrack>()
            var done = 0
            // Galat satu layanan (mis. Spotify) TIDAK boleh menghentikan layanan lain (mis. YouTube Music):
            // semua tautan tetap dicoba, galat pertama dikembalikan di akhir bila tak ada satu pun yang berhasil.
            var firstFailure: LinkResult<SyncReport>? = null
            for (link in mine) {
                val remote = providers[link.provider]
                if (remote == null) {
                    if (firstFailure == null) firstFailure = LinkResult.Failed
                    continue
                }
                if (!isSignedIn(link.provider)) {
                    if (firstFailure == null) firstFailure = LinkResult.NeedsLogin
                    continue
                }
                when (val r = engine.sync(link, remote).also { if (firstFailure == null) noteFailure(it) }.toLinkResult()) {
                    is LinkResult.Ok -> {
                        done++
                        toLocal += r.value.addedToLocal
                        toRemote += r.value.addedToRemote
                        unmatched += r.value.unmatched
                        skipped += r.value.skipped
                    }
                    LinkResult.Cancelled -> return@exclusive LinkResult.Cancelled
                    else -> if (firstFailure == null) firstFailure = r
                }
            }
            val failure = firstFailure
            if (failure != null && done == 0) failure else LinkResult.Ok(SyncReport(toLocal, toRemote, unmatched, skipped))
        }

    /**
     * Calon lagu hasil salah impor di playlist [localId] untuk [provider] (hanya YouTube Music yang relevan; hanya
     * membaca). UI WAJIB menampilkan daftar ini dan meminta persetujuan sebelum [removeStaleImports].
     */
    suspend fun staleImports(
        localId: String,
        provider: SyncProvider,
    ): LinkResult<List<Track>> {
        val remote = providers[provider] ?: return LinkResult.Failed
        if (!isSignedIn(provider)) return LinkResult.NeedsLogin
        val link = links.link(localId, provider) ?: return LinkResult.Failed
        return engine.staleImports(link, remote).toLinkResult()
    }

    /** Hapus [trackIds] (dipilih pengguna dari [staleImports]) dari playlist LOKAL. Remote tidak disentuh. */
    suspend fun removeStaleImports(
        localId: String,
        provider: SyncProvider,
        trackIds: Set<String>,
    ): LinkResult<Int> {
        val remote = providers[provider] ?: return LinkResult.Failed
        if (!isSignedIn(provider)) return LinkResult.NeedsLogin
        return coordinator.exclusive<LinkResult<Int>> {
            val link = links.link(localId, provider) ?: return@exclusive LinkResult.Failed
            engine.removeStaleImports(link, remote, trackIds).toLinkResult()
        }
    }

    /** Lepas tautan. Tidak menyentuh playlist lokal maupun remote. */
    suspend fun unlink(
        localId: String,
        provider: SyncProvider,
    ) {
        coordinator.exclusive { links.delete(localId, provider) }
    }

    private suspend fun create(
        localId: String,
        provider: SyncProvider,
        run: suspend (RemoteLibraryProvider) -> AppResult<SyncReport>,
    ): LinkResult<SyncReport> {
        val remote = providers[provider] ?: return LinkResult.Failed
        if (!isSignedIn(provider)) return LinkResult.NeedsLogin
        lastFailure = null
        return coordinator.exclusive {
            // Dicek DI DALAM kunci: dua ketukan beruntun tidak boleh sama-sama lolos.
            if (links.link(localId, provider) != null) {
                LinkResult.AlreadyLinked
            } else {
                run(remote).also { noteFailure(it) }.toLinkResult()
            }
        }
    }
}

private fun MvError.code(): String =
    when (this) {
        is MvError.BadResponse -> detail
        is MvError.Network -> if (timedOut) "timeout" else "network"
        is MvError.Unexpected -> kind
        MvError.Unsupported -> "unsupported"
        else -> this::class.simpleName ?: "error"
    }

private fun <T> AppResult<T>.toLinkResult(): LinkResult<T> =
    when (this) {
        is Outcome.Ok -> LinkResult.Ok(value)
        is Outcome.Err -> error.toLinkFailure()
    }

private fun MvError.toLinkFailure(): LinkResult<Nothing> =
    when {
        isAuthFailure() -> LinkResult.NeedsLogin
        this is MvError.Network -> LinkResult.Network
        this == MvError.Cancelled -> LinkResult.Cancelled
        else -> LinkResult.Failed
    }
