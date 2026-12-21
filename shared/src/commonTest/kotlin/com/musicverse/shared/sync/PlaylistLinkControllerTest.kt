package com.musicverse.shared.sync

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.domain.playlist.UserPlaylist
import com.musicverse.shared.domain.track.Track
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class LnkClock : Clock {
    override fun nowMs() = 9_000L
}

private class LnkLinks : SyncLinkStore {
    val rows = LinkedHashMap<String, SyncLink>()

    private fun key(
        localId: String,
        provider: SyncProvider,
    ) = "$localId|${provider.key}"

    override suspend fun links() = rows.values.toList()

    override suspend fun link(
        localId: String,
        provider: SyncProvider,
    ) = rows[key(localId, provider)]

    override suspend fun save(link: SyncLink) {
        rows[key(link.localId, link.provider)] = link
    }

    override suspend fun delete(
        localId: String,
        provider: SyncProvider,
    ) {
        rows.remove(key(localId, provider))
    }
}

private class LnkLocal(
    private val playlists: MutableMap<String, UserPlaylist>,
) : SyncLocalStore {
    override suspend fun playlist(localId: String) = playlists[localId]

    override suspend fun createPlaylist(name: String): AppResult<String> = Outcome.Ok("new")

    override suspend fun addTracks(
        localId: String,
        tracks: List<Track>,
    ): AppResult<Unit> = Outcome.Ok(Unit)
}

private class LnkRemote(
    override val provider: SyncProvider,
    var listResult: AppResult<List<RemotePlaylistRef>> = Outcome.Ok(emptyList()),
    var remoteTracks: List<RemoteTrack> = emptyList(),
    var tracksResult: AppResult<List<RemoteTrack>>? = null,
) : RemoteLibraryProvider {
    var created = 0
    var listCalls = 0

    override suspend fun listPlaylists(): AppResult<List<RemotePlaylistRef>> {
        listCalls++
        return listResult
    }

    override suspend fun playlistTracks(playlistId: String): AppResult<List<RemoteTrack>> = tracksResult ?: Outcome.Ok(remoteTracks)

    override suspend fun createPlaylist(name: String): AppResult<RemotePlaylistRef> {
        created++
        return Outcome.Ok(RemotePlaylistRef("remote-$created", name, 0))
    }

    override suspend fun addTracks(
        playlistId: String,
        providerIds: List<String>,
    ): AppResult<Unit> = Outcome.Ok(Unit)

    override suspend fun searchCandidates(track: Track): AppResult<List<RemoteTrack>> = Outcome.Ok(emptyList())
}

class PlaylistLinkControllerTest {
    private val store = LnkLinks()
    private val remote = LnkRemote(SyncProvider.Spotify)
    private val playlist = UserPlaylist("my-a", "Favorit", 1L, 1L, listOf(t("Satu"), t("Dua")))
    private val local = LnkLocal(mutableMapOf(playlist.id to playlist))
    private val engine = PlaylistSyncEngine(local, store, LnkClock())
    private var signedIn = setOf(SyncProvider.Spotify)
    private val providers = mapOf<SyncProvider, RemoteLibraryProvider>(SyncProvider.Spotify to remote)

    private val coordinator =
        SyncCoordinator(
            links = store,
            providers = providers,
            isSignedIn = { it in signedIn },
            syncLink = engine::sync,
            clock = LnkClock(),
        )

    private fun controller() =
        PlaylistLinkController(engine, store, providers, { it in signedIn }, coordinator)

    @Test
    fun ekspor_membuatPlaylistRemoteDanMenyimpanTautan() =
        runTest {
            val result = controller().exportNew("my-a", SyncProvider.Spotify)
            val ok = assertIs<LinkResult.Ok<SyncReport>>(result)
            // Lagu uji tanpa ID layanan dan tanpa kandidat pencarian: keduanya "tak ketemu", bukan galat.
            assertEquals(2, ok.value.unmatched)
            val saved = store.link("my-a", SyncProvider.Spotify)
            assertEquals("remote-1", saved?.remoteId)
            assertEquals("Favorit", saved?.remoteName)
            assertEquals(9_000L, saved?.lastSyncedAt)
        }

    @Test
    fun belumMasuk_tanpaPanggilanJaringanDanTanpaTautan() =
        runTest {
            signedIn = emptySet()
            assertEquals(LinkResult.NeedsLogin, controller().exportNew("my-a", SyncProvider.Spotify))
            assertEquals(LinkResult.NeedsLogin, controller().remotePlaylists(SyncProvider.Spotify))
            assertEquals(0, remote.created)
            assertEquals(0, remote.listCalls)
            assertTrue(store.rows.isEmpty())
        }

