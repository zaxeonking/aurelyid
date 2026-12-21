package com.musicverse.shared.home

import com.musicverse.shared.core.log.Logger
import com.musicverse.shared.core.log.NoOpLogSink
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.data.storage.InMemoryKeyValueStore
import com.musicverse.shared.domain.catalog.NewAlbumHit
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class HomeShelfStoreTest {
    private val source = FakeHomeSource()
    private val releases = ShelfDef("new-releases", "New", ShelfSource.Releases, ShelfLayout.Feature)

    private fun TestScope.newStore() =
        HomeShelfStore(
            scope = backgroundScope,
            service = HomeFeedService(source, HomeCache(InMemoryKeyValueStore(), HomeFakeClock())),
            logger = Logger("t", NoOpLogSink),
        )

    @Test
    fun unknownShelfIsIdle() =
        runTest {
            assertEquals(ShelfState.Idle, newStore().stateOf("x"))
        }

    @Test
    fun ensureLoadsOnceAndBecomesReady() =
        runTest {
            source.newReleases = Outcome.Ok(listOf(NewAlbumHit("1", "Album", "Artis", null)))
            val store = newStore()
            store.ensure(releases)
            assertEquals(ShelfState.Loading, store.stateOf(releases.id))
            store.ensure(releases) // sudah dimulai: tidak memuat lagi
            advanceUntilIdle()
            assertIs<ShelfState.Ready>(store.stateOf(releases.id))
            assertEquals(1, source.count("newReleases"))
        }

    @Test
    fun failedOrEmptyShelfBecomesEmptyAndIsNotRetried() =
        runTest {
            val store = newStore()
            store.ensure(releases)
            advanceUntilIdle()
            assertEquals(ShelfState.Empty, store.stateOf(releases.id))
            store.ensure(releases)
            advanceUntilIdle()
            assertEquals(1, source.count("newReleases"))
        }

    @Test
    fun resetForgetsEverythingAndAllowsReload() =
        runTest {
            source.newReleases = Outcome.Ok(listOf(NewAlbumHit("1", "Album", "Artis", null)))
            val store = newStore()
            store.ensure(releases)
            advanceUntilIdle()
            store.reset()
            assertEquals(ShelfState.Idle, store.stateOf(releases.id))
            store.ensure(releases)
            advanceUntilIdle()
            assertIs<ShelfState.Ready>(store.stateOf(releases.id))
        }
}
