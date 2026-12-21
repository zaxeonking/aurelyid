package com.musicverse.shared.history

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.error.StorageError
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.data.storage.InMemoryKeyValueStore
import com.musicverse.shared.domain.history.PlayLogEntry
import com.musicverse.shared.domain.playlist.BulkAddResult
import com.musicverse.shared.domain.playlist.TransferMode
import com.musicverse.shared.domain.playlist.TransferResult
import com.musicverse.shared.domain.playlist.UserPlaylist
import com.musicverse.shared.domain.repository.UserPlaylistRepository
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

private class FakePlaylists(
    initial: List<UserPlaylist> = emptyList(),
) : UserPlaylistRepository {
    val state = MutableStateFlow(initial)
    var createError: MvError? = null
    var addError: MvError? = null
    var created = 0

    override fun playlists(): Flow<List<UserPlaylist>> = state

    override suspend fun create(
        name: String,
        sourceId: String?,
    ): AppResult<UserPlaylist> {
        createError?.let { return Outcome.Err(it) }
        created++
        val made = UserPlaylist("p-$created", name, 0, 0, emptyList(), sourceId)
        state.value = state.value + made
        return Outcome.Ok(made)
    }

    override suspend fun addTracks(
        id: String,
        tracks: List<Track>,
    ): AppResult<BulkAddResult> {
        addError?.let { return Outcome.Err(it) }
        val p = state.value.first { it.id == id }
        val have = p.tracks.map { it.id.value }.toSet()
        val fresh = tracks.filter { it.id.value !in have }.distinctBy { it.id.value }
        state.value = state.value.map { if (it.id == id) it.copy(tracks = it.tracks + fresh) else it }
        return Outcome.Ok(BulkAddResult(fresh.size, tracks.size - fresh.size))
    }

    override suspend fun rename(id: String, name: String): AppResult<UserPlaylist> = TODO()

    override suspend fun setPinned(id: String, pinned: Boolean): AppResult<UserPlaylist> = TODO()

    override suspend fun delete(ids: List<String>): AppResult<List<UserPlaylist>> = TODO()

    override suspend fun restore(playlist: UserPlaylist): AppResult<UserPlaylist> = TODO()

    override suspend fun toggleLike(track: Track): AppResult<Boolean> = TODO()

    override suspend fun addTrack(id: String, track: Track): AppResult<Unit> = TODO()

    override suspend fun removeTracks(id: String, trackIds: List<String>): AppResult<Int> = TODO()

    override suspend fun moveTrack(id: String, from: Int, to: Int): AppResult<Unit> = TODO()

    override suspend fun transfer(
        fromId: String,
        toId: String,
        trackIds: List<String>?,
        mode: TransferMode,
    ): AppResult<TransferResult> = TODO()
}

class DiscoveryPlaylistSaverTest {
    private fun track(n: Int) = Track(TrackId("t$n"), "T$n", "A", "", null, null, null, null)

    private val name = "Baru kutemukan · November 2026"

    @Test
    fun emptyTrackListFailsWithoutCreatingAnything() =
        runTest {
            val repo = FakePlaylists()
            assertEquals(DiscoverySaveResult.Failed, DiscoveryPlaylistSaver(repo).save(name, emptyList()))
            assertEquals(0, repo.created)
        }

    @Test
    fun firstSaveCreatesPlaylistWithAllTracks() =
        runTest {
            val repo = FakePlaylists()
            val r = DiscoveryPlaylistSaver(repo).save(name, listOf(track(1), track(2)))
            assertEquals(DiscoverySaveResult.Created(2), r)
            assertEquals(listOf("t1", "t2"), repo.state.value.single().tracks.map { it.id.value })
        }

    @Test
    fun savingAgainOnlyAddsNewTracksAndNeverDuplicatesPlaylist() =
        runTest {
            val repo = FakePlaylists()
            val saver = DiscoveryPlaylistSaver(repo)
            saver.save(name, listOf(track(1), track(2)))
            val r = saver.save(name, listOf(track(2), track(3)))
            assertEquals(DiscoverySaveResult.Updated(1), r)
            assertEquals(1, repo.state.value.size)
            assertEquals(1, repo.created)
            assertEquals(listOf("t1", "t2", "t3"), repo.state.value.single().tracks.map { it.id.value })
        }

    @Test
    fun nothingNewIsUpToDate() =
        runTest {
            val repo = FakePlaylists()
            val saver = DiscoveryPlaylistSaver(repo)
            saver.save(name, listOf(track(1)))
            assertEquals(DiscoverySaveResult.UpToDate, saver.save(name, listOf(track(1))))
        }

    @Test
    fun existingNameMatchesIgnoringCaseAndSpaces() =
        runTest {
            val repo = FakePlaylists(listOf(UserPlaylist("mine", "  baru KUTEMUKAN · november 2026 ", 0, 0, emptyList(), null)))
            val r = DiscoveryPlaylistSaver(repo).save(name, listOf(track(1)))
            assertEquals(DiscoverySaveResult.Updated(1), r)
            assertEquals(1, repo.state.value.size)
            assertEquals(0, repo.created)
        }

    @Test
    fun createFailureReportsFailed() =
        runTest {
            val repo = FakePlaylists().apply { createError = MvError.Storage(StorageError.Invalid) }
            assertIs<DiscoverySaveResult.Failed>(DiscoveryPlaylistSaver(repo).save(name, listOf(track(1))))
        }

