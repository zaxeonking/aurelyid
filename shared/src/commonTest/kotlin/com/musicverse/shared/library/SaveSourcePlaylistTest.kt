package com.musicverse.shared.library

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.error.StorageError
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.domain.playlist.BulkAddResult
import com.musicverse.shared.domain.playlist.TransferMode
import com.musicverse.shared.domain.playlist.TransferResult
import com.musicverse.shared.domain.playlist.UserPlaylist
import com.musicverse.shared.domain.repository.UserPlaylistRepository
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private class FakeMine(
    initial: List<UserPlaylist> = emptyList(),
) : UserPlaylistRepository {
    val state = MutableStateFlow(initial)
    var createError: MvError? = null
    var created = 0

    override fun playlists(): Flow<List<UserPlaylist>> = state

    override suspend fun create(
        name: String,
        sourceId: String?,
    ): AppResult<UserPlaylist> {
        createError?.let { return Outcome.Err(it) }
        created++
        val made = UserPlaylist("my-$created", name, 0, 0, emptyList(), sourceId)
        state.value = state.value + made
        return Outcome.Ok(made)
    }

    override suspend fun addTracks(
        id: String,
        tracks: List<Track>,
    ): AppResult<BulkAddResult> {
        val p = state.value.first { it.id == id }
        val have = p.tracks.map { it.title }.toSet()
        val fresh = tracks.filter { it.title !in have }
        state.value = state.value.map { if (it.id == id) it.copy(tracks = it.tracks + fresh) else it }
        return Outcome.Ok(BulkAddResult(fresh.size, tracks.size - fresh.size))
    }

    override suspend fun rename(id: String, name: String): AppResult<UserPlaylist> = TODO()

    override suspend fun setPinned(id: String, pinned: Boolean): AppResult<UserPlaylist> = TODO()

    override suspend fun delete(ids: List<String>): AppResult<List<UserPlaylist>> = TODO()

    override suspend fun restore(playlist: UserPlaylist): AppResult<UserPlaylist> = TODO()

    override suspend fun toggleLike(track: Track): AppResult<Boolean> = TODO()

    override suspend fun addTrack(id: String, track: Track): AppResult<Unit> = TODO()

    override suspend fun removeTracks(id: String, trackIds: List<String>): AppResult<Int> = TODO()

    override suspend fun moveTrack(id: String, from: Int, to: Int): AppResult<Unit> = TODO()

    override suspend fun transfer(
        fromId: String,
        toId: String,
        trackIds: List<String>?,
        mode: TransferMode,
    ): AppResult<TransferResult> = TODO()
}

class SaveSourcePlaylistTest {
    private fun track(n: Int) = Track(TrackId("t$n"), "T$n", "A", "", null, null, null, null)

    @Test
    fun firstTimeCreatesPlaylistWithSourceIdAndAddsAllTracks() =
        runTest {
            val mine = FakeMine()
            val r = (saveSourcePlaylist(mine, "SRC1", "Hits", listOf(track(1), track(2))) as Outcome.Ok).value
            assertFalse(r.existed)
            assertEquals(2, r.added)
            assertEquals("SRC1", mine.state.value.single().sourceId)
            assertEquals(
                LibraryNotice.PlaylistFromSource("Hits", 2, existed = false, auto = false),
                sourceSaveNotice(r),
            )
        }

    @Test
    fun pressingAgainOnlyAddsNewTracksAndReusesPlaylist() =
        runTest {
            val mine = FakeMine()
            saveSourcePlaylist(mine, "SRC1", "Hits", listOf(track(1)))
            val r = (saveSourcePlaylist(mine, "SRC1", "Hits", listOf(track(1), track(2))) as Outcome.Ok).value
            assertTrue(r.existed)
            assertEquals(1, r.added)
            assertEquals(1, mine.created)
            val none = (saveSourcePlaylist(mine, "SRC1", "Hits", listOf(track(1), track(2))) as Outcome.Ok).value
            assertEquals(0, none.added)
        }

    @Test
    fun createFailureIsReturnedAsIs() =
        runTest {
            val mine = FakeMine().also { it.createError = MvError.Storage(StorageError.Limit) }
            val r = saveSourcePlaylist(mine, "SRC1", "Hits", listOf(track(1)))
            assertEquals(LibraryNotice.Failure(StorageError.Limit), noticeForError((r as Outcome.Err).error))
        }

    @Test
    fun autoNoticeKeepsFlag() =
        runTest {
            val mine = FakeMine()
            val r = (saveSourcePlaylist(mine, "S", "P", listOf(track(1))) as Outcome.Ok).value
            assertEquals(true, (sourceSaveNotice(r, auto = true) as LibraryNotice.PlaylistFromSource).auto)
        }

    @Test
    fun sameNameFromAnotherSourceMergesIntoExistingPlaylist() =
        runTest {
            val mine = FakeMine()
            saveSourcePlaylist(mine, "SRC1", "Easy Pace Podcast", listOf(track(1), track(2)))
            // Sumber beda, nama sama (beda huruf besar/kecil + tanda baca), isi beda jauh: tetap digabung.
            val r = (saveSourcePlaylist(mine, "SRC2", "easy pace  podcast!", listOf(track(3), track(4))) as Outcome.Ok).value
            assertTrue(r.existed)
            assertEquals(2, r.added)
            assertEquals(1, mine.created)
            assertEquals(4, mine.state.value.single().tracks.size)
        }

    @Test
    fun differentNameStillCreatesNewPlaylist() =
        runTest {
            val mine = FakeMine()
            saveSourcePlaylist(mine, "SRC1", "Hits", listOf(track(1)))
            saveSourcePlaylist(mine, "SRC2", "Other", listOf(track(2)))
            assertEquals(2, mine.created)
        }
}
