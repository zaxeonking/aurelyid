package com.musicverse.shared.library

import com.musicverse.shared.domain.player.PlaybackStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class MyPlaylistDetailTest {
    @Test
    fun unknownIdIsNotFound() {
        assertEquals(MyPlaylistBody.NotFound, myPlaylistBody("my-x", listOf(mine("my-1"))))
    }

    @Test
    fun emptyPlaylistIsEmptyBody() {
        assertIs<MyPlaylistBody.Empty>(myPlaylistBody("my-1", listOf(mine("my-1"))))
    }

    @Test
    fun firstRowCannotGoUpLastCannotGoDown() {
        val body = assertIs<MyPlaylistBody.Tracks>(myPlaylistBody("my-1", listOf(mine("my-1", tracks = (1..3).map(::libTrack)))))
        assertEquals(listOf(false, true, true), body.rows.map { it.canMoveUp })
        assertEquals(listOf(true, true, false), body.rows.map { it.canMoveDown })
    }

    @Test
    fun singleTrackCannotMoveEitherWay() {
        val row = trackRows(listOf(libTrack(1))).single()
        assertFalse(row.canMoveUp || row.canMoveDown)
    }

    @Test
    fun likedIsBuiltInAndProtected() {
        val h = myPlaylistHeader(mine("my-liked", pinned = true))
        assertTrue(h.builtIn)
        assertFalse(h.canRename || h.canPin || h.canDelete || h.pinned)
        val own = myPlaylistHeader(mine("my-1", pinned = true, tracks = listOf(libTrack(1))))
        assertTrue(own.canRename && own.canPin && own.canDelete && own.pinned)
        assertEquals(1, own.trackCount)
    }
}

class PlayButtonStateTest {
    private val list = listOf(libTrack(1), libTrack(2))

    @Test
    fun otherListOrIdleIsPlayAll() {
        assertEquals(PlayButtonState(PlayButtonKind.PlayAll, false), playButtonState(list, null, PlaybackStatus.Idle))
        assertEquals(PlayButtonState(PlayButtonKind.PlayAll, false), playButtonState(list, libTrack(9), PlaybackStatus.Playing))
    }

    @Test
    fun playingOrLoadingInThisListIsPauseAndResumable() {
        assertEquals(PlayButtonState(PlayButtonKind.Pause, true), playButtonState(list, libTrack(1), PlaybackStatus.Playing))
        assertEquals(PlayButtonState(PlayButtonKind.Pause, true), playButtonState(list, libTrack(2), PlaybackStatus.Loading))
    }

    @Test
    fun pausedInThisListIsResume() {
        assertEquals(PlayButtonState(PlayButtonKind.Resume, true), playButtonState(list, libTrack(1), PlaybackStatus.Paused))
    }

    @Test
    fun endedOrErrorInThisListIsPlayAll() {
        assertEquals(PlayButtonKind.PlayAll, playButtonState(list, libTrack(1), PlaybackStatus.Ended).kind)
        assertEquals(PlayButtonKind.PlayAll, playButtonState(list, libTrack(1), PlaybackStatus.Error).kind)
    }
}
