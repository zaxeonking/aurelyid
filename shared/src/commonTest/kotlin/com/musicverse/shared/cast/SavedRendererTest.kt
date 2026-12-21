package com.musicverse.shared.cast

import com.musicverse.shared.data.storage.InMemoryKeyValueStore
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

private const val SVC = "urn:schemas-upnp-org:service:AVTransport:1"
private val tv = RendererDevice("uuid:1", "TV Ruang Tamu", "http://192.168.1.5:49152/d.xml", "http://192.168.1.5:49152/ctl", SVC)

class SavedRendererTest {
    @Test
    fun roundTrip() = runTest {
        val store = SavedRendererStore(InMemoryKeyValueStore())
        assertNull(store.load())
        store.save(tv)
        assertEquals(tv, store.load())
        store.save(null)
        assertNull(store.load())
    }

    @Test
    fun brokenDataIsNull() {
        assertNull(parseSavedRenderer(null))
        assertNull(parseSavedRenderer("bukan json"))
        assertNull(parseSavedRenderer("[]"))
        assertNull(parseSavedRenderer("""{"id":"x"}"""))
    }

    @Test
    fun rejectsPublicOrMismatchedHosts() {
        assertNull(parseSavedRenderer(savedRendererText(tv.copy(location = "http://8.8.8.8/d.xml", avTransportControlUrl = "http://8.8.8.8/c"))))
        assertNull(parseSavedRenderer(savedRendererText(tv.copy(avTransportControlUrl = "http://192.168.1.6:1/ctl"))))
        assertNull(parseSavedRenderer(savedRendererText(tv.copy(location = "https://192.168.1.5/d.xml"))))
    }
}
