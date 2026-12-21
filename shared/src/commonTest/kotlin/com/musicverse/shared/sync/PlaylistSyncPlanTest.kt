package com.musicverse.shared.sync

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PlaylistSyncPlanTest {
    private val a = t("A")
    private val b = t("B")
    private val c = t("C")

    @Test
    fun syncPertamaMenggabungDuaArah() {
        val plan = planPlaylistSync(listOf(a, b), listOf(r("rb", b), r("rc", c)), emptySet())
        assertEquals(listOf("rc"), plan.addToLocal.map { it.providerId })
        assertEquals(listOf(a.title), plan.addToRemote.map { it.title })
        assertTrue(TrackMatcher.ids(c).all { it in plan.nextBase })
    }

    @Test
    fun laguDihapusLokalTidakDihidupkanKembaliDanTidakDihapusDiRemote() {
        val base = TrackMatcher.ids(a) + TrackMatcher.ids(b)
        // A sudah dihapus pengguna di lokal; remote masih memegangnya.
        val plan = planPlaylistSync(listOf(b), listOf(r("ra", a), r("rb", b)), base)
        assertTrue(plan.addToLocal.isEmpty())
        assertTrue(plan.addToRemote.isEmpty())
    }

    @Test
    fun laguDihapusDiRemoteTidakDidorongUlang() {
        val base = TrackMatcher.ids(a) + TrackMatcher.ids(b)
        val plan = planPlaylistSync(listOf(a, b), listOf(r("rb", b)), base)
        assertTrue(plan.addToRemote.isEmpty())
    }

    @Test
    fun gandaDalamSatuSisiDibuang() {
        val plan = planPlaylistSync(emptyList(), listOf(r("1", a), r("2", a)), emptySet())
        assertEquals(1, plan.addToLocal.size)
    }

    @Test
    fun pullOnlyTidakMendorongDanPushOnlyTidakMenarik() {
        val pull = planPlaylistSync(listOf(a), listOf(r("rc", c)), emptySet(), SyncDirection.PullOnly)
        assertTrue(pull.addToRemote.isEmpty())
        assertEquals(1, pull.addToLocal.size)
        val push = planPlaylistSync(listOf(a), listOf(r("rc", c)), emptySet(), SyncDirection.PushOnly)
        assertTrue(push.addToLocal.isEmpty())
        assertEquals(1, push.addToRemote.size)
    }
}
