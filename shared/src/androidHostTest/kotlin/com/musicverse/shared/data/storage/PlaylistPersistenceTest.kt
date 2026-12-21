package com.musicverse.shared.data.storage

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.musicverse.shared.core.dispatch.FixedAppDispatchers
import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.error.StorageError
import com.musicverse.shared.core.id.IdGenerator
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.db.MusicVerseDb
import com.musicverse.shared.domain.library.LibraryPrefs
import com.musicverse.shared.domain.library.LibrarySort
import com.musicverse.shared.domain.library.LibraryView
import com.musicverse.shared.domain.playlist.LIKED_ID
import com.musicverse.shared.domain.playlist.LIKED_PODCASTS_ID
import com.musicverse.shared.domain.playlist.PlaylistKind
import com.musicverse.shared.domain.playlist.RemotePlaylist
import com.musicverse.shared.domain.playlist.TransferMode
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Fase 22.10: "data bertahan setelah restart" dan perilaku lagu ganda, di atas berkas SQLite sungguhan.
 * Restart = driver ditutup lalu basis data yang sama dibuka lagi dengan repositori baru.
 * TIDAK dijalankan di sesi penulisan (sandbox tanpa kompiler Kotlin/Gradle).
 */
class PlaylistPersistenceTest {
    private val files = mutableListOf<File>()
    private val drivers = mutableListOf<JdbcSqliteDriver>()

    private class StepClock : Clock {
        var now = 1_000L

        override fun nowMs(): Long = now++
    }

    private class CountIds : IdGenerator {
        private var n = 0

        override fun newId(): String = "id${n++}"
    }

    private val dispatchers = FixedAppDispatchers(Dispatchers.Unconfined)

    private fun track(n: Int) =
        Track(TrackId("t$n"), "Lagu $n", "Artis", "", null, null, "https://open.spotify.com/track/sp$n", null)

    private fun newFile(): File =
        File.createTempFile("mv-persist", ".db").also {
            it.delete()
            files += it
        }

    /** Membuka berkas; skema dibuat hanya bila berkas belum ada (seperti pembukaan pertama aplikasi). */
    private fun open(file: File): MusicVerseDb {
        val fresh = !file.exists()
        val driver = JdbcSqliteDriver("jdbc:sqlite:${file.absolutePath}")
        drivers += driver
        if (fresh) MusicVerseDb.Schema.create(driver)
        return MusicVerseDb(driver)
    }

    private fun restart(file: File): MusicVerseDb {
        drivers.forEach { it.close() }
        drivers.clear()
        return open(file)
    }

    private fun playlists(db: MusicVerseDb, clock: Clock = StepClock(), ids: IdGenerator = CountIds()) =
        SqlUserPlaylistRepository(db, dispatchers, clock, ids)

    private fun library(db: MusicVerseDb, clock: Clock = StepClock()) = SqlLibraryRepository(db, dispatchers, clock)

    private fun remote(id: String) =
        RemotePlaylist(id, "https://open.spotify.com/playlist/$id", "Judul $id", null, null, listOf(track(1)), PlaylistKind.Remote, emptyList())

    private fun <T> Outcome<T, MvError>.ok(): T =
        when (this) {
            is Outcome.Ok -> value
            is Outcome.Err -> throw AssertionError("Diharapkan Ok, dapat $error")
        }

    @AfterTest
    fun cleanup() {
        drivers.forEach { it.close() }
        files.forEach { it.delete() }
    }

    @Test
    fun userPlaylistSurvivesRestart() =
        runBlocking {
            val file = newFile()
            val first = playlists(open(file))
            val created = first.create("Santai").ok()
            first.addTracks(created.id, listOf(track(1), track(2), track(3)))
            first.setPinned(created.id, true)
            first.moveTrack(created.id, 0, 2)

            val before = first.playlists().first().first { it.id == created.id }
            val after = playlists(restart(file), ids = CountIds()).playlists().first().first { it.id == created.id }

            assertEquals(before.name, after.name)
            assertEquals(before.pinned, after.pinned)
            assertEquals(before.tracks.map { it.title }, after.tracks.map { it.title })
            assertEquals(3, after.tracks.size)
        }

