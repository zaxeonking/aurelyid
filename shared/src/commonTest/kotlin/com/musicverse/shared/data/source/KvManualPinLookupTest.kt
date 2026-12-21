@file:Suppress("ktlint:standard:max-line-length")

package com.musicverse.shared.data.source

import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.data.storage.InMemoryKeyValueStore
import com.musicverse.shared.domain.source.ManualPick
import com.musicverse.shared.domain.source.SourceHit
import com.musicverse.shared.domain.source.WantedTrack
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class KvManualPinLookupTest {
    private class TickClock : Clock {
        var now = 1_000L

        override fun nowMs(): Long = now++
    }

    private val wanted = WantedTrack("Lagu", "Artis", 200)

    private fun pick(
        id: String = "vid1",
        duration: Double? = 201.0,
    ) = ManualPick(
        pluginId = "ytmusic",
        pluginName = "YouTube Music",
        hit = SourceHit(id, "Judul YT", "Artis YT", "Album", duration, "https://img.test/c.jpg"),
    )

    @Test
    fun readsLegacyJsonAndSkipsMalformedEntries() =
        runTest {
            val store = InMemoryKeyValueStore()
            store.set(
                MANUAL_PINS_KEY,
                """{
                  "lagu|artis":{"pick":{"id":"abc","pluginId":"ytvideo","pluginName":"YouTube","title":"T","artist":"A",
                    "album":"","durationSec":185,"cover":"https://i.test/x.jpg"},"at":1700000000000},
                  "rusak|x":{"pick":{"pluginId":"ytmusic","title":"T","artist":"A"},"at":1},
                  "bukan-objek":5,
                  "tanpa|pick":{"at":2}
                }""",
            )
            val pins = KvManualPinLookup(store, TickClock())

            val found = assertNotNull(pins.pinFor(wanted))
            assertEquals("ytvideo", found.pluginId)
            assertEquals("YouTube", found.pluginName)
            assertEquals("abc", found.hit.id)
            assertEquals(185.0, found.hit.durationSeconds)
            assertEquals("https://i.test/x.jpg", found.hit.coverUrl)
            assertNull(pins.pinFor(WantedTrack("Rusak", "X", null)))
            assertNull(pins.pinFor(WantedTrack("Tanpa", "Pick", null)))
        }

    @Test
    fun keyIsCaseInsensitiveLikeTheResolveCache() =
        runTest {
            val pins = KvManualPinLookup(InMemoryKeyValueStore(), TickClock())
            assertTrue(pins.pin(WantedTrack("LAGU", "ARTIS", 100), pick()))
            assertNotNull(pins.pinFor(WantedTrack("lagu", "artis", null)))
        }

    @Test
    fun pinRoundTripKeepsFieldsAndWritesLegacyShape() =
        runTest {
            val store = InMemoryKeyValueStore()
            val pins = KvManualPinLookup(store, TickClock())

            assertTrue(pins.pin(wanted, pick(duration = null)))

            val back = assertNotNull(pins.pinFor(wanted))
            assertEquals(pick(duration = null), back)
            val raw = Json.parseToJsonElement(store.get(MANUAL_PINS_KEY)!!).jsonObject
            val entry = raw.getValue("lagu|artis").jsonObject
            val stored = entry.getValue("pick").jsonObject
            assertEquals(JsonNull, stored.getValue("durationSec"))
            assertEquals(setOf("id", "title", "artist", "album", "durationSec", "cover", "pluginId", "pluginName"), stored.keys)
            assertTrue("at" in entry)
        }

    @Test
    fun pinningAgainReplacesAndForgetRemoves() =
        runTest {
            val pins = KvManualPinLookup(InMemoryKeyValueStore(), TickClock())
            pins.pin(wanted, pick("a"))
            pins.pin(wanted, pick("b"))
            assertEquals("b", pins.pinFor(wanted)?.hit?.id)

            pins.forget(wanted)
            assertNull(pins.pinFor(wanted))
            pins.forget(wanted) // tidak ada = tidak apa-apa
        }

    @Test
    fun corruptStoredDataMeansNoPinAndCanBeOverwritten() =
        runTest {
            val store = InMemoryKeyValueStore()
            store.set(MANUAL_PINS_KEY, "{bukan json")
            val pins = KvManualPinLookup(store, TickClock())
            assertNull(pins.pinFor(wanted))
            assertTrue(pins.pin(wanted, pick()))
            assertNotNull(pins.pinFor(wanted))

            store.set(MANUAL_PINS_KEY, "[1,2,3]")
            assertNull(pins.pinFor(wanted))
        }

    @Test
    fun keepsAtMost500PinsDroppingTheOldest() =
        runTest {
            val pins = KvManualPinLookup(InMemoryKeyValueStore(), TickClock())
            for (i in 1..501) pins.pin(WantedTrack("Lagu $i", "A", null), pick("v$i"))

            assertNull(pins.pinFor(WantedTrack("Lagu 1", "A", null)))
            assertNotNull(pins.pinFor(WantedTrack("Lagu 2", "A", null)))
            assertNotNull(pins.pinFor(WantedTrack("Lagu 501", "A", null)))
            assertFalse(pins.pinFor(WantedTrack("Lagu 1", "A", null)) != null)
        }
}
