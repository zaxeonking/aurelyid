package id.my.aurely.app.ui.library

import id.my.aurely.shared.library.albumIdsWith
import id.my.aurely.shared.core.error.StorageHealth
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.domain.history.RecentPlay
import id.my.aurely.shared.domain.library.LibraryPrefs
import id.my.aurely.shared.domain.playlist.SavedPlaylist
import id.my.aurely.shared.domain.playlist.UserPlaylist
import id.my.aurely.shared.domain.repository.LibraryRepository
import id.my.aurely.shared.domain.repository.UserPlaylistRepository
import id.my.aurely.shared.library.LibraryNotice
import id.my.aurely.shared.library.RestoreResult
import id.my.aurely.shared.library.deletedNotice
import id.my.aurely.shared.library.mergeStorageHealth
import id.my.aurely.shared.library.PodcastPlaylistStore
import id.my.aurely.shared.library.noticeForError
import id.my.aurely.shared.library.podcastIdsWith
import id.my.aurely.shared.library.restoreDeleted
import id.my.aurely.shared.library.restoreNotice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class LibraryModel(
    private val scope: CoroutineScope,
    private val library: LibraryRepository,
    private val mine: UserPlaylistRepository,
    val nameOrder: Comparator<String>,
    private val importHealth: Flow<StorageHealth> = emptyFlow(),
    private val podcasts: PodcastPlaylistStore,
    private val albums: id.my.aurely.shared.library.AlbumPlaylistStore,
    private val onMarksChanged: () -> Unit = {},
) {
    val saved: Flow<List<SavedPlaylist>> get() = library.savedPlaylists()
    val recent: Flow<List<RecentPlay>> get() = library.recent()
    val minePlaylists: Flow<List<UserPlaylist>> get() = mine.playlistsShared

    val mineSummaries: Flow<List<id.my.aurely.shared.domain.playlist.UserPlaylistSummary>> get() = mine.playlistSummaries

    suspend fun playlistTracks(id: String): List<id.my.aurely.shared.domain.track.Track> = mine.playlistTracks(id)

    private val prefsState = MutableStateFlow(LibraryPrefs())
    val prefs: StateFlow<LibraryPrefs> = prefsState

    private val podcastIdsState = MutableStateFlow<Set<String>>(emptySet())

    val podcastIds: StateFlow<Set<String>> = podcastIdsState

    private val podcastLock = Mutex()

    fun reloadPodcasts() {
        scope.launch { podcastLock.withLock { podcastIdsState.value = podcasts.read() } }
    }

    private suspend fun writePodcast(
        id: String,
        podcast: Boolean,
    ) {
        podcastLock.withLock {
            val next = podcastIdsWith(podcasts.read(), id, podcast)
            podcasts.write(next)
            podcastIdsState.value = next
            onMarksChanged()
        }
    }

    suspend fun setPodcastQuiet(
        id: String,
        podcast: Boolean,
    ) = writePodcast(id, podcast)

    fun setPodcast(
        id: String,
        name: String,
        podcast: Boolean,
    ) {
        scope.launch {
            writePodcast(id, podcast)
            post(LibraryNotice.PodcastMoved(name, podcast))
        }
    }

    private val albumIdsState = MutableStateFlow<Set<String>>(emptySet())

    val albumIds: StateFlow<Set<String>> = albumIdsState

    private val albumLock = Mutex()

    fun reloadAlbums() {
        scope.launch { albumLock.withLock { albumIdsState.value = albums.read() } }
    }

    private suspend fun writeAlbum(
        id: String,
        album: Boolean,
    ) {
        albumLock.withLock {
            val next = albumIdsWith(albums.read(), id, album)
            albums.write(next)
            albumIdsState.value = next
            onMarksChanged()
        }
    }

    suspend fun setAlbumQuiet(
        id: String,
        album: Boolean,
    ) = writeAlbum(id, album)

    fun setAlbum(
        id: String,
        album: Boolean,
    ) {
        scope.launch { writeAlbum(id, album) }
    }

    private val healthState = MutableStateFlow(StorageHealth.Ok)

    val health: StateFlow<StorageHealth> = healthState

    fun reportHealth(h: StorageHealth) {
        healthState.value = mergeStorageHealth(healthState.value, h)
    }

    fun clearRecent() {
        scope.launch {
            when (val r = library.clearRecent()) {
                is Outcome.Err -> post(noticeForError(r.error))
                is Outcome.Ok -> Unit
            }
        }
    }

    private val notices = NoticeCenter()
    val notice: StateFlow<PostedNotice?> get() = notices.notice

    private var started = false

    fun start() {
        if (started) return
        started = true
        scope.launch { prefsState.value = library.prefs() }
        reloadPodcasts()
        reloadAlbums()
        scope.launch { importHealth.collect { reportHealth(it) } }
    }

    fun setPrefs(prefs: LibraryPrefs) {
        prefsState.value = prefs
        scope.launch { library.setPrefs(prefs) }
    }

    fun dismissNotice() = notices.dismiss()

    private fun post(
        notice: LibraryNotice,
        undoAction: (suspend () -> LibraryNotice)? = null,
    ) = notices.post(notice, undoAction)

    fun removeSaved(items: List<SavedPlaylist>) {
        if (items.isEmpty()) return
        scope.launch {
            when (val r = library.remove(items.map { it.playlist.id })) {
                is Outcome.Err -> post(noticeForError(r.error))
                is Outcome.Ok ->
                    if (items.size == 1) {
                        post(LibraryNotice.RemovedFromCollection(items[0].playlist.title))
                    } else {
                        val names = items.map { it.playlist.title }
                        post(LibraryNotice.PlaylistsDeleted(items.size)) {
                            restoreNotice(names, restoreDeleted(items) { library.upsert(it.playlist) })
                        }
                    }
            }
        }
    }

    fun deleteMine(ids: List<String>) {
        if (ids.isEmpty()) return
        scope.launch {
            when (val r = mine.delete(ids)) {
                is Outcome.Err -> post(noticeForError(r.error))
                is Outcome.Ok -> {
                    val deleted = r.value
                    val names = deleted.map { it.name }
                    val sourceIds = deleted.mapNotNull { it.sourceId }
                    if (sourceIds.isNotEmpty()) library.remove(sourceIds)
                    post(deletedNotice(names)) {
                        val result: RestoreResult = restoreDeleted(deleted) { mine.restore(it) }
                        restoreNotice(names, result)
                    }
                }
            }
        }
    }

    fun deleteEntries(
        savedItems: List<SavedPlaylist>,
        mineIds: List<String>,
    ) {
        if (savedItems.isEmpty() && mineIds.isEmpty()) return
        scope.launch {
            var deletedMine = emptyList<UserPlaylist>()
            if (mineIds.isNotEmpty()) {
                when (val r = mine.delete(mineIds)) {
                    is Outcome.Err -> {
                        post(noticeForError(r.error))
                        return@launch
                    }
                    is Outcome.Ok -> deletedMine = r.value
                }
            }
            val sourceIds = deletedMine.mapNotNull { it.sourceId }
            val savedIds = savedItems.map { it.playlist.id } + sourceIds
            if (savedIds.isNotEmpty()) library.remove(savedIds)
            val names = deletedMine.map { it.name } + savedItems.map { it.playlist.title }
            post(deletedNotice(names)) {
                val a = restoreDeleted(deletedMine) { mine.restore(it) }
                val b = restoreDeleted(savedItems) { library.upsert(it.playlist) }
                restoreNotice(names, a + b)
            }
        }
    }

    fun rename(
        id: String,
        name: String,
        onResult: (LibraryNotice?) -> Unit,
    ) {
        scope.launch {
            when (val r = mine.rename(id, name)) {
                is Outcome.Ok -> {
                    post(LibraryNotice.Renamed(r.value.name))
                    onResult(null)
                }
                is Outcome.Err -> onResult(noticeForError(r.error))
            }
        }
    }

    fun setPinned(
        id: String,
        pinned: Boolean,
    ) {
        scope.launch {
            when (val r = mine.setPinned(id, pinned)) {
                is Outcome.Ok -> post(LibraryNotice.PinChanged(pinned))
                is Outcome.Err -> post(noticeForError(r.error))
            }
        }
    }

    fun notify(notice: LibraryNotice) = notices.post(notice)

    fun undoLast() {
        val action = notices.takeUndo() ?: return
        scope.launch { post(action()) }
    }

    fun create(
        name: String,
        onCreated: (String) -> Unit = {},
    ) {
        scope.launch {
            when (val r = mine.create(name)) {
                is Outcome.Err -> post(noticeForError(r.error))
                is Outcome.Ok -> onCreated(r.value.id)
            }
        }
    }
}