    /** Bug: "Lagu Disukai" tampil di sheet "Tambah ke playlist" sebelum pernah disimpan, lalu menambah ke sana gagal `Missing`. */
    @Test
    fun addingToNeverStoredLikedPlaylistWorks() =
        runBlocking {
            val file = newFile()
            val repo = playlists(open(file))

            // Belum ada baris di database; daftar tetap menampilkannya (kosong).
            assertEquals(0, repo.playlists().first().first { it.id == LIKED_ID }.tracks.size)

            repo.addTrack(LIKED_ID, track(1)).ok()
            repo.addTracks(LIKED_ID, listOf(track(2), track(3))).ok()

            val liked = playlists(restart(file)).playlists().first().first { it.id == LIKED_ID }
            assertEquals(listOf("Lagu 1", "Lagu 2", "Lagu 3"), liked.tracks.map { it.title })
        }

    @Test
    fun likedSongsSurvivesRestartAndStaysFirst() =
        runBlocking {
            val file = newFile()
            val first = playlists(open(file))
            first.toggleLike(track(7))
            first.create("Lain")

            val list = playlists(restart(file)).playlists().first()
            assertEquals(LIKED_ID, list.first().id)
            assertEquals(listOf("Lagu 7"), list.first().tracks.map { it.title })
        }

    @Test
    fun deleteThenRestoreKeepsIdContentAndPin() =
        runBlocking {
            val file = newFile()
            val repo = playlists(open(file))
            val created = repo.create("Sementara").ok()
            repo.addTracks(created.id, listOf(track(1), track(2)))
            repo.setPinned(created.id, true)
            val gone = repo.delete(listOf(created.id)).ok().single()

            val reopened = playlists(restart(file))
            assertTrue(reopened.playlists().first().none { it.id == created.id })
            reopened.restore(gone)

            val back = playlists(restart(file)).playlists().first().first { it.id == created.id }
            assertEquals(created.id, back.id)
            assertTrue(back.pinned)
            assertEquals(2, back.tracks.size)
        }

    @Test
    fun duplicateTrackIsRejectedAndNothingExtraIsStored() =
        runBlocking {
            val file = newFile()
            val repo = playlists(open(file))
            val id = repo.create("Ganda").ok().id
            assertIs<Outcome.Ok<*>>(repo.addTrack(id, track(1)))

            val again = repo.addTrack(id, track(1))
            assertIs<Outcome.Err<*>>(again)
            assertEquals(MvError.Storage(StorageError.Duplicate), again.error)

            val stored = playlists(restart(file)).playlists().first().first { it.id == id }
            assertEquals(1, stored.tracks.size)
        }

    @Test
    fun sameSpotifyTrackWithDifferentLocalIdCountsAsDuplicate() =
        runBlocking {
            val repo = playlists(open(newFile()))
            val id = repo.create("Ganda").ok().id
            val a = track(1)
            val b = a.copy(id = TrackId("id-lain"), title = "Judul beda")
            repo.addTrack(id, a)
            assertIs<Outcome.Err<*>>(repo.addTrack(id, b))
        }

    @Test
    fun bulkAddSkipsDuplicatesInsideBatchAndAgainstExisting() =
        runBlocking {
            val file = newFile()
            val repo = playlists(open(file))
            val id = repo.create("Massal").ok().id
            repo.addTrack(id, track(1))

            val result = repo.addTracks(id, listOf(track(1), track(2), track(2), track(3))).ok()
            assertEquals(2, result.added)
            assertEquals(2, result.skipped)

            val stored = playlists(restart(file)).playlists().first().first { it.id == id }
            assertEquals(listOf("Lagu 1", "Lagu 2", "Lagu 3"), stored.tracks.map { it.title })
        }

