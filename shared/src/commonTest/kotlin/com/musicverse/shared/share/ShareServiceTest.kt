package com.musicverse.shared.share

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.data.storage.InMemoryKeyValueStore
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private class FakeBackend(
    override val mode: ShareMode,
    private val revokeResult: AppResult<Unit> = Outcome.Ok(Unit),
    private val updateResult: AppResult<Unit> = Outcome.Ok(Unit),
    private val owned: AppResult<List<ShareRecord>> = Outcome.Ok(emptyList()),
) : ShareBackend {
    var listed = 0
    var createdFor = mutableListOf<String>()

    var updated = mutableListOf<Triple<String, String, String>>()
    var created = 0
    var fetched = mutableListOf<String>()
    var revoked = mutableListOf<Pair<String, String>>()

    override suspend fun listOwned(): AppResult<List<ShareRecord>> {
        listed++
        return owned
    }

    override suspend fun create(playlist: SharedPlaylist, playlistId: String): AppResult<ShareReceipt> {
        created++
        createdFor += playlistId
        return Outcome.Ok(ShareReceipt("${mode.prefix}7k2mq9xz${"pqrstuvw"[created - 1]}", "token-$created"))
    }

    override suspend fun fetch(code: String): AppResult<SharedPlaylist> {
        fetched += code
        return Outcome.Ok(SharedPlaylist("J", listOf(SharedTrack("T", "", "", null, null, null, null, null))))
    }

    override suspend fun update(code: String, manageToken: String, playlist: SharedPlaylist): AppResult<Unit> {
        updated += Triple(code, manageToken, playlist.title)
        return updateResult
    }

    override suspend fun revoke(code: String, manageToken: String): AppResult<Unit> {
        revoked += code to manageToken
        return revokeResult
    }
}

class ShareServiceTest {
    private val playlist = SharedPlaylist("J", listOf(SharedTrack("T", "", "", null, null, null, null, null)))

    private fun service(
        anon: ShareBackend?,
        account: ShareBackend?,
        loggedIn: Boolean,
        store: InMemoryKeyValueStore = InMemoryKeyValueStore(),
    ) = ShareService(anon, account, { loggedIn }, ShareReceiptStore(store), { 1_000L })

    @Test
    fun belumLoginMemakaiDatabaseTanpaAkun() = runTest {
        val anon = FakeBackend(ShareMode.Anonymous)
        val acc = FakeBackend(ShareMode.Account)
        val result = service(anon, acc, loggedIn = false).share(playlist)
        val link = (result as Outcome.Ok).value
        assertEquals(ShareMode.Anonymous, link.mode)
        assertEquals(1, anon.created)
        assertEquals(0, acc.created)
    }

    @Test
    fun sudahLoginMemakaiDatabaseLogin() = runTest {
        val anon = FakeBackend(ShareMode.Anonymous)
        val acc = FakeBackend(ShareMode.Account)
        val link = (service(anon, acc, loggedIn = true).share(playlist) as Outcome.Ok).value
        assertEquals(ShareMode.Account, link.mode)
        assertEquals(1, acc.created)
    }

    @Test
    fun loginTapiDatabaseLoginBelumAdaJatuhKeTanpaAkun() = runTest {
        val anon = FakeBackend(ShareMode.Anonymous)
        val link = (service(anon, null, loggedIn = true).share(playlist) as Outcome.Ok).value
        assertEquals(ShareMode.Anonymous, link.mode)
    }

    @Test
    fun tanpaKonfigurasiMengembalikanUnsupported() = runTest {
        val result = service(null, null, loggedIn = false).share(playlist)
        assertEquals(Outcome.Err(MvError.Unsupported), result)
    }

    @Test
    fun membukaTautanMemilihDatabaseDariAwalanKode() = runTest {
        val anon = FakeBackend(ShareMode.Anonymous)
        val acc = FakeBackend(ShareMode.Account)
        val svc = service(anon, acc, loggedIn = false)
        svc.open("a7k2mq9xzp")
        svc.open("u7k2mq9xzp")
        assertEquals(listOf("a7k2mq9xzp"), anon.fetched)
        assertEquals(listOf("u7k2mq9xzp"), acc.fetched)
    }

    @Test
    fun kodeTidakSahTidakMenyentuhDatabase() = runTest {
        val anon = FakeBackend(ShareMode.Anonymous)
        val result = service(anon, null, loggedIn = false).open("bukan-kode")
        assertTrue(result is Outcome.Err)
        assertTrue(anon.fetched.isEmpty())
    }