    @Test
    fun addFailureReportsFailedForBothNewAndExistingPlaylist() =
        runTest {
            val fresh = FakePlaylists().apply { addError = MvError.Storage(StorageError.Invalid) }
            assertIs<DiscoverySaveResult.Failed>(DiscoveryPlaylistSaver(fresh).save(name, listOf(track(1))))
            val existing = FakePlaylists(listOf(UserPlaylist("mine", name, 0, 0, emptyList(), null))).apply { addError = MvError.Storage(StorageError.Invalid) }
            assertIs<DiscoverySaveResult.Failed>(DiscoveryPlaylistSaver(existing).save(name, listOf(track(1))))
        }
}

class MonthlyDiscoveryTest {
    private val day = 86_400_000L
    private val zero: (Long) -> Long = { 0L }
    private val now = daysFromCivil(2026, 11, 23) * day + 12 * 3_600_000L

    private fun track(id: String) = Track(TrackId(id), "Judul $id", "Artis", "", 200, null, null, null)

    private fun play(
        id: String,
        y: Int,
        m: Int,
        d: Int,
    ) = PlayLogEntry(track(id), daysFromCivil(y, m, d) * day + 10 * 3_600_000L, false)

    @Test
    fun civilDateRoundTrips() {
        for ((y, m, d) in listOf(Triple(1970, 1, 1), Triple(2000, 2, 29), Triple(2026, 11, 23), Triple(2024, 12, 31), Triple(1969, 12, 31))) {
            assertEquals(Triple(y, m, d), civilFromDays(daysFromCivil(y, m, d)))
        }
        assertEquals(0L, daysFromCivil(1970, 1, 1))
    }

    @Test
    fun plansPreviousFullMonthOnly() {
        val log =
            listOf(
                play("okt1", 2026, 10, 5),
                play("okt2", 2026, 10, 31),
                play("sep", 2026, 9, 30), // bulan sebelumnya lagi
                play("nov", 2026, 11, 2), // bulan berjalan
                play("lama", 2026, 8, 1),
                play("lama", 2026, 10, 10), // pertama kali di Agustus: bukan penemuan Oktober
            )
        val plan = planMonthlyDiscovery(log, now, zero, null)!!
        assertEquals("2026-10", plan.monthKey)
        assertEquals(setOf("okt1", "okt2"), plan.tracks.map { it.track.id.value }.toSet())
    }

    @Test
    fun januaryLooksBackToDecemberOfPreviousYear() {
        val jan = daysFromCivil(2027, 1, 3) * day
        val plan = planMonthlyDiscovery(listOf(play("des", 2026, 12, 20)), jan, zero, null)!!
        assertEquals("2026-12", plan.monthKey)
        assertEquals(2026, plan.year)
        assertEquals(12, plan.month)
        assertEquals(1, plan.tracks.size)
    }

    @Test
    fun alreadyProcessedMonthIsSkipped() {
        assertNull(planMonthlyDiscovery(listOf(play("a", 2026, 10, 5)), now, zero, "2026-10"))
        assertNull(planMonthlyDiscovery(listOf(play("a", 2026, 10, 5)), now, zero, "2026-11"))
    }

    @Test
    fun timezoneOffsetMovesMonthBoundary() {
        // 31 Okt 20.00 UTC = 1 Nov 03.00 di UTC+7: sudah bulan November, bukan penemuan Oktober.
        val late = PlayLogEntry(track("tepi"), daysFromCivil(2026, 10, 31) * day + 20 * 3_600_000L, false)
        assertEquals(1, planMonthlyDiscovery(listOf(late), now, zero, null)!!.tracks.size)
        assertEquals(0, planMonthlyDiscovery(listOf(late), now, { 7 * 3_600_000L }, null)!!.tracks.size)
    }

    private fun runner(
        store: InMemoryKeyValueStore,
        repo: FakePlaylists,
    ) = MonthlyDiscoveryRunner(store, DiscoveryPlaylistSaver(repo)) { y, m -> "Baru $y-$m" }

    @Test
    fun runCreatesPlaylistOnceThenSkips() =
        runTest {
            val store = InMemoryKeyValueStore()
            val repo = FakePlaylists()
            val log = listOf(play("a", 2026, 10, 5), play("b", 2026, 10, 6))
            assertEquals(DiscoverySaveResult.Created(2), runner(store, repo).run(log, now, zero))
            assertEquals("Baru 2026-10", repo.state.value.single().name)
            assertEquals("2026-10", store.get(DISCOVERY_AUTO_DONE_KEY))
            assertNull(runner(store, repo).run(log, now, zero))
            assertEquals(1, repo.created)
        }

    @Test
    fun emptyMonthMarksDoneWithoutPlaylist() =
        runTest {
            val store = InMemoryKeyValueStore()
            val repo = FakePlaylists()
            assertNull(runner(store, repo).run(emptyList(), now, zero))
            assertEquals(0, repo.created)
            assertEquals("2026-10", store.get(DISCOVERY_AUTO_DONE_KEY))
        }

    @Test
    fun failedSaveIsRetriedNextTime() =
        runTest {
            val store = InMemoryKeyValueStore()
            val repo = FakePlaylists().apply { createError = MvError.Storage(StorageError.Invalid) }
            val log = listOf(play("a", 2026, 10, 5))
            assertIs<DiscoverySaveResult.Failed>(runner(store, repo).run(log, now, zero))
            assertNull(store.get(DISCOVERY_AUTO_DONE_KEY))
            repo.createError = null
            assertEquals(DiscoverySaveResult.Created(1), runner(store, repo).run(log, now, zero))
        }
}