    @Test
    fun removeKeepsOrderOfTheRestAfterRestart() =
        runBlocking {
            val file = newFile()
            val repo = playlists(open(file))
            val id = repo.create("Urut").ok().id
            repo.addTracks(id, listOf(track(1), track(2), track(3), track(4)))
            val ids = repo.playlists().first().first { it.id == id }.tracks.map { it.id.value }
            repo.removeTracks(id, listOf(ids[1]))

            val stored = playlists(restart(file)).playlists().first().first { it.id == id }
            assertEquals(listOf("Lagu 1", "Lagu 3", "Lagu 4"), stored.tracks.map { it.title })
        }

    @Test
    fun copyToPlaylistThatAlreadyHasTrackDoesNotDuplicate() =
        runBlocking {
            val file = newFile()
            val repo = playlists(open(file))
            val from = repo.create("Asal").ok().id
            val to = repo.create("Tujuan").ok().id
            repo.addTracks(from, listOf(track(1), track(2)))
            repo.addTrack(to, track(1))
            val moving = repo.playlists().first().first { it.id == from }.tracks.map { it.id.value }

            repo.transfer(from, to, moving, TransferMode.Copy)

            val stored = playlists(restart(file)).playlists().first()
            assertEquals(2, stored.first { it.id == to }.tracks.size)
            assertEquals(2, stored.first { it.id == from }.tracks.size)
        }

    @Test
    fun collectionAndPrefsSurviveRestart() =
        runBlocking {
            val file = newFile()
            val repo = library(open(file))
            repo.upsert(remote("aaa"))
            repo.upsert(remote("bbb"))
            val prefs = LibraryPrefs(LibraryView.List, LibrarySort.Name)
            repo.setPrefs(prefs)

            val reopened = library(restart(file))
            assertEquals(listOf("bbb", "aaa"), reopened.savedPlaylists().first().map { it.playlist.id })
            assertEquals(prefs, reopened.prefs())
        }

    @Test
    fun collectionRemoveSurvivesRestart() =
        runBlocking {
            val file = newFile()
            val repo = library(open(file))
            repo.upsert(remote("aaa"))
            repo.upsert(remote("bbb"))
            repo.remove(listOf("aaa"))

            val reopened = library(restart(file))
            assertEquals(listOf("bbb"), reopened.savedPlaylists().first().map { it.playlist.id })
        }

    @Test
    fun recentPlaysDedupePerTrackAndClearRecentEmptiesOnlyRecent() =
        runBlocking {
            val file = newFile()
            val repo = library(open(file))
            repo.addRecent(track(1), null, null)
            repo.addRecent(track(2), null, null)
            repo.addRecent(track(1), null, null)

            val reopened = library(restart(file))
            val recent = reopened.recent().first()
            assertEquals(listOf("Lagu 1", "Lagu 2"), recent.map { it.track.title })

            assertIs<Outcome.Ok<*>>(reopened.clearRecent())
            assertTrue(library(restart(file)).recent().first().isEmpty())
        }

    private fun episode(n: Int) =
        Track(TrackId("ytpod:vid$n"), "Episode $n", "Acara", "Acara", null, null, "https://www.youtube.com/watch?v=vid$n", null)

    @Test
    fun likedPodcastsAlwaysExistsRightAfterLikedSongs() =
        runBlocking {
            val repo = playlists(open(newFile()))
            val list = repo.playlists().first()
            assertEquals(LIKED_ID, list[0].id)
            assertEquals(LIKED_PODCASTS_ID, list[1].id)
            assertEquals("Liked Podcasts", list[1].name)
        }

    @Test
    fun heartOnEpisodeGoesToLikedPodcastsAndSongsStayInLikedSongs() =
        runBlocking {
            val file = newFile()
            val repo = playlists(open(file))
            assertEquals(true, repo.toggleLike(episode(1)).ok())
            assertEquals(true, repo.toggleLike(track(1)).ok())

            val reopened = playlists(restart(file)).playlists().first()
            assertEquals(listOf("Episode 1"), reopened.first { it.id == LIKED_PODCASTS_ID }.tracks.map { it.title })
            assertEquals(listOf("Lagu 1"), reopened.first { it.id == LIKED_ID }.tracks.map { it.title })

            // Ketuk lagi = batal suka, hanya di daftar yang sesuai.
            val again = playlists(restart(file))
            assertEquals(false, again.toggleLike(episode(1)).ok())
            val after = again.playlists().first()
            assertTrue(after.first { it.id == LIKED_PODCASTS_ID }.tracks.isEmpty())
            assertEquals(1, after.first { it.id == LIKED_ID }.tracks.size)
        }

