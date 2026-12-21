package com.musicverse.shared.sync

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.data.storage.InMemoryKeyValueStore
import com.musicverse.shared.domain.track.Track
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class FixedClock : Clock {
    override fun nowMs() = 5_000L
}

private class FakeLinks(
    private val all: List<SyncLink>,
) : SyncLinkStore {
    override suspend fun links() = all

    override suspend fun link(
        localId: String,
        provider: SyncProvider,
    ) = all.firstOrNull { it.localId == localId && it.provider == provider }

    override suspend fun save(link: SyncLink) = Unit

    override suspend fun delete(
        localId: String,
        provider: SyncProvider,
    ) = Unit
}

private class NoopRemote(
    override val provider: SyncProvider,
) : RemoteLibraryProvider {
    override suspend fun listPlaylists(): AppResult<List<RemotePlaylistRef>> = Outcome.Ok(emptyList())

    override suspend fun playlistTracks(playlistId: String): AppResult<List<RemoteTrack>> = Outcome.Ok(emptyList())

    override suspend fun createPlaylist(name: String): AppResult<RemotePlaylistRef> = Outcome.Err(MvError.Unsupported)

    override suspend fun addTracks(
        playlistId: String,
        providerIds: List<String>,
    ): AppResult<Unit> = Outcome.Ok(Unit)

    override suspend fun searchCandidates(track: Track): AppResult<List<RemoteTrack>> = Outcome.Ok(emptyList())
}

private fun link(
    id: String,
    provider: SyncProvider,
) = SyncLink(id, provider, "remote-$id", "Nama $id", SyncDirection.TwoWay, emptySet(), 0L)

class SyncCoordinatorTest {
    private val providers = SyncProvider.entries.associateWith { NoopRemote(it) }

    private fun coordinator(
        links: List<SyncLink>,
        signedIn: Set<SyncProvider> = SyncProvider.entries.toSet(),
        calls: MutableList<String> = ArrayList(),
        sync: (SyncLink) -> AppResult<SyncReport> = { Outcome.Ok(SyncReport(1, 2, 0)) },
    ) = SyncCoordinator(
        links = FakeLinks(links),
        providers = providers,
        isSignedIn = { it in signedIn },
        syncLink = { l, _ ->
            calls += "${l.provider.key}:${l.localId}"
            sync(l)
        },
        clock = FixedClock(),
    )

    @Test
    fun semuaTertaut_dijumlahkanPerLayanan() =
        runTest {
            val calls = ArrayList<String>()
            val summary =
                coordinator(
                    listOf(link("a", SyncProvider.Spotify), link("b", SyncProvider.Spotify), link("c", SyncProvider.YoutubeMusic)),
                    calls = calls,
                ).syncAll()
            assertEquals(3, calls.size)
            assertEquals(3, summary.addedToLocal)
            assertEquals(6, summary.addedToRemote)
            assertEquals(5_000L, summary.finishedAtMs)
            assertTrue(summary.results.all { it.status == ProviderSyncStatus.Done })
            assertFalse(summary.shouldRetry)
        }

    @Test
    fun tanpaTautan_tidakAdaYangDikerjakan() =
        runTest {
            val calls = ArrayList<String>()
            val summary = coordinator(emptyList(), calls = calls).syncAll()
            assertTrue(calls.isEmpty())
            assertTrue(summary.results.all { it.status == ProviderSyncStatus.NothingToDo })
        }

    @Test
    fun belumMasuk_tanpaPanggilanJaringan_layananLainTetapJalan() =
        runTest {
            val calls = ArrayList<String>()
            val summary =
                coordinator(
                    listOf(link("a", SyncProvider.Spotify), link("c", SyncProvider.YoutubeMusic)),
                    signedIn = setOf(SyncProvider.YoutubeMusic),
                    calls = calls,
                ).syncAll()
            assertEquals(listOf("ytmusic:c"), calls)
            assertEquals(listOf(SyncProvider.Spotify), summary.needsLogin)
            assertEquals(ProviderSyncStatus.Done, summary.results.first { it.provider == SyncProvider.YoutubeMusic }.status)
        }

