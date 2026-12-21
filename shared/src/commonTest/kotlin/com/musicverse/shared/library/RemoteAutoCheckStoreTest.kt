package com.musicverse.shared.library

import com.musicverse.shared.data.storage.InMemoryKeyValueStore
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RemoteAutoCheckStoreTest {
    @Test
    fun hanyaPertamaKaliTrue() =
        runTest {
            val store = RemoteAutoCheckStore(InMemoryKeyValueStore())
            assertTrue(store.markIfNew("ytmusic:PL1"))
            assertFalse(store.markIfNew("ytmusic:PL1"))
            assertTrue(store.markIfNew("spotify:PL1"))
        }

    @Test
    fun bertahanLintasInstance() =
        runTest {
            val kv = InMemoryKeyValueStore()
            assertTrue(RemoteAutoCheckStore(kv).markIfNew("ytmusic:PL1"))
            assertFalse(RemoteAutoCheckStore(kv).markIfNew("ytmusic:PL1"))
        }
}