    /** Episode yang sudah diunduh: id-nya berganti jadi kunci unduhan (bukan `ytpod:` lagi), URL sama. */
    private fun downloadedEpisode(n: Int) =
        Track(TrackId("tt-ep$n"), "Episode $n", "Acara", "Acara", null, null, "https://www.youtube.com/watch?v=vid$n", null)

    @Test
    fun heartOnDownloadedEpisodeNeverLikedBeforeGoesToLikedPodcasts() =
        runBlocking {
            val file = newFile()
            val repo = playlists(open(file))
            // Diantre unduh saat masih `ytpod:`; setelah selesai id-nya berganti.
            repo.markEpisodes(listOf(episode(1))).ok()

            assertEquals(true, repo.toggleLike(downloadedEpisode(1)).ok())
            val after = playlists(restart(file)).playlists().first()
            assertEquals(1, after.first { it.id == LIKED_PODCASTS_ID }.tracks.size)
            assertTrue(after.first { it.id == LIKED_ID }.tracks.isEmpty())

            // Ketuk lagi membatalkan di Liked Podcasts.
            assertEquals(false, repo.toggleLike(downloadedEpisode(1)).ok())
            assertTrue(repo.playlists().first().first { it.id == LIKED_PODCASTS_ID }.tracks.isEmpty())
        }

    @Test
    fun unlikedDownloadedEpisodeStillGoesToLikedPodcastsNextTime() =
        runBlocking {
            val repo = playlists(open(newFile()))
            repo.toggleLike(episode(1)).ok() // suka (tercatat sebagai episode)
            repo.toggleLike(episode(1)).ok() // batal suka: tidak ada lagi di Liked Podcasts
            assertEquals(true, repo.toggleLike(downloadedEpisode(1)).ok())
            val list = repo.playlists().first()
            assertEquals(1, list.first { it.id == LIKED_PODCASTS_ID }.tracks.size)
            assertTrue(list.first { it.id == LIKED_ID }.tracks.isEmpty())
        }

    @Test
    fun oldEpisodeLikesMoveFromLikedSongsToLikedPodcasts() =
        runBlocking {
            val file = newFile()
            val repo = playlists(open(file))
            // Like lama: episode tersimpan di Liked Songs berbaur dengan lagu.
            repo.addTrack(LIKED_ID, downloadedEpisode(1)).ok()
            repo.addTrack(LIKED_ID, track(1)).ok()
            repo.addTrack(LIKED_ID, downloadedEpisode(2)).ok()
            repo.markEpisodes(listOf(episode(1), episode(2))).ok()

            assertEquals(2, repo.moveLikedEpisodes().ok())
            val moved = playlists(restart(file)).playlists().first()
            assertEquals(listOf("Lagu 1"), moved.first { it.id == LIKED_ID }.tracks.map { it.title })
            assertEquals(listOf("Episode 1", "Episode 2"), moved.first { it.id == LIKED_PODCASTS_ID }.tracks.map { it.title })
            // Idempoten.
            assertEquals(0, repo.moveLikedEpisodes().ok())
        }

    @Test
    fun heartOnOldLikedEpisodeUnlikesItInsteadOfDoubling() =
        runBlocking {
            val repo = playlists(open(newFile()))
            repo.addTrack(LIKED_ID, downloadedEpisode(1)).ok()
            repo.markEpisodes(listOf(episode(1))).ok()

            assertEquals(false, repo.toggleLike(downloadedEpisode(1)).ok())
            val list = repo.playlists().first()
            assertTrue(list.first { it.id == LIKED_ID }.tracks.isEmpty())
            assertTrue(list.first { it.id == LIKED_PODCASTS_ID }.tracks.isEmpty())
        }

