package id.my.aurely.shared.library

import id.my.aurely.shared.core.error.MvError
import id.my.aurely.shared.core.error.StorageError
import id.my.aurely.shared.domain.download.BulkEnqueueResult
import id.my.aurely.shared.domain.download.EnqueueResult
import id.my.aurely.shared.domain.player.QueueAddResult
import id.my.aurely.shared.domain.playlist.BulkAddResult
import id.my.aurely.shared.domain.playlist.TransferMode
import id.my.aurely.shared.domain.playlist.TransferResult

sealed interface LibraryNotice {
    data class RemovedFromCollection(
        val title: String,
    ) : LibraryNotice

    data class PlaylistsDeleted(
        val count: Int,
    ) : LibraryNotice

    data class PlaylistDeleted(
        val name: String,
    ) : LibraryNotice

    data class PlaylistsRestored(
        val count: Int,
    ) : LibraryNotice

    data class PlaylistRestored(
        val name: String,
    ) : LibraryNotice

    data object RestoreIncomplete : LibraryNotice

    data class Renamed(
        val name: String,
    ) : LibraryNotice

    data class PinChanged(
        val pinned: Boolean,
    ) : LibraryNotice

    data class PodcastMoved(
        val name: String,
        val toPodcasts: Boolean,
    ) : LibraryNotice

    data class TracksRemoved(
        val count: Int,
    ) : LibraryNotice

    data class Transferred(
        val mode: TransferMode,
        val result: TransferResult,
        val toName: String,
        val podcast: Boolean = false,
    ) : LibraryNotice

    data class PodcastUpdate(
        val result: PodcastUpdateOne,
    ) : LibraryNotice

    data class AddedToPlaylist(
        val name: String,
    ) : LibraryNotice

    data class TracksAdded(
        val name: String,
        val result: BulkAddResult,
    ) : LibraryNotice

    data class PlaylistCreated(
        val name: String,
    ) : LibraryNotice

    data class RefreshUpToDate(
        val total: Int,
    ) : LibraryNotice

    data class RefreshAdded(
        val added: Int,
    ) : LibraryNotice

    data class ManualPinned(
        val title: String,
    ) : LibraryNotice

    data object ManualPinFailed : LibraryNotice

    data class BulkDownload(
        val result: BulkEnqueueResult,
    ) : LibraryNotice

    data class TrackDownload(
        val result: EnqueueResult,
    ) : LibraryNotice

    data class SyncDownload(
        val added: Int,
        val result: BulkEnqueueResult,
    ) : LibraryNotice

    data object BookmarkAdded : LibraryNotice

    data object RadioStarted : LibraryNotice

    data object RadioNothingFound : LibraryNotice

    data class ManualPinCleared(
        val title: String,
    ) : LibraryNotice

    data class PlaylistFromSource(
        val name: String,
        val added: Int,
        val existed: Boolean,
        val auto: Boolean,
        val album: Boolean = false,
    ) : LibraryNotice

    data class QueueResult(
        val result: QueueAddResult,
    ) : LibraryNotice

    data class LikeChanged(
        val liked: Boolean,
        val podcast: Boolean = false,
    ) : LibraryNotice

    data object OfflineBlocked : LibraryNotice

    data class Failure(
        val reason: StorageError,
    ) : LibraryNotice

    data object ServerProblem : LibraryNotice

    data object Generic : LibraryNotice

    val undoable: Boolean get() = this is PlaylistsDeleted || this is PlaylistDeleted
}

fun storageErrorKey(error: StorageError): String =
    when (error) {
        StorageError.Invalid -> "invalid"
        StorageError.Limit -> "limit"
        StorageError.Duplicate -> "duplicate"
        StorageError.DuplicateName -> "duplicateName"
        StorageError.Protected -> "protected"
        StorageError.Missing -> "missing"
    }

fun noticeForError(error: MvError): LibraryNotice =
    when (error) {
        is MvError.Storage -> LibraryNotice.Failure(error.error)
        is MvError.Network, is MvError.BadResponse -> LibraryNotice.ServerProblem
        else -> LibraryNotice.Generic
    }

fun deletedNotice(names: List<String>): LibraryNotice =
    if (names.size == 1) LibraryNotice.PlaylistDeleted(names[0]) else LibraryNotice.PlaylistsDeleted(names.size)

fun tracksRemovedNotice(count: Int): LibraryNotice = LibraryNotice.TracksRemoved(count)
