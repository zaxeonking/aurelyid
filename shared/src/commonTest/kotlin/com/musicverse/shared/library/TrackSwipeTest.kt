package com.musicverse.shared.library

import com.musicverse.shared.domain.player.QueueAddResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TrackSwipeTest {
    @Test
    fun outsideSelectionRightIsQueueLeftIsLike() {
        assertEquals(SwipeAction.AddToQueue, swipeActionFor(false, SwipeDirection.Right))
        assertEquals(SwipeAction.ToggleLike, swipeActionFor(false, SwipeDirection.Left))
    }

    @Test
    fun insideSelectionBothDirectionsToggleSelect() {
        assertEquals(SwipeAction.ToggleSelect, swipeActionFor(true, SwipeDirection.Right))
        assertEquals(SwipeAction.ToggleSelect, swipeActionFor(true, SwipeDirection.Left))
    }

    @Test
    fun hintsFollowAction() {
        assertEquals(SwipeHint.Queue, swipeHintFor(false, SwipeDirection.Right, selected = false, liked = false, offlineBlocked = false))
        assertEquals(SwipeHint.Offline, swipeHintFor(false, SwipeDirection.Right, selected = false, liked = false, offlineBlocked = true))
        assertEquals(SwipeHint.Like, swipeHintFor(false, SwipeDirection.Left, selected = false, liked = false, offlineBlocked = false))
        assertEquals(SwipeHint.Unlike, swipeHintFor(false, SwipeDirection.Left, selected = false, liked = true, offlineBlocked = true))
        assertEquals(SwipeHint.Select, swipeHintFor(true, SwipeDirection.Left, selected = false, liked = true, offlineBlocked = true))
        assertEquals(SwipeHint.Unselect, swipeHintFor(true, SwipeDirection.Right, selected = true, liked = false, offlineBlocked = false))
    }

    @Test
    fun queueResultKeysAndPositivity() {
        assertEquals("duplicate", queueResultKey(QueueAddResult.Duplicate))
        assertTrue(queueResultPositive(QueueAddResult.Added))
        assertTrue(queueResultPositive(QueueAddResult.Moved))
        assertFalse(queueResultPositive(QueueAddResult.Started))
        assertFalse(queueResultPositive(QueueAddResult.Blocked))
    }

    @Test
    fun edgeZoneCoversBothSides() {
        assertTrue(isInSwipeEdgeZone(10f, 400f, SWIPE_EDGE_DP))
        assertTrue(isInSwipeEdgeZone(390f, 400f, SWIPE_EDGE_DP))
        assertFalse(isInSwipeEdgeZone(24f, 400f, SWIPE_EDGE_DP))
        assertFalse(isInSwipeEdgeZone(200f, 400f, SWIPE_EDGE_DP))
    }

    @Test
    fun swipeRightOnCurrentTrackDoesNotQueue() {
        assertEquals(SwipeAction.None, swipeActionFor(false, SwipeDirection.Right, isCurrent = true))
        assertEquals(SwipeHint.Playing, swipeHintFor(false, SwipeDirection.Right, false, false, false, isCurrent = true))
        // Arah kiri (suka) dan mode pilih tidak terpengaruh.
        assertEquals(SwipeAction.ToggleLike, swipeActionFor(false, SwipeDirection.Left, isCurrent = true))
        assertEquals(SwipeAction.ToggleSelect, swipeActionFor(true, SwipeDirection.Right, isCurrent = true))
    }
}
