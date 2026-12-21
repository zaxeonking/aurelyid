package com.musicverse.app.podcast

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.musicverse.app.MusicVerseApp

/**
 * Cek episode baru semua podcast yang diikuti, lalu taruh di paling atas playlist-nya. Pembungkus tipis: keputusan ada di
 * [com.musicverse.shared.library.PodcastAutoUpdater] (teruji tanpa Android). Gagal jaringan = coba lagi (maks. [MAX_ATTEMPTS]).
 */
class PodcastUpdateWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    private val app get() = applicationContext as MusicVerseApp

    override suspend fun doWork(): Result {
        val summary = app.podcastAutoUpdater.updateAll()
        return if (summary.failed > 0 && summary.added == 0 && runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.success()
    }

    private companion object {
        const val MAX_ATTEMPTS = 3
    }
}
