package com.musicverse.shared.data.storage

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.error.StorageError
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.domain.download.Download
import com.musicverse.shared.domain.download.DownloadSettings
import com.musicverse.shared.domain.download.SavedDownloadQueue
import com.musicverse.shared.domain.repository.DownloadRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/**
 * [DownloadRepository] di memori untuk tes dan pengembangan (pasangan [InMemoryKeyValueStore]). Memakai aturan murni
 * yang sama dengan [SqlDownloadRepository] ([isStorableDownload], [upsertDownload], [mergeMissingDownloads]), jadi
 * tesnya juga menjaga perilaku SQL. Aman dipakai bersamaan.
 */
class InMemoryDownloadRepository : DownloadRepository {
    private val items = MutableStateFlow<List<Download>>(emptyList())
    private val queue = MutableStateFlow(SavedDownloadQueue(emptyList(), emptyList()))
    private val settingsState = MutableStateFlow(DownloadSettings())

    override fun downloads(): Flow<List<Download>> = items

    override suspend fun downloadedKeys(): Set<String> = items.value.mapTo(LinkedHashSet()) { it.key }

    override suspend fun saveDownload(download: Download): AppResult<Unit> {
        if (!isStorableDownload(download)) return Outcome.Err(MvError.Storage(StorageError.Invalid))
        items.update { upsertDownload(it, download) }
        return Outcome.Ok(Unit)
    }

    override suspend fun removeDownloads(keys: Set<String>): AppResult<List<Download>> {
        var removed: List<Download> = emptyList()
        items.update { list ->
            val (gone, kept) = list.partition { it.key in keys }
            removed = gone
            kept
        }
        return Outcome.Ok(removed)
    }

    override suspend fun replaceDownloads(downloads: List<Download>): AppResult<Unit> {
        items.value = downloads.filter { isStorableDownload(it) }
        return Outcome.Ok(Unit)
    }

    override suspend fun addMissingDownloads(downloads: List<Download>): AppResult<Int> {
        var added = 0
        items.update { list ->
            val merge = mergeMissingDownloads(list, downloads)
            added = merge.added
            merge.list
        }
        return Outcome.Ok(added)
    }

    override suspend fun loadQueue(): SavedDownloadQueue = queue.value

    override suspend fun saveQueue(saved: SavedDownloadQueue): AppResult<Unit> {
        queue.value = saved
        return Outcome.Ok(Unit)
    }

    override suspend fun settings(): DownloadSettings = settingsState.value

    override suspend fun setSettings(settings: DownloadSettings): AppResult<Unit> {
        settingsState.value = settings
        return Outcome.Ok(Unit)
    }
}