    @Test
    fun sudahTertaut_ditolak_tidakMembuatPlaylistRemoteKedua() =
        runTest {
            val c = controller()
            assertIs<LinkResult.Ok<SyncReport>>(c.exportNew("my-a", SyncProvider.Spotify))
            assertEquals(LinkResult.AlreadyLinked, c.exportNew("my-a", SyncProvider.Spotify))
            assertEquals(
                LinkResult.AlreadyLinked,
                c.linkExisting("my-a", SyncProvider.Spotify, RemotePlaylistRef("x", "X", 1)),
            )
            assertEquals(1, remote.created)
            assertEquals("remote-1", store.link("my-a", SyncProvider.Spotify)?.remoteId)
        }

    @Test
    fun tautkanKePlaylistYangAda_memakaiIdDanNamaRemote() =
        runTest {
            val ref = RemotePlaylistRef("pl-9", "Gym", 12)
            assertIs<LinkResult.Ok<SyncReport>>(controller().linkExisting("my-a", SyncProvider.Spotify, ref))
            val saved = store.link("my-a", SyncProvider.Spotify)
            assertEquals("pl-9", saved?.remoteId)
            assertEquals("Gym", saved?.remoteName)
            assertEquals(0, remote.created)
        }

    @Test
    fun daftarRemote_galatDipetakan() =
        runTest {
            remote.listResult = Outcome.Err(MvError.Network(timedOut = false))
            assertEquals(LinkResult.Network, controller().remotePlaylists(SyncProvider.Spotify))
            remote.listResult = Outcome.Err(MvError.BadResponse("http_401"))
            assertEquals(LinkResult.NeedsLogin, controller().remotePlaylists(SyncProvider.Spotify))
            remote.listResult = Outcome.Err(MvError.BadResponse("parse"))
            assertEquals(LinkResult.Failed, controller().remotePlaylists(SyncProvider.Spotify))
            remote.listResult = Outcome.Err(MvError.Cancelled)
            assertEquals(LinkResult.Cancelled, controller().remotePlaylists(SyncProvider.Spotify))
            remote.listResult = Outcome.Ok(listOf(RemotePlaylistRef("1", "A", 3)))
            assertEquals(listOf("A"), (controller().remotePlaylists(SyncProvider.Spotify) as LinkResult.Ok).value.map { it.name })
        }

    @Test
    fun layananTakDikenal_gagalTanpaMenyentuhApaPun() =
        runTest {
            assertEquals(LinkResult.Failed, controller().exportNew("my-a", SyncProvider.YoutubeMusic))
            assertTrue(store.rows.isEmpty())
        }

    @Test
    fun lepasTautan_hanyaMenghapusBarisTautan() =
        runTest {
            val c = controller()
            c.exportNew("my-a", SyncProvider.Spotify)
            assertEquals(1, c.linksOf("my-a").size)
            c.unlink("my-a", SyncProvider.Spotify)
            assertTrue(c.linksOf("my-a").isEmpty())
            assertNull(store.link("my-a", SyncProvider.Spotify))
            assertEquals(playlist, local.playlist("my-a"))
        }

    @Test
    fun playlistLokalDihapus_tautanYatimDibuangSaatSinkron_bukanGalat() =
        runTest {
            controller().exportNew("my-a", SyncProvider.Spotify)
            // Playlist lokal dihapus pengguna: mesin berikut tidak lagi menemukannya.
            val emptyLocal = LnkLocal(mutableMapOf())
            val orphanEngine = PlaylistSyncEngine(emptyLocal, store, LnkClock())
            val sc =
                SyncCoordinator(store, providers, { true }, orphanEngine::sync, LnkClock())
            val summary = sc.syncAll()
            assertTrue(store.rows.isEmpty())
            assertTrue(summary.results.none { it.status == ProviderSyncStatus.Failed })
        }

    @Test
    fun sinkronPertamaGagal_tautanTetapTersimpan_tidakAdaPlaylistRemoteYatim() =
        runTest {
            remote.tracksResult = Outcome.Err(MvError.BadResponse("http_400"))
            val c = controller()
            assertEquals(LinkResult.Failed, c.exportNew("my-a", SyncProvider.Spotify))
            assertEquals("remote-1", store.link("my-a", SyncProvider.Spotify)?.remoteId)
            // Percobaan ulang ditolak, bukan membuat playlist remote kedua.
            assertEquals(LinkResult.AlreadyLinked, c.exportNew("my-a", SyncProvider.Spotify))
            assertEquals(1, remote.created)
        }

    @Test
    fun galatDicatatSebagaiKodePendek_dihapusDiOperasiBerikutnya() =
        runTest {
            val c = controller()
            remote.tracksResult = Outcome.Err(MvError.BadResponse("http_400"))
            assertEquals(LinkResult.Failed, c.exportNew("my-a", SyncProvider.Spotify))
            assertEquals("http_400", c.lastFailure)
            remote.listResult = Outcome.Ok(emptyList())
            c.remotePlaylists(SyncProvider.Spotify)
            assertNull(c.lastFailure)
        }
}
