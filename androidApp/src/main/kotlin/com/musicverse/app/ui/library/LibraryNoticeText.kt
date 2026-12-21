package com.musicverse.app.ui.library

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.musicverse.app.R
import com.musicverse.shared.core.error.StorageError
import com.musicverse.shared.domain.download.BulkEnqueueResult
import com.musicverse.shared.domain.download.EnqueueResult
import com.musicverse.shared.domain.player.QueueAddResult
import com.musicverse.shared.domain.playlist.TransferMode
import com.musicverse.shared.library.LibraryNotice
import com.musicverse.shared.library.PodcastUpdateStatus
import com.musicverse.shared.library.TransferTone
import com.musicverse.shared.library.transferTone

/** Teks Indonesia untuk [LibraryNotice] (teks baku legacy; PAR-LIB-04, PAR-MYPL-*). */
@Composable
fun libraryNoticeText(notice: LibraryNotice): String =
    when (notice) {
        is LibraryNotice.RemovedFromCollection -> stringResource(R.string.notice_removed_collection, notice.title)
        is LibraryNotice.PlaylistsDeleted -> stringResource(R.string.notice_playlists_deleted, notice.count)
        is LibraryNotice.PlaylistDeleted -> stringResource(R.string.notice_playlist_deleted, notice.name)
        is LibraryNotice.PlaylistsRestored -> stringResource(R.string.notice_playlists_restored, notice.count)
        is LibraryNotice.PlaylistRestored -> stringResource(R.string.notice_playlist_restored, notice.name)
        LibraryNotice.RestoreIncomplete -> stringResource(R.string.notice_restore_incomplete)
        is LibraryNotice.Renamed -> stringResource(R.string.notice_renamed, notice.name)
        is LibraryNotice.PinChanged -> stringResource(if (notice.pinned) R.string.notice_pin_on else R.string.notice_pin_off)
        is LibraryNotice.PodcastMoved ->
            stringResource(if (notice.toPodcasts) R.string.notice_podcast_on else R.string.notice_podcast_off, notice.name)
        is LibraryNotice.TracksRemoved ->
            if (notice.count == 1) {
                stringResource(R.string.notice_tracks_removed_one)
            } else {
                stringResource(R.string.notice_tracks_removed_many, notice.count)
            }
        is LibraryNotice.Transferred -> transferText(notice)
        is LibraryNotice.PodcastUpdate ->
            when (notice.result.status) {
                PodcastUpdateStatus.Updated -> stringResource(R.string.notice_podcast_updated, notice.result.added)
                PodcastUpdateStatus.UpToDate -> stringResource(R.string.notice_podcast_uptodate)
                PodcastUpdateStatus.NotFound -> stringResource(R.string.notice_podcast_notfound)
                PodcastUpdateStatus.Failed -> stringResource(R.string.notice_podcast_failed)
            }
        is LibraryNotice.AddedToPlaylist -> stringResource(R.string.notice_added_one, notice.name)
        is LibraryNotice.TracksAdded ->
            when {
                notice.result.added == 0 -> stringResource(R.string.notice_added_none, notice.result.skipped)
                notice.result.skipped == 0 -> stringResource(R.string.notice_added_many, notice.result.added, notice.name)
                else -> stringResource(R.string.notice_added_many_skipped, notice.result.added, notice.name, notice.result.skipped)
            }
        is LibraryNotice.PlaylistFromSource ->
            when {
                notice.auto -> stringResource(R.string.notice_source_auto, notice.name, notice.added)
                !notice.existed && notice.album -> stringResource(R.string.notice_source_added_album, notice.name, notice.added)
                !notice.existed -> stringResource(R.string.notice_source_added, notice.name, notice.added)
                notice.added > 0 -> stringResource(R.string.notice_source_more, notice.added, notice.name)
                else -> stringResource(R.string.notice_source_complete, notice.name)
            }
        is LibraryNotice.RefreshUpToDate -> stringResource(R.string.notice_refresh_uptodate, notice.total)
        is LibraryNotice.RefreshAdded -> stringResource(R.string.notice_refresh_added, notice.added)
        is LibraryNotice.BulkDownload -> bulkDownloadNoticeText(notice.result)
        is LibraryNotice.TrackDownload ->
            stringResource(
                when (notice.result) {
                    EnqueueResult.Queued -> R.string.notice_track_download_started
                    EnqueueResult.Already -> R.string.notice_track_download_already
                    EnqueueResult.Busy -> R.string.notice_bulk_busy
                    EnqueueResult.Unsupported -> R.string.notice_bulk_unsupported
                },
            )
        is LibraryNotice.SyncDownload -> {
            val tail = bulkDownloadNoticeText(notice.result)
            if (notice.added > 0) {
                stringResource(R.string.notice_sync_added, notice.added, tail)
            } else {
                stringResource(R.string.notice_sync_uptodate, tail)
            }
        }
        is LibraryNotice.ManualPinned -> stringResource(R.string.notice_pinned, notice.title)
        LibraryNotice.ManualPinFailed -> stringResource(R.string.notice_pin_failed)
        LibraryNotice.BookmarkAdded -> stringResource(R.string.notice_bookmark_added)
        LibraryNotice.RadioStarted -> stringResource(R.string.notice_radio_started)
        LibraryNotice.RadioNothingFound -> stringResource(R.string.notice_radio_nothing)
        is LibraryNotice.ManualPinCleared -> stringResource(R.string.notice_pin_cleared)
        is LibraryNotice.PlaylistCreated -> stringResource(R.string.notice_created, notice.name)
        is LibraryNotice.QueueResult ->
            stringResource(
                when (notice.result) {
                    QueueAddResult.Started -> R.string.queue_result_started
                    QueueAddResult.Added -> R.string.queue_result_added
                    QueueAddResult.Moved -> R.string.queue_result_moved
                    QueueAddResult.Duplicate -> R.string.queue_result_duplicate
                    QueueAddResult.Current -> R.string.queue_result_current
                    QueueAddResult.Blocked -> R.string.queue_result_blocked
                    QueueAddResult.WrongKind -> R.string.queue_result_wrong_kind
                },
            )
        is LibraryNotice.LikeChanged ->
            stringResource(
                when {
                    notice.podcast && notice.liked -> R.string.swipe_liked_podcast
                    notice.podcast -> R.string.swipe_unliked_podcast
                    notice.liked -> R.string.swipe_liked
                    else -> R.string.swipe_unliked
                },
            )
        LibraryNotice.OfflineBlocked -> stringResource(R.string.offline_block)
        is LibraryNotice.Failure ->
            stringResource(
                when (notice.reason) {
                    StorageError.Invalid -> R.string.notice_err_invalid
                    StorageError.Limit -> R.string.notice_err_limit
                    StorageError.Duplicate -> R.string.notice_err_duplicate
                    StorageError.DuplicateName -> R.string.notice_err_duplicate_name
                    StorageError.Protected -> R.string.notice_err_protected
                    StorageError.Missing -> R.string.notice_err_missing
                },
            )
        LibraryNotice.ServerProblem -> stringResource(R.string.notice_server_problem)
        LibraryNotice.Generic -> stringResource(R.string.notice_generic)
    }