    @Test
    fun tokenKelolaDisimpanDanDipakaiMencabut() = runTest {
        val anon = FakeBackend(ShareMode.Anonymous)
        val svc = service(anon, null, loggedIn = false)
        val code = ((svc.share(playlist)) as Outcome.Ok).value.code
        assertTrue(svc.canManage(code))
        svc.revoke(code)
        assertEquals(listOf(code to "token-1"), anon.revoked)
        assertFalse(svc.canManage(code))
    }

    @Test
    fun mencabutTautanOrangLainDitolakTanpaMenyentuhServer() = runTest {
        val anon = FakeBackend(ShareMode.Anonymous)
        val result = service(anon, null, loggedIn = false).revoke("a7k2mq9xzp")
        assertEquals(Outcome.Err(MvError.BadResponse(ShareErrors.FORBIDDEN)), result)
        assertTrue(anon.revoked.isEmpty())
    }

    @Test
    fun catatanLokalDihapusBilaServerMenjawabForbiddenAtauNotFound() = runTest {
        val anon = FakeBackend(ShareMode.Anonymous, Outcome.Err(MvError.BadResponse(ShareErrors.NOT_FOUND)))
        val svc = service(anon, null, loggedIn = false)
        val code = (svc.share(playlist) as Outcome.Ok).value.code
        svc.revoke(code)
        assertFalse(svc.canManage(code))
    }

    @Test
    fun catatanLokalTetapBilaJaringanGagal() = runTest {
        val anon = FakeBackend(ShareMode.Anonymous, Outcome.Err(MvError.Network(false)))
        val svc = service(anon, null, loggedIn = false)
        val code = (svc.share(playlist) as Outcome.Ok).value.code
        svc.revoke(code)
        assertTrue(svc.canManage(code))
    }

    @Test
    fun tautanDicatatDenganIdPlaylistDanBisaDicariLagi() = runTest {
        val anon = FakeBackend(ShareMode.Anonymous)
        val svc = service(anon, null, loggedIn = false)
        val code = (svc.share(playlist, playlistId = "pl-1") as Outcome.Ok).value.code
        assertEquals(code, svc.recordFor("pl-1")?.code)
        assertEquals(null, svc.recordFor("pl-lain"))
        assertEquals(null, svc.recordFor(""))
        assertEquals(ShareMode.Anonymous, svc.linkOf(code).mode)
        assertEquals(shareWebUrl(code), svc.linkOf(code).webUrl)
    }

    @Test
    fun tautanTanpaIdPlaylistTidakCocokDenganPlaylistMana() = runTest {
        val svc = service(FakeBackend(ShareMode.Anonymous), null, loggedIn = false)
        svc.share(playlist)
        assertEquals(null, svc.recordFor("pl-1"))
    }

    @Test
    fun memperbaruiTautanMemakaiTokenKelola() = runTest {
        val anon = FakeBackend(ShareMode.Anonymous)
        val svc = service(anon, null, loggedIn = false)
        val code = (svc.share(playlist, "pl-1") as Outcome.Ok).value.code
        val renamed = playlist.copy(title = "Baru")
        assertTrue(svc.update(code, renamed) is Outcome.Ok)
        assertEquals(listOf(Triple(code, "token-1", "Baru")), anon.updated)
        assertEquals("Baru", svc.recordFor("pl-1")?.title)
    }

    @Test
    fun memperbaruiTautanYangSudahMatiMenghapusCatatan() = runTest {
        val anon = FakeBackend(ShareMode.Anonymous, updateResult = Outcome.Err(MvError.BadResponse(ShareErrors.NOT_FOUND)))
        val svc = service(anon, null, loggedIn = false)
        val code = (svc.share(playlist, "pl-1") as Outcome.Ok).value.code
        assertTrue(svc.update(code, playlist) is Outcome.Err)
        assertFalse(svc.canManage(code))
    }

    @Test
    fun jaringanGagalSaatMemperbaruiMenyisakanCatatan() = runTest {
        val anon = FakeBackend(ShareMode.Anonymous, updateResult = Outcome.Err(MvError.Network(false)))
        val svc = service(anon, null, loggedIn = false)
        val code = (svc.share(playlist, "pl-1") as Outcome.Ok).value.code
        svc.update(code, playlist)
        assertTrue(svc.canManage(code))
    }