    @Test
    fun playlistNamesMustBeUniqueOnCreateRenameAndRestore() =
        runBlocking {
            val repo = playlists(open(newFile()))
            val a = repo.create("Santai!").ok()
            assertStorageError(StorageError.DuplicateName, repo.create("  santai "))
            val b = repo.create("Kerja").ok()
            assertStorageError(StorageError.DuplicateName, repo.rename(b.id, "SANTAI"))
            // Ganti nama jadi dirinya sendiri (beda huruf) tetap boleh.
            repo.rename(a.id, "santai").ok()
            val removed = repo.delete(listOf(a.id)).ok().single()
            repo.create("Santai").ok()
            assertStorageError(StorageError.DuplicateName, repo.restore(removed))
        }

    @Test
    fun sameSongFromAnotherServiceIsDuplicateOnlyWithCloseDuration() =
        runBlocking {
            val repo = playlists(open(newFile()))
            val id = repo.create("Campur").ok().id
            val spotify = Track(TrackId("t1"), "Hati-Hati (Remastered)", "Artis A, Artis B", "", 200, null, "https://open.spotify.com/track/sp1", null)
            val ytm = Track(TrackId("ytm-x"), "Hati-Hati", "Artis A", "", 202, null, "https://music.youtube.com/watch?v=abcdefghijk", null)
            val live = ytm.copy(id = TrackId("ytm-y"), title = "Hati-Hati - Live", durationSeconds = 260, externalUrl = "https://music.youtube.com/watch?v=zzzzzzzzzzz")
            val unknown = ytm.copy(id = TrackId("ytm-z"), durationSeconds = null, externalUrl = "https://music.youtube.com/watch?v=qqqqqqqqqqq")
            repo.addTrack(id, spotify).ok()
            assertStorageError(StorageError.Duplicate, repo.addTrack(id, ytm))
            repo.addTrack(id, live).ok() // durasi jauh beda = versi lain
            repo.addTrack(id, unknown).ok() // durasi tak diketahui: tidak menebak
            assertEquals(3, repo.playlists().first().first { it.id == id }.tracks.size)
        }

    @Test
    fun collectionRejectsNewPlaylistWithSameNameButUpdatesSameId() =
        runBlocking {
            val repo = library(open(newFile()))
            repo.upsert(remote("aaa")).ok()
            // Id sama: diperbarui di tempat.
            repo.upsert(remote("aaa").copy(title = "Judul aaa")).ok()
            // Id beda, nama sama (huruf/tanda baca beda): ditolak.
            assertStorageError(StorageError.DuplicateName, repo.upsert(remote("bbb").copy(title = " judul AAA! ")))
            assertEquals(1, repo.savedPlaylists().first().size)
        }

    @Test
    fun likedPodcastsCannotBeRenamedPinnedDeletedOrRestored() =
        runBlocking {
            val repo = playlists(open(newFile()))
            repo.toggleLike(episode(1)).ok()

            assertStorageError(StorageError.Protected, repo.rename(LIKED_PODCASTS_ID, "Lain"))
            assertStorageError(StorageError.Protected, repo.setPinned(LIKED_PODCASTS_ID, true))
            assertStorageError(StorageError.Protected, repo.delete(listOf(LIKED_PODCASTS_ID)))
            val stored = repo.playlists().first().first { it.id == LIKED_PODCASTS_ID }
            assertStorageError(StorageError.Protected, repo.restore(stored))
            assertEquals(1, repo.playlists().first().first { it.id == LIKED_PODCASTS_ID }.tracks.size)
        }

    private fun assertStorageError(
        expected: StorageError,
        result: Outcome<*, MvError>,
    ) {
        val err = assertIs<Outcome.Err<MvError>>(result)
        assertEquals(MvError.Storage(expected), err.error)
    }
}
