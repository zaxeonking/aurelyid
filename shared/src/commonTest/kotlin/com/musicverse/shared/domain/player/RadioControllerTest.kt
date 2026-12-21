package com.musicverse.shared.domain.player

import com.musicverse.shared.domain.track.Track
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest

class RadioControllerTest {
    private val log = List(30) { trackBy(100 + it, "Penyanyi$it") }

    private class Rig(
        scope: TestScope,
        log: List<Track>,
        auto: Boolean = true,
    ) {
        val events = mutableListOf<PlayerEvent>()
        var nothingFound = 0
        val controller =
            RadioController(
                scope = scope,
                finder = RadioFinder(null, { log }, Random(1)),
                dispatch = { events += it },
                autoEnabled = { auto },
                onNothingFound = { nothingFound++ },
            )
    }

    private fun snap(
        queue: List<Track>,
        index: Int? = 0,
        repeat: RepeatMode = RepeatMode.Off,
        stopAfter: Boolean = false,
        status: PlaybackStatus = PlaybackStatus.Playing,
    ) = PlayerSnapshot(
        PlaybackState(status, index?.let { queue.getOrNull(it) }, queue, index),
        PlayerQueueState(repeat = repeat, stopAfterTrack = stopAfter),
    )

    private fun added(rig: Rig) = rig.events.filterIsInstance<UserAction.AddToQueue>()

    @Test
    fun nearlyEmptyQueueIsRefilledAtTheEnd() =
        runTest {
            val rig = Rig(this, log)
            rig.controller.onSnapshot(snap(tracks(3)))
            advanceUntilIdle()
            val adds = added(rig)
            assertEquals(RadioPolicy.BATCH, adds.size)
            assertTrue(adds.all { it.position == QueuePosition.End && it.fromSearch })
        }

    @Test
    fun longQueueDoesNothing() =
        runTest {
            val rig = Rig(this, log)
            rig.controller.onSnapshot(snap(tracks(20))) // 19 tersisa > 12
            advanceUntilIdle()
            assertTrue(rig.events.isEmpty())
        }

    @Test
    fun statusChangesDoNotRetrigger() =
        runTest {
            val rig = Rig(this, emptyList(), auto = false)
            val q = tracks(3)
            rig.controller.beginRadio(q[0])
            rig.controller.onSnapshot(snap(q))
            advanceUntilIdle()
            assertEquals(1, rig.nothingFound)
            rig.controller.onSnapshot(snap(q, status = PlaybackStatus.Paused)) // bukan masukan efek
            advanceUntilIdle()
            assertEquals(1, rig.nothingFound)
            rig.controller.onSnapshot(snap(q, repeat = RepeatMode.Once)) // masukan berubah: coba lagi
            advanceUntilIdle()
            assertEquals(2, rig.nothingFound)
        }

    @Test
    fun repeatOneAndStopAfterTrackAndDisabledSkipRefill() =
        runTest {
            val q = tracks(3)
            val one = Rig(this, log)
            one.controller.onSnapshot(snap(q, repeat = RepeatMode.One))
            val stop = Rig(this, log)
            stop.controller.onSnapshot(snap(q, stopAfter = true))
            val off = Rig(this, log, auto = false)
            off.controller.onSnapshot(snap(q))
            advanceUntilIdle()
            assertTrue(one.events.isEmpty() && stop.events.isEmpty() && off.events.isEmpty())
        }

    @Test
    fun manualRadioWorksEvenWhenAutoIsOffAndEndsOnLeavingRadio() =
        runTest {
            val rig = Rig(this, log, auto = false)
            val q = tracks(3)
            rig.controller.beginRadio(q[0])
            rig.controller.onSnapshot(snap(q))
            advanceUntilIdle()
            assertEquals(RadioPolicy.BATCH, added(rig).size)
            // pengguna pindah ke lagu di luar radio
            rig.controller.onSnapshot(snap(listOf(track(77)), 0))
            assertEquals(false, rig.controller.isRadioActive)
        }

    @Test
    fun emptyResultReportsOnlyWhileManualRadioIsActive() =
        runTest {
            val auto = Rig(this, emptyList())
            auto.controller.onSnapshot(snap(tracks(3)))
            val manual = Rig(this, emptyList(), auto = false)
            manual.controller.beginRadio(track(0))
            manual.controller.onSnapshot(snap(tracks(3)))
            advanceUntilIdle()
            assertEquals(0, auto.nothingFound)
            assertEquals(1, manual.nothingFound)
        }

    @Test
    fun changingTheTrackCancelsThePendingSearch() =
        runTest {
            val rig = Rig(this, log)
            rig.controller.onSnapshot(snap(tracks(3)))
            rig.controller.onSnapshot(snap(tracks(40), index = 0)) // sebelum pencarian pertama sempat jalan
            advanceUntilIdle()
            assertTrue(rig.events.isEmpty()) // pencarian lama dibatalkan; yang baru tak perlu isi ulang
        }
}