    @Test
    fun sesiDitolak_menghentikanSisaTautanLayananItuSaja() =
        runTest {
            val calls = ArrayList<String>()
            val summary =
                coordinator(
                    listOf(link("a", SyncProvider.Spotify), link("b", SyncProvider.Spotify), link("c", SyncProvider.YoutubeMusic)),
                    calls = calls,
                    sync = { if (it.localId == "a") Outcome.Err(MvError.BadResponse("http_401")) else Outcome.Ok(SyncReport(0, 0, 0)) },
                ).syncAll()
            assertEquals(listOf("spotify:a", "ytmusic:c"), calls) // "b" dilewati
            assertEquals(listOf(SyncProvider.Spotify), summary.needsLogin)
            assertFalse(summary.shouldRetry) // sesi ditolak BUKAN alasan mencoba lagi
        }

    @Test
    fun permissionDeniedDariTokenDianggapButuhMasuk() =
        runTest {
            val summary =
                coordinator(listOf(link("a", SyncProvider.Spotify)), sync = { Outcome.Err(MvError.PermissionDenied) }).syncAll()
            assertEquals(listOf(SyncProvider.Spotify), summary.needsLogin)
        }

    @Test
    fun galatJaringan_berhentiUntukLayananItu_danMemintaUlang() =
        runTest {
            val calls = ArrayList<String>()
            val summary =
                coordinator(
                    listOf(link("a", SyncProvider.Spotify), link("b", SyncProvider.Spotify)),
                    calls = calls,
                    sync = { Outcome.Err(MvError.Network(timedOut = true)) },
                ).syncAll()
            assertEquals(1, calls.size)
            assertTrue(summary.shouldRetry)
            assertEquals(ProviderSyncStatus.NetworkError, summary.results.first { it.provider == SyncProvider.Spotify }.status)
        }

    @Test
    fun galatLain_padaSatuTautan_tidakMemblokirTautanBerikutnya() =
        runTest {
            val calls = ArrayList<String>()
            val summary =
                coordinator(
                    listOf(link("a", SyncProvider.Spotify), link("b", SyncProvider.Spotify)),
                    calls = calls,
                    sync = { if (it.localId == "a") Outcome.Err(MvError.BadResponse("not_json")) else Outcome.Ok(SyncReport(0, 3, 1)) },
                ).syncAll()
            assertEquals(2, calls.size)
            val r = summary.results.first { it.provider == SyncProvider.Spotify }
            assertEquals(ProviderSyncStatus.Failed, r.status)
            assertEquals(1, r.linksDone)
            assertEquals(3, r.addedToRemote)
            assertEquals(1, r.unmatched)
            assertFalse(summary.shouldRetry)
        }
}

class SyncPrefsTest {
    @Test
    fun bawaan_nyalaDanHanyaWifi() =
        runTest {
            val p = SyncPrefsStore(InMemoryKeyValueStore()).read()
            assertTrue(p.periodic)
            assertTrue(p.wifiOnly)
            assertEquals(DEFAULT_SYNC_INTERVAL_HOURS, p.intervalHours)
        }

    @Test
    fun tulisLaluBaca_danJedaDirapikanKePilihanSah() =
        runTest {
            val store = SyncPrefsStore(InMemoryKeyValueStore())
            store.write(SyncPrefs(periodic = true, intervalHours = 24, wifiOnly = false))
            assertEquals(SyncPrefs(true, 24, false), store.read())
            store.write(SyncPrefs(periodic = true, intervalHours = 1)) // 1 jam bukan pilihan -> 6
            assertEquals(6, store.read().intervalHours)
            store.write(SyncPrefs(periodic = true, intervalHours = 100))
            assertEquals(24, store.read().intervalHours)
        }

    @Test
    fun jejakStatus_tandaButuhMasukHidupSampaiBerhasil() =
        runTest {
            val status = SyncStatusStore(InMemoryKeyValueStore())
            assertNull(status.lastRunAtMs())
            fun summary(s: ProviderSyncStatus) =
                SyncRunSummary(listOf(ProviderSyncResult(SyncProvider.Spotify, s, 1, 0, 0, 0, 0)), 42L)
            status.record(summary(ProviderSyncStatus.NeedsLogin))
            assertTrue(status.needsLogin(SyncProvider.Spotify))
            status.record(summary(ProviderSyncStatus.NetworkError)) // jaringan tidak menghapus tanda
            assertTrue(status.needsLogin(SyncProvider.Spotify))
            status.record(summary(ProviderSyncStatus.Done))
            assertFalse(status.needsLogin(SyncProvider.Spotify))
            assertEquals(42L, status.lastRunAtMs())
        }
}
