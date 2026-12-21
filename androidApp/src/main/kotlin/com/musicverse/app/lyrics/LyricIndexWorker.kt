package com.musicverse.app.lyrics

import android.content.Context
import android.os.SystemClock
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.musicverse.app.MusicVerseApp
import com.musicverse.shared.data.storage.FeatureFlagKeys
import com.musicverse.shared.data.storage.StoredFlag
import com.musicverse.shared.domain.lyrics.LyricIndexBackfill
import com.musicverse.shared.domain.lyrics.lyricBackfillCandidates
import kotlinx.coroutines.flow.first

/**
 * Mengisi indeks pencarian lirik untuk lagu di "Lagu Disukai", unduhan, dan playlist yang liriknya belum pernah dibuka,
 * supaya "Dari lirik" di tab Cari langsung bisa menemukannya. Bisa dimatikan lewat [FeatureFlagKeys.LYRIC_INDEX_AUTO]. Hanya pembungkus tipis: pemilihan lagu, jeda antar permintaan, dan catatan "sudah
 * dicoba" ada di [LyricIndexBackfill] (diuji tanpa Android).
 *
 * Berjalan hanya saat HP mengisi daya, baterai tidak lemah, dan ada jaringan (lirik yang belum punya salinan offline
 * dicari ke penyedia). Satu putaran dibatasi [BUDGET_MS] dan jumlah lagu per putaran; sisanya menunggu putaran berikutnya.
 * Episode podcast dilewati (tidak punya lirik).
 */
class LyricIndexWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    private val app get() = applicationContext as MusicVerseApp

    override suspend fun doWork(): Result {
        // Saklar di Pengaturan > Pemutaran: mati = tidak mengisi apa pun (lirik yang sudah terindeks tetap bisa dicari).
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