    @Test
    fun catatanLamaTanpaPidTetapTerbaca() = runTest {
        val kv = InMemoryKeyValueStore()
        kv.set("mv2:shareReceipts:v1", """[{"code":"a7k2mq9xzp","token":"t","title":"Lama","at":5}]""")
        val rec = ShareReceiptStore(kv).all().single()
        assertEquals("", rec.playlistId)
        assertEquals("Lama", rec.title)
    }

    @Test
    fun hapusPlaylistMenghapusDataBagikannyaDiDatabase() = runTest {
        val anon = FakeBackend(ShareMode.Anonymous)
        val svc = service(anon, null, loggedIn = false)
        val code = (svc.share(playlist, "pl-1") as Outcome.Ok).value.code
        val other = (svc.share(playlist, "pl-2") as Outcome.Ok).value.code
        svc.removeForPlaylists(listOf("pl-1"))
        assertEquals(listOf(code), anon.revoked.map { it.first })
        assertFalse(svc.canManage(code))
        assertTrue(svc.canManage(other))
    }

    @Test
    fun hapusPlaylistTidakMenyentuhTautanLagu() = runTest {
        val anon = FakeBackend(ShareMode.Anonymous)
        val svc = service(anon, null, loggedIn = false)
        svc.share(playlist, "song:abc")
        svc.removeForPlaylists(listOf("song:abc"))
        assertTrue(anon.revoked.isEmpty())
    }

    @Test
    fun sapuYatimMenghapusYangPlaylistnyaSudahTidakAda() = runTest {
        val anon = FakeBackend(ShareMode.Anonymous)
        val svc = service(anon, null, loggedIn = false)
        val gone = (svc.share(playlist, "pl-gone") as Outcome.Ok).value.code
        val kept = (svc.share(playlist, "pl-kept") as Outcome.Ok).value.code
        val song = (svc.share(playlist, "song:x") as Outcome.Ok).value.code
        svc.sweepOrphans(setOf("pl-kept"))
        assertEquals(listOf(gone), anon.revoked.map { it.first })
        assertTrue(svc.canManage(kept))
        assertTrue(svc.canManage(song))
    }

    @Test
    fun sapuYatimDenganDaftarKosongTidakMenghapusApaPun() = runTest {
        val anon = FakeBackend(ShareMode.Anonymous)
        val svc = service(anon, null, loggedIn = false)
        svc.share(playlist, "pl-1")
        svc.sweepOrphans(emptySet())
        assertTrue(anon.revoked.isEmpty())
    }

    @Test
    fun gagalMenghapusDiServerMembuatCatatanTetaAdaUntukDicobaLagi() = runTest {
        val anon = FakeBackend(ShareMode.Anonymous, Outcome.Err(MvError.Unsupported))
        val svc = service(anon, null, loggedIn = false)
        val code = (svc.share(playlist, "pl-1") as Outcome.Ok).value.code
        svc.removeForPlaylists(listOf("pl-1"))
        assertTrue(svc.canManage(code))
    }

    @Test
    fun tautanAkunBisaDikelolaDariPerangkatLainTanpaCatatan() = runTest {
        val acc = FakeBackend(ShareMode.Account)
        val svc = service(null, acc, loggedIn = true) // store kosong = perangkat lain
        val code = "u7k2mq9xzp"
        assertTrue(svc.canManage(code))
        svc.update(code, playlist)
        svc.revoke(code)
        assertEquals(listOf(Triple(code, ACCOUNT_TOKEN, "J")), acc.updated)
        assertEquals(listOf(code to ACCOUNT_TOKEN), acc.revoked)
    }

    @Test
    fun tautanAkunTanpaLoginDanTanpaCatatanDitolakTanpaMenyentuhServer() = runTest {
        val acc = FakeBackend(ShareMode.Account)
        val svc = service(null, acc, loggedIn = false)
        assertFalse(svc.canManage("u7k2mq9xzp"))
        assertEquals(Outcome.Err(MvError.BadResponse(ShareErrors.FORBIDDEN)), svc.revoke("u7k2mq9xzp"))
        assertTrue(acc.revoked.isEmpty())
    }

