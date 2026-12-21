package com.musicverse.shared.sync

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.domain.playlist.BulkAddResult
import com.musicverse.shared.domain.playlist.BulkSkip
import com.musicverse.shared.domain.playlist.MAX_USER_PLAYLIST_TRACKS
import com.musicverse.shared.domain.playlist.UserPlaylist
import com.musicverse.shared.domain.playlist.addTracksToUserPlaylist
import com.musicverse.shared.domain.track.Track
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private class SkClock : Clock {
    override fun nowMs() = 1L
}

private class SkLinks : SyncLinkStore {
    var saved: SyncLink? = null

    override suspend fun links() = listOfNotNull(saved)

    override suspend fun link(
        localId: String,
        provider: SyncProvider,
    ) = saved

    override suspend fun save(link: SyncLink) {
        saved = link
    }

    override suspend fun delete(
        localId: String,
        provider: SyncProvider,
    ) {
        saved = null
    }
}

private class SkLocal(
    private val playlist: UserPlaylist,
    private val bulk: BulkAddResult? = null,
) : SyncLocalStore {
    override suspend fun playlist(localId: String) = playlist

    override suspend fun createPlaylist(name: String): AppResult<String> = Outcome.Ok("new")

    override suspend fun addTracks(
        localId: String,
        tracks: List<Track>,
    ): AppResult<Unit> = Outcome.Ok(Unit)

    override suspend fun addTracksCounted(
        localId: String,
        tracks: List<Track>,
    ): AppResult<BulkAddResult> = Outcome.Ok(bulk ?: BulkAddResult(tracks.size, 0))
}

private class SkRemote(
    private val remoteTracks: List<RemoteTrack> = emptyList(),
    private val search: (Track) -> AppResult<List<RemoteTrack>> = { Outcome.Ok(emptyList()) },
    override val lastDroppedRows: Int = 0,
) : RemoteLibraryProvider {
    override val provider = SyncProvider.AppleMusic

    override suspend fun listPlaylists(): AppResult<List<RemotePlaylistRef>> = Outcome.Ok(emptyList())

    override suspend fun playlistTracks(playlistId: String): AppResult<List<RemoteTrack>> = Outcome.Ok(remoteTracks)

    override suspend fun createPlaylist(name: String): AppResult<RemotePlaylistRef> = Outcome.Ok(RemotePlaylistRef("r", name, 0))

    override suspend fun addTracks(
        playlistId: String,
        providerIds: List<String>,
    ): AppResult<Unit> = Outcome.Ok(Unit)

    override suspend fun searchCandidates(track: Track): AppResult<List<RemoteTrack>> = search(track)
}

class SyncSkipReasonTest {
    private val a = t("A")
    private val b = t("B")
    private val c = t("C")

    private fun link() = SyncLink("my", SyncProvider.AppleMusic, "r", "R", SyncDirection.TwoWay, emptySet(), 0L)

    private fun engine(local: SyncLocalStore) = PlaylistSyncEngine(local, SkLinks(), SkClock())

    private fun playlist(vararg tracks: Track) = UserPlaylist("my", "Favorit", 1L, 1L, tracks.toList())

    // --- rencana (murni) ---

    @Test
    fun rencana_laguDihapusSebelumnya_dilaporkanDenganSisiYangBenar() {
        val base = TrackMatcher.ids(a) + TrackMatcher.ids(b)
        // A dihapus di lokal (remote masih punya); B dihapus di remote (lokal masih punya).
        val plan = planPlaylistSync(listOf(b), listOf(r("ra", a)), base)
        assertEquals(
            listOf(SkippedTrack("A", "Artis", SkipReason.RemovedHere), SkippedTrack("B", "Artis", SkipReason.RemovedThere)),
            plan.skipped,
        )
    }

    @Test
    fun rencana_kembarDanTanpaJudul_dilaporkan_yangSudahSamaTidak() {
        val blank = t("   ")
        val plan = planPlaylistSync(listOf(b), listOf(r("1", c), r("2", c), r("3", b), r("4", blank)), emptySet())
        assertEquals(1, plan.addToLocal.size)
        assertEquals(listOf(SkipReason.DuplicateInList, SkipReason.NoTitle), plan.skipped.map { it.reason })
        // B ada di kedua sisi: bukan lewatan.
        assertTrue(plan.skipped.none { it.title == "B" })
    }

