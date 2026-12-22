package id.my.aurely.app.lyrics

import android.content.Context
import android.os.SystemClock
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import id.my.aurely.app.AurelyApp
import id.my.aurely.shared.data.storage.FeatureFlagKeys
import id.my.aurely.shared.data.storage.StoredFlag
import id.my.aurely.shared.domain.lyrics.LyricIndexBackfill
import id.my.aurely.shared.domain.lyrics.lyricBackfillCandidates
import kotlinx.coroutines.flow.first

class LyricIndexWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    private val app get() = applicationContext as AurelyApp

    override suspend fun doWork(): Result {
        if (!StoredFlag(app.keyValueStore, FeatureFlagKeys.LYRIC_INDEX_AUTO, default = true).get()) return Result.success()
        val downloads = app.downloadRepository.downloads().first().map { it.track }
        val playlists = app.userPlaylistRepository.playlists().first()
        val candidates = lyricBackfillCandidates(playlists, downloads)
        if (candidates.isEmpty()) return Result.success()
        val deadline = SystemClock.elapsedRealtime() + BUDGET_MS
        LyricIndexBackfill(
            store = app.keyValueStore,
            index = app.lyricsHost.index,
            prefetch = app.lyricsHost.loader::prefetch,
            nowMs = { System.currentTimeMillis() },
        ).run(candidates) { !isStopped && SystemClock.elapsedRealtime() < deadline }
        return Result.success()
    }

    private companion object {
        const val BUDGET_MS = 8L * 60_000L
    }
}