    @Test
    fun keluarAkunTidakMenghapusCatatanTautanAkun() = runTest {
        val acc = FakeBackend(ShareMode.Account, revokeResult = Outcome.Err(MvError.BadResponse("http_401")))
        val store = InMemoryKeyValueStore()
        val code = (service(null, acc, loggedIn = true, store = store).share(playlist) as Outcome.Ok).value.code
        val after = service(null, acc, loggedIn = false, store = store)
        after.revoke(code)
        assertTrue(after.canManage(code))
    }

    @Test
    fun tautanTanpaAkunTetapButuhCatatanWalauSudahLogin() = runTest {
        val anon = FakeBackend(ShareMode.Anonymous)
        val svc = service(anon, FakeBackend(ShareMode.Account), loggedIn = true)
        assertFalse(svc.canManage("a7k2mq9xzp"))
        assertEquals(Outcome.Err(MvError.BadResponse(ShareErrors.FORBIDDEN)), svc.revoke("a7k2mq9xzp"))
    }

    private fun remote(code: String, pid: String, at: Long = 10L, title: String = "Jauh") =
        ShareRecord(code, ACCOUNT_TOKEN, title, at, pid)

    @Test
    fun idPlaylistDiteruskanKeBackend() = runTest {
        val acc = FakeBackend(ShareMode.Account)
        service(null, acc, loggedIn = true).share(playlist, "pl-1")
        assertEquals(listOf("pl-1"), acc.createdFor)
    }

    @Test
    fun hpBaruMenemukanTautanLamaDanTidakMembuatKembar() = runTest {
        val acc = FakeBackend(ShareMode.Account, owned = Outcome.Ok(listOf(remote("u7k2mq9xzp", "pl-1"))))
        val svc = service(null, acc, loggedIn = true) // store kosong = HP baru
        val link = (svc.share(playlist, "pl-1") as Outcome.Ok).value
        assertEquals("u7k2mq9xzp", link.code)
        assertEquals(0, acc.created)
        assertEquals(listOf(Triple("u7k2mq9xzp", ACCOUNT_TOKEN, "J")), acc.updated)
    }

    @Test
    fun recordForOrPullMenarikSekaliLaluDiingat() = runTest {
        val acc = FakeBackend(ShareMode.Account, owned = Outcome.Ok(listOf(remote("u7k2mq9xzp", "pl-1"))))
        val svc = service(null, acc, loggedIn = true)
        assertEquals("u7k2mq9xzp", svc.recordForOrPull("pl-1")?.code)
        assertEquals(null, svc.recordForOrPull("pl-lain"))
        assertEquals(1, acc.listed)
    }

    @Test
    fun tanpaLoginTidakMenariksamaSekali() = runTest {
        val acc = FakeBackend(ShareMode.Account, owned = Outcome.Ok(listOf(remote("u7k2mq9xzp", "pl-1"))))
        val svc = service(null, acc, loggedIn = false)
        assertEquals(null, svc.recordForOrPull("pl-1"))
        assertEquals(0, acc.listed)
    }

    @Test
    fun gagalMenarikDicobaLagiLainKali() = runTest {
        val acc = FakeBackend(ShareMode.Account, owned = Outcome.Err(MvError.Network(false)))
        val svc = service(null, acc, loggedIn = true)
        assertEquals(null, svc.recordForOrPull("pl-1"))
        assertEquals(null, svc.recordForOrPull("pl-1"))
        assertEquals(2, acc.listed)
    }

    @Test
    fun galatJaringanSaatMembagikanTidakMembuatTautanKembar() = runTest {
        val acc =
            FakeBackend(
                ShareMode.Account,
                updateResult = Outcome.Err(MvError.Network(false)),
                owned = Outcome.Ok(listOf(remote("u7k2mq9xzp", "pl-1"))),
            )
        val result = service(null, acc, loggedIn = true).share(playlist, "pl-1")
        assertTrue(result is Outcome.Err)
        assertEquals(0, acc.created)
    }

    @Test
    fun tautanLamaYangSudahMatiDiganti() = runTest {
        val acc =
            FakeBackend(
                ShareMode.Account,
                updateResult = Outcome.Err(MvError.BadResponse(ShareErrors.NOT_FOUND)),
                owned = Outcome.Ok(listOf(remote("u2k2mq9xzp", "pl-1"))),
            )
        val link = (service(null, acc, loggedIn = true).share(playlist, "pl-1") as Outcome.Ok).value
        assertEquals(1, acc.created)
        assertTrue(link.code != "u2k2mq9xzp")
    }

