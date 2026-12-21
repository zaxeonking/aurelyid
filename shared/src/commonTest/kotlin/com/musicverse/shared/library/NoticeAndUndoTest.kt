package com.musicverse.shared.library

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.error.StorageError
import com.musicverse.shared.core.result.Outcome
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NoticeAndUndoTest {
    @Test
    fun restoresFromTheBackSoOriginalOrderReturns() =
        runTest {
            val order = ArrayList<String>()
            val r = restoreDeleted(listOf("a", "b", "c")) { order.add(it); Outcome.Ok(Unit) }
            assertEquals(listOf("c", "b", "a"), order)
            assertEquals(RestoreResult(3, 0, null), r)
            assertTrue(r.complete)
        }

    @Test
    fun oneFailureDoesNotStopTheRest() =
        runTest {
            val err = MvError.Storage(StorageError.Limit)
            val r = restoreDeleted(listOf("a", "b", "c")) { if (it == "b") Outcome.Err(err) else Outcome.Ok(Unit) }
            assertEquals(2, r.restored)
            assertEquals(1, r.failed)
            assertEquals(err, r.firstError)
            assertFalse(r.complete)
        }

    @Test
    fun restoreNoticeCoversSingleAndMany() {
        val ok = RestoreResult(1, 0, null)
        assertEquals(LibraryNotice.PlaylistRestored("X"), restoreNotice(listOf("X"), ok))
        assertEquals(LibraryNotice.PlaylistsRestored(3), restoreNotice(listOf("a", "b", "c"), RestoreResult(3, 0, null)))
        assertEquals(LibraryNotice.RestoreIncomplete, restoreNotice(listOf("a", "b"), RestoreResult(1, 1, MvError.Unsupported)))
        val limit = RestoreResult(0, 1, MvError.Storage(StorageError.Limit))
        assertEquals(LibraryNotice.Failure(StorageError.Limit), restoreNotice(listOf("X"), limit))
        assertEquals(LibraryNotice.RestoreIncomplete, restoreNotice(listOf("a", "b"), RestoreResult(0, 2, null)))
    }

    @Test
    fun emptyRestoreIsNotComplete() =
        runTest {
            val r = restoreDeleted(emptyList<String>()) { Outcome.Ok(Unit) }
            assertFalse(r.complete)
        }

    @Test
    fun deletedNoticeNamesOneAndCountsMany() {
        assertEquals(LibraryNotice.PlaylistDeleted("X"), deletedNotice(listOf("X")))
        assertEquals(LibraryNotice.PlaylistsDeleted(2), deletedNotice(listOf("a", "b")))
        assertTrue(deletedNotice(listOf("X")).undoable)
        assertFalse(LibraryNotice.PinChanged(true).undoable)
    }

    @Test
    fun errorMapping() {
        assertEquals(LibraryNotice.Failure(StorageError.Duplicate), noticeForError(MvError.Storage(StorageError.Duplicate)))
        assertEquals(LibraryNotice.ServerProblem, noticeForError(MvError.Network(false)))
        assertEquals(LibraryNotice.Generic, noticeForError(MvError.Cancelled))
        assertEquals(setOf("invalid", "limit", "duplicate", "protected", "missing"), StorageError.entries.map(::storageErrorKey).toSet())
    }
}
