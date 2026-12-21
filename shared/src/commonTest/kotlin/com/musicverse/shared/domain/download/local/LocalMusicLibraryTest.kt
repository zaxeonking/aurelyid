package com.musicverse.shared.domain.download.local

import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.data.dto.LocalAudioDto
import com.musicverse.shared.data.storage.InMemoryKeyValueStore
import com.musicverse.shared.domain.download.LocalScanStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class LocalMusicLibraryTest {
    private class FakeClock(
        var now: Long = 1_000_000L,
    ) : Clock {
        override fun nowMs(): Long = now
    }

    private class FakePermission(
        var granted: Boolean,
        var grantOnRequest: Boolean,
    ) : LocalAudioPermission {
        var requests = 0

        override fun isGranted() = granted

        override suspend fun request(): Boolean {
            requests++
            granted = grantOnRequest
            return granted
        }
    }

    private class FakeSource(
        var scanResult: Outcome<List<LocalAudioDto>, LocalScanError> = Outcome.Ok(emptyList()),
    ) : LocalAudioSource {
        var scans = 0
        var covers = 0
        var coverResult: Outcome<String?, LocalScanError> = Outcome.Ok("/cache/1.jpg")

        /** Bila diisi, `scan` menunggu di sini supaya pemindaian terlihat "sedang berjalan". */
        var gate: CompletableDeferred<Unit>? = null

        override suspend fun scan(): Outcome<List<LocalAudioDto>, LocalScanError> {
            scans++
            gate?.await()
            return scanResult
        }

        override suspend fun cover(id: String): Outcome<String?, LocalScanError> {
            covers++
            return coverResult
        }
    }

    private fun dto(
        id: String,
        title: String,
        artist: String = "",
        addedAt: Long = 0,
    ) = LocalAudioDto(id, title, artist, "", 200_000, 3_000_000, addedAt)

    private fun library(
        permission: FakePermission,
        source: FakeSource,
        clock: FakeClock = FakeClock(),
    ) = LocalMusicLibrary(
        permission = permission,
        source = source,
        store = InMemoryKeyValueStore(),
        clock = clock,
        scope = CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher()),
        textOrder = compareBy(String.CASE_INSENSITIVE_ORDER) { it },
    )

    @Test
    fun deniedWithoutAskDoesNotRequestAndClearsTracks() =
        runTest {
            val permission = FakePermission(granted = false, grantOnRequest = true)
            val lib = library(permission, FakeSource())
            lib.refresh(ask = false)
            assertEquals(LocalScanStatus.Denied, lib.state.value.status)
            assertEquals(0, permission.requests)
        }

    @Test
    fun askRequestsPermissionThenScansAndSorts() =
        runTest {
            val permission = FakePermission(granted = false, grantOnRequest = true)
            val source =
                FakeSource(
                    Outcome.Ok(
                        listOf(
                            dto("1", "b lagu"),
                            dto("2", "A lagu", artist = "z", addedAt = 5),
                            dto("3", "a LAGU", artist = "z", addedAt = 1),
                            dto("4", "bad id x", artist = "").copy(id = "x1"), // id tak valid: dibuang
                        ),
                    ),
                )
            val lib = library(permission, source)
            lib.refresh(ask = true)
            assertEquals(1, permission.requests)
            assertEquals(LocalScanStatus.Ready, lib.state.value.status)
            assertEquals(listOf("3", "2", "1"), lib.state.value.tracks.map { it.id })
            assertEquals(1_000_000L, lib.state.value.scannedAt)
        }

    @Test
    fun askRefusedKeepsDenied() =
        runTest {
            val permission = FakePermission(granted = false, grantOnRequest = false)
            val lib = library(permission, FakeSource())
            lib.refresh(ask = true)
            assertEquals(LocalScanStatus.Denied, lib.state.value.status)
            assertEquals(0, lib.state.value.tracks.size)
        }

    @Test
    fun screenOpenedAsksOnlyTheFirstTime() =
        runTest {
            val permission = FakePermission(granted = false, grantOnRequest = false)
            val lib = library(permission, FakeSource())
            lib.onScreenOpened()
            lib.onScreenOpened()
            assertEquals(1, permission.requests)
        }

    @Test
    fun concurrentRefreshesShareOneScan() =
        runTest {
            val source = FakeSource(Outcome.Ok(listOf(dto("1", "a"))))
            val lib = library(FakePermission(true, true), source)
            val gate = CompletableDeferred<Unit>()
            source.gate = gate
            val callers = List(5) { async(Dispatchers.Unconfined) { lib.refresh() } }
            assertEquals(1, source.scans) // lima pemanggil, satu pemindaian yang sedang menunggu
            gate.complete(Unit)
            callers.awaitAll()
            assertEquals(1, source.scans)
            lib.refresh()
            assertEquals(2, source.scans) // setelah done, panggilan baru memindai lagi
        }

    @Test
    fun resumeRescansOnlyAfterMinimumGap() =
        runTest {
            val clock = FakeClock(10_000)
            val source = FakeSource(Outcome.Ok(listOf(dto("1", "a"))))
            val lib = library(FakePermission(true, true), source, clock)
            lib.onAppResumed()
            assertEquals(1, source.scans)
            clock.now += 4_999
            lib.onAppResumed()
            assertEquals(1, source.scans)
            clock.now += 1
            lib.onAppResumed()
            assertEquals(2, source.scans)
        }

    @Test
    fun failedScanKeepsOldTracksAndReportsError() =
        runTest {
            val source = FakeSource(Outcome.Ok(listOf(dto("1", "a"))))
            val lib = library(FakePermission(true, true), source)
            lib.refresh()
            source.scanResult = Outcome.Err(LocalScanError.Failed)
            lib.refresh()
            assertEquals(LocalScanStatus.Error, lib.state.value.status)
            assertEquals(1, lib.state.value.tracks.size)
        }

    @Test
    fun permissionAndUnsupportedErrorsClearTracks() =
        runTest {
            val source = FakeSource(Outcome.Ok(listOf(dto("1", "a"))))
            val lib = library(FakePermission(true, true), source)
            lib.refresh()
            source.scanResult = Outcome.Err(LocalScanError.Permission)
            lib.refresh()
            assertEquals(LocalScanStatus.Denied, lib.state.value.status)
            assertEquals(0, lib.state.value.tracks.size)
            source.scanResult = Outcome.Err(LocalScanError.Unsupported)
            lib.refresh()
            assertEquals(LocalScanStatus.Unsupported, lib.state.value.status)
        }

    @Test
    fun findTrackScansWhenListIsEmpty() =
        runTest {
            val source = FakeSource(Outcome.Ok(listOf(dto("7", "tujuh"))))
            val lib = library(FakePermission(true, true), source)
            assertEquals("7", lib.findTrack("7")?.id)
            assertEquals(1, source.scans)
            assertNull(lib.findTrack("8"))
            assertEquals(2, source.scans)
        }

    @Test
    fun coverIsCachedIncludingNoCoverButNotTransientErrors() =
        runTest {
            val source = FakeSource()
            val lib = library(FakePermission(true, true), source)
            assertEquals("/cache/1.jpg", lib.coverOf("1"))
            assertEquals("/cache/1.jpg", lib.coverOf("1"))
            assertEquals(1, source.covers)
            source.coverResult = Outcome.Ok(null)
            assertNull(lib.coverOf("2"))
            assertNull(lib.coverOf("2"))
            assertEquals(2, source.covers)
            source.coverResult = Outcome.Err(LocalScanError.Failed)
            assertNull(lib.coverOf("3"))
            assertNull(lib.coverOf("3"))
            assertEquals(4, source.covers)
            assertNull(lib.coverOf("../etc")) // id tak valid tidak sampai ke sumber
            assertEquals(4, source.covers)
        }
}