    @Test
    fun catatanDariAkunDitandaiPulledDanDilewatiPenyapuYatim() = runTest {
        val acc = FakeBackend(ShareMode.Account, owned = Outcome.Ok(listOf(remote("u7k2mq9xzp", "pl-belum-sinkron"))))
        val svc = service(null, acc, loggedIn = true)
        assertTrue(svc.recordForOrPull("pl-belum-sinkron")!!.pulled)
        svc.sweepOrphans(setOf("pl-lain"))
        assertTrue(acc.revoked.isEmpty())
        assertTrue(svc.canManage("u7k2mq9xzp"))
    }

    @Test
    fun berhasilMemperbaruiDariPerangkatIniMelepasTandaPulled() = runTest {
        val acc = FakeBackend(ShareMode.Account, owned = Outcome.Ok(listOf(remote("u7k2mq9xzp", "pl-1"))))
        val svc = service(null, acc, loggedIn = true)
        assertTrue(svc.recordForOrPull("pl-1")!!.pulled)
        svc.update("u7k2mq9xzp", playlist)
        assertFalse(svc.recordFor("pl-1")!!.pulled)
    }

    @Test
    fun menghapusPlaylistDiHpBaruTetapMencabutTautanYangDitarik() = runTest {
        val acc = FakeBackend(ShareMode.Account, owned = Outcome.Ok(listOf(remote("u7k2mq9xzp", "pl-1"))))
        val svc = service(null, acc, loggedIn = true)
        svc.pullOwned()
        svc.removeForPlaylists(listOf("pl-1"))
        assertEquals(listOf("u7k2mq9xzp" to ACCOUNT_TOKEN), acc.revoked)
    }

    @Test
    fun tautanYangDicabutDiHpLainDibuangDariCatatanLokal() = runTest {
        val store = InMemoryKeyValueStore()
        val first = FakeBackend(ShareMode.Account, owned = Outcome.Ok(listOf(remote("u7k2mq9xzp", "pl-1"))))
        service(null, first, loggedIn = true, store = store).pullOwned()
        val second = FakeBackend(ShareMode.Account, owned = Outcome.Ok(emptyList()))
        val svc = service(null, second, loggedIn = true, store = store)
        svc.pullOwned()
        assertEquals(null, svc.recordFor("pl-1"))
    }

    @Test
    fun daftarTerpotongBatasTidakMembuangCatatanLokal() = runTest {
        val store = InMemoryKeyValueStore()
        service(null, FakeBackend(ShareMode.Account, owned = Outcome.Ok(listOf(remote("u7k2mq9xzp", "pl-1", at = 100_000L)))), true, store).pullOwned()
        val alphabet = "23456789abcdefghjkmnpqrstuvwxyz"
        val full = (0 until OWNED_LIST_LIMIT).map { remote("u7k2mq9x" + alphabet[it / 31] + alphabet[it % 31], "pl-x$it", at = 100L + it) }
        val svc = service(null, FakeBackend(ShareMode.Account, owned = Outcome.Ok(full)), true, store)
        svc.pullOwned()
        assertEquals("u7k2mq9xzp", svc.recordFor("pl-1")?.code)
    }

    @Test
    fun tautanTanpaAkunTidakPernahDibuangOlehPenarikan() = runTest {
        val store = InMemoryKeyValueStore()
        val anon = FakeBackend(ShareMode.Anonymous)
        val svc = service(anon, FakeBackend(ShareMode.Account), loggedIn = false, store = store)
        val code = (svc.share(playlist, "pl-1") as Outcome.Ok).value.code
        ShareReceiptStore(store).mergeOwned(emptyList(), prune = true)
        assertEquals(code, svc.recordFor("pl-1")?.code)
    }

    @Test
    fun penandaPulledTersimanDanCatatanLamaDianggapBukanPulled() = runTest {
        val kv = InMemoryKeyValueStore()
        val store = ShareReceiptStore(kv)
        store.put(ShareRecord("u7k2mq9xzp", ACCOUNT_TOKEN, "A", 1L, "pl-1", pulled = true))
        assertTrue(ShareReceiptStore(kv).all().single().pulled)
        kv.set("mv2:shareReceipts:v1", """[{"code":"a7k2mq9xzp","token":"t","title":"Lama","at":5}]""")
        assertFalse(ShareReceiptStore(kv).all().single().pulled)
    }
}
