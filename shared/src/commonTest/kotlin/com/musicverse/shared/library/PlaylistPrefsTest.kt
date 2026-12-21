package com.musicverse.shared.library

import com.musicverse.shared.data.storage.InMemoryKeyValueStore
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PlaylistPrefsTest {
    @Test
    fun defaultsWhenMissingOrBroken() {
        assertEquals(PlaylistPrefs(), parsePlaylistPrefs(null))
        assertEquals(PlaylistPrefs(), parsePlaylistPrefs("bukan json"))
        assertEquals(PlaylistPrefs(), parsePlaylistPrefs("[1]"))
        assertEquals(PlaylistPrefs(), parsePlaylistPrefs("{}"))
    }

    @Test
    fun onlyRealBooleansCount() {
        // Legacy: `autoAddOpened === true`, `confirmMove !== false`.
        val p = parsePlaylistPrefs("""{"autoAddOpened":"true","confirmMove":"false"}""")
        assertEquals(false, p.autoAddOpened)
        assertEquals(true, p.confirmMove)
        val q = parsePlaylistPrefs("""{"autoAddOpened":true,"confirmMove":false}""")
        assertEquals(PlaylistPrefs(autoAddOpened = true, confirmMove = false), q)
    }

    @Test
    fun updateKeepsTheOtherFlagAndRoundTrips() =
        runTest {
            val store = PlaylistPrefsStore(InMemoryKeyValueStore())
            store.update { it.copy(autoAddOpened = true) }
            store.update { it.copy(confirmMove = false) }
            assertEquals(PlaylistPrefs(autoAddOpened = true, confirmMove = false), store.read())
            assertTrue(encodePlaylistPrefs(store.read()).contains("autoAddOpened"))
        }

    @Test
    fun togglesFlipOnlyTheirOwnFlag() {
        assertEquals(PlaylistPrefs(autoAddOpened = true, confirmMove = true), PlaylistPrefs().toggleAutoAdd())
        assertEquals(PlaylistPrefs(autoAddOpened = false, confirmMove = false), PlaylistPrefs().toggleConfirmMove())
        assertEquals(PlaylistPrefs(), PlaylistPrefs().toggleAutoAdd().toggleAutoAdd())
    }

    @Test
    fun toggleThroughTheStoreSurvivesARestart() =
        runTest {
            val kv = InMemoryKeyValueStore()
            PlaylistPrefsStore(kv).update { it.toggleAutoAdd() }
            // Instans baru di atas penyimpanan yang sama = proses baru; SearchModel membaca ini saat playlist termuat.
            assertEquals(true, PlaylistPrefsStore(kv).read().autoAddOpened)
        }
}
