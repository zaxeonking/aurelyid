package com.musicverse.shared.domain.player.service

import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.domain.player.Harness
import com.musicverse.shared.domain.player.PlaybackStatus
import com.musicverse.shared.domain.player.PlayerEvent
import com.musicverse.shared.domain.player.PlayerPrefs
import com.musicverse.shared.domain.player.PlayerQueueState
import com.musicverse.shared.domain.player.RepeatMode
import com.musicverse.shared.domain.player.SavedSession
import com.musicverse.shared.domain.player.UserAction
import com.musicverse.shared.domain.player.tracks
import com.musicverse.shared.domain.repository.PlayerSessionRepository
import com.musicverse.shared.domain.track.Track
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SessionRestorerTest {
    private class Repo(
        private val session: SavedSession?,
        private val prefs: PlayerPrefs = PlayerPrefs(),
    ) : PlayerSessionRepository {
        private val ok: AppResult<Unit> = Outcome.Ok(Unit)

        override suspend fun save(
            queue: List<Track>,
            index: Int,
            shuffleOrder: List<Int>?,
        ): AppResult<Unit> = ok

        override suspend fun savePosition(
            trackId: String,
            seconds: Double,
        ): AppResult<Unit> = ok

        override suspend fun load(): SavedSession? = session

        override suspend fun savedPositionAt(): Long = 0L

        override suspend fun clear(): AppResult<Unit> = ok

        override suspend fun prefs(): PlayerPrefs = prefs

        override suspend fun setPrefs(prefs: PlayerPrefs): AppResult<Unit> = ok
    }

    private val saved = SavedSession(queue = tracks(3), index = 1, shuffleOrder = null, positionSeconds = 42.5)

    @Test
    fun noSavedSessionSendsNothing() =
        runTest {
            val events = mutableListOf<PlayerEvent>()
            assertFalse(restoreSavedSession(Repo(null)) { events += it })
            assertTrue(events.isEmpty())
        }

    @Test
    fun savedSessionIsSentWithPrefs() =
        runTest {
            val prefs = PlayerPrefs(shuffle = true, repeat = RepeatMode.Once, crossfadeSeconds = 0)
            val events = mutableListOf<PlayerEvent>()
            assertTrue(restoreSavedSession(Repo(saved, prefs)) { events += it })
            assertEquals(listOf<PlayerEvent>(UserAction.RestoreSession(saved, prefs)), events)
        }

    @Test
    fun restoredSessionIsPausedAndDoesNotStartTheService() =
        runTest {
            val h = Harness()
            val events = mutableListOf<PlayerEvent>()
            restoreSavedSession(Repo(saved)) { events += it }
            events.forEach { h.send(it) }
            assertEquals(PlaybackStatus.Paused, h.status)
            val queue = PlayerQueueState(hasPrevious = true, hasNext = true)
            val now = nowPlayingOf(h.s, queue)
            assertTrue(now.hasMedia)
            assertFalse(now.playing)
            assertFalse(shouldStartService(now.hasMedia, now.playing))
            assertEquals(42_500L, now.positionMs)
        }

    @Test
    fun pressingPlayAfterRestoreStartsTheService() =
        runTest {
            val h = Harness()
            h.send(UserAction.RestoreSession(saved, PlayerPrefs()))
            h.send(UserAction.Resume)
            val now = nowPlayingOf(h.s, PlayerQueueState(hasPrevious = true, hasNext = true))
            assertTrue(now.playing)
            assertTrue(shouldStartService(now.hasMedia, now.playing))
        }

    @Test
    fun restoreIsIgnoredWhenSomethingAlreadyPlays() =
        runTest {
            val h = Harness().playing()
            h.send(UserAction.RestoreSession(saved, PlayerPrefs()))
            assertEquals(PlaybackStatus.Playing, h.status)
        }
}