    // --- mesin ---

    @Test
    fun mesin_tidakKetemu_dibedakanTigaAlasan() =
        runTest {
            val remote =
                SkRemote(
                    search = { track ->
                        when (track.title) {
                            "A" -> Outcome.Ok(emptyList())
                            "B" -> Outcome.Ok(listOf(r("x", t("Lagu Lain", "Orang Lain", dur = 50))))
                            else -> Outcome.Err(MvError.Network(true))
                        }
                    },
                )
            val report = (engine(SkLocal(playlist(a, b, c))).sync(link(), remote) as Outcome.Ok).value
            assertEquals(3, report.unmatched)
            assertEquals(
                mapOf("A" to SkipReason.NoSearchResult, "B" to SkipReason.LowMatch, "C" to SkipReason.SearchFailed),
                report.skipped.associate { it.title to it.reason },
            )
        }

    @Test
    fun mesin_duaLaguCocokKeLaguLayananYangSama_yangKeduaDilaporkanKembar() =
        runTest {
            // Pencarian menjawab ID yang sama ("same") untuk kedua lagu lokal yang berbeda.
            val remote = SkRemote(search = { track -> Outcome.Ok(listOf(r("same", track))) })
            val report = (engine(SkLocal(playlist(a, b))).sync(link(), remote) as Outcome.Ok).value
            assertEquals(1, report.addedToRemote)
            assertEquals(0, report.unmatched)
            assertEquals(listOf(SkippedTrack("B", "Artis", SkipReason.DuplicateInList)), report.skipped)
        }

    @Test
    fun mesin_barisTakTerbacaDariLayanan_dilaporkanTanpaJudul() =
        runTest {
            val report = (engine(SkLocal(playlist())).sync(link(), SkRemote(lastDroppedRows = 2)) as Outcome.Ok).value
            assertEquals(2, report.skipped.count { it.reason == SkipReason.Unreadable && it.title.isEmpty() })
        }

    @Test
    fun mesin_lewatanTambahKeLokal_penuhDanSudahAda_dibedakan() =
        runTest {
            val bulk = BulkAddResult(0, 2, listOf(BulkSkip(b, overLimit = true), BulkSkip(c, overLimit = false)))
            val report = (engine(SkLocal(playlist(), bulk)).sync(link(), SkRemote(listOf(r("rb", b), r("rc", c)))) as Outcome.Ok).value
            assertEquals(0, report.addedToLocal)
            assertEquals(
                mapOf("B" to SkipReason.PlaylistFull, "C" to SkipReason.AlreadyInPlaylist),
                report.skipped.associate { it.title to it.reason },
            )
        }

    // --- tambah banyak (domain) ---

    @Test
    fun tambahBanyak_mencatatAlasanPerLagu() {
        val existing = playlist(a)
        val (_, dup) = addTracksToUserPlaylist(existing, listOf(a, b), 2L) { "n" }
        assertEquals(1, dup.added)
        assertEquals(1, dup.skipped)
        assertEquals(listOf(false), dup.items.map { it.overLimit })
        assertEquals(0, dup.overLimit)

        val full = playlist(*Array(MAX_USER_PLAYLIST_TRACKS) { t("x$it") })
        val (_, over) = addTracksToUserPlaylist(full, listOf(b, c), 2L) { "n" }
        assertEquals(2, over.skipped)
        assertEquals(2, over.overLimit)
        assertEquals(listOf(SkipReason.PlaylistFull, SkipReason.PlaylistFull), over.toSkippedTracks().map { it.reason })
    }

    @Test
    fun kelompokPerAlasan_berurutDanTanpaAlasanKosong() {
        val list =
            listOf(
                SkippedTrack("1", "", SkipReason.LowMatch),
                SkippedTrack("2", "", SkipReason.PlaylistFull),
                SkippedTrack("3", "", SkipReason.LowMatch),
            )
        assertEquals(listOf(SkipReason.PlaylistFull, SkipReason.LowMatch), list.groupedByReason().map { it.first })
        assertEquals(2, list.groupedByReason().last().second.size)
    }
}