/** Kalimat salin/pindah menurut nada hasil (`transferTone`); sisa "sudah ada / tidak muat" ditambahkan di belakang. */
@Composable
private fun transferText(notice: LibraryNotice.Transferred): String {
    val r = notice.result
    return when (transferTone(r)) {
        TransferTone.AllDuplicates -> stringResource(if (notice.podcast) R.string.notice_pod_transfer_all_dup else R.string.notice_transfer_all_dup, notice.toName)
        TransferTone.NoRoom -> stringResource(if (notice.podcast) R.string.notice_pod_transfer_no_room else R.string.notice_transfer_no_room, notice.toName)
        TransferTone.Done -> {
            val base =
                stringResource(
                    when {
                        notice.podcast && notice.mode == TransferMode.Copy -> R.string.notice_pod_transfer_copy
                        notice.podcast -> R.string.notice_pod_transfer_move
                        notice.mode == TransferMode.Copy -> R.string.notice_transfer_copy
                        else -> R.string.notice_transfer_move
                    },
                    r.added,
                    notice.toName,
                )
            if (r.duplicates + r.kept > 0) base + " " + stringResource(R.string.notice_transfer_extra, r.duplicates, r.kept) else base
        }
    }
}

/** Padanan `bulkDownloadText` legacy (teks baku; `DownloadRules.bulkDownloadText` jadi acuan tes). */
@Composable
private fun bulkDownloadNoticeText(r: BulkEnqueueResult): String {
    return when {
        r.unsupported -> stringResource(R.string.notice_bulk_unsupported)
        r.queued == 0 ->
            stringResource(if (r.already > 0) R.string.notice_bulk_all_done else R.string.notice_bulk_busy)
        r.already + r.busy > 0 -> stringResource(R.string.notice_bulk_started_skipped, r.queued, r.already + r.busy)
        else -> stringResource(R.string.notice_bulk_started, r.queued)
    }
}
