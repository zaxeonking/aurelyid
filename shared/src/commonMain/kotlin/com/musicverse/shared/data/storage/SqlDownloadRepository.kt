package com.musicverse.shared.data.storage

import app.cash.sqldelight.coroutines.asFlow
import com.musicverse.shared.core.coroutines.guarded
import com.musicverse.shared.core.dispatch.AppDispatchers
import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.error.StorageError
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.db.MusicVerseDb
import com.musicverse.shared.domain.download.APP_DEFAULT_DOWNLOAD_SETTINGS
import com.musicverse.shared.domain.download.DEFAULT_DOWNLOAD_QUALITY
import com.musicverse.shared.domain.download.Download
import com.musicverse.shared.domain.download.DownloadQuality
import com.musicverse.shared.domain.download.DownloadSettings
import com.musicverse.shared.domain.download.FailedDownload
import com.musicverse.shared.domain.download.SavedDownloadQueue
import com.musicverse.shared.domain.download.isValidAudioFileName
import com.musicverse.shared.domain.download.isValidCoverFileName
import com.musicverse.shared.domain.download.isValidDownloadKey
import com.musicverse.shared.domain.repository.DownloadRepository
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/** Batas aman jumlah `?` per kueri `IN (...)` (SQLite lama membatasi 999). */
private const val KEY_CHUNK = 500

/**
 * [DownloadRepository] di atas SQLDelight. Semua tulis = satu transaksi; semua akses di dispatcher I/O. Galat tulis
 * menjadi `Err(Unexpected(kind))` lewat [guarded].
 *
 * Pembacaan membuang baris yang melanggar invarian [Download] (kunci/nama berkas tidak sah): basis data bisa rusak atau
 * diubah dari luar, dan nama berkas akan digabung dengan folder unduhan.
 */
class SqlDownloadRepository(
    private val db: MusicVerseDb,
    private val dispatchers: AppDispatchers,
) : DownloadRepository {
    private val q get() = db.downloadQueries

    override fun downloads(): Flow<List<Download>> =
        q
            .selectItems { key, title, artistText, album, durationSeconds, coverUrl, externalUrl, fileName, coverFileName, bytes, savedAt, tagged ->
             listOfNotNull(downloadOf(key, title, artistText, album, durationSeconds, coverUrl, externalUrl, fileName, coverFileName, bytes, savedAt, tagged))
             }
            .asFlow()
            .map { query -> withContext(dispatchers.io) { query.executeAsList().flatten() } }

    override suspend fun downloadedKeys(): Set<String> =
        withContext(dispatchers.io) {
            q.selectItemKeys().executeAsList().filterTo(LinkedHashSet()) { isValidDownloadKey(it) }
        }

    override suspend fun saveDownload(download: Download): AppResult<Unit> {
        if (!isStorableDownload(download)) return Outcome.Err(MvError.Storage(StorageError.Invalid))
        return guarded {
            withContext(dispatchers.io) {
                db.transaction {
                    val positions = q.selectItemPositionsOfKey(download.key).executeAsList()
                    if (positions.isEmpty()) {
                        insertItem(q.maxItemPosition().executeAsOne() + 1, download)
                    } else {
                        updateItem(positions.first(), download)
                        for (extra in positions.drop(1)) q.deleteItemAt(extra)
                    }
                }
            }
            Outcome.Ok(Unit)
        }
    }

    override suspend fun removeDownloads(keys: Set<String>): AppResult<List<Download>> {
        if (keys.isEmpty()) return Outcome.Ok(emptyList())
        return guarded {
            val removed =
                withContext(dispatchers.io) {
                    db.transactionWithResult {
                        val out = ArrayList<Download>()
                        for (chunk in keys.chunked(KEY_CHUNK)) {
                            out += q.selectItemsByKeys(chunk){ key, title, artistText, album, durationSeconds, coverUrl, externalUrl, fileName, coverFileName, bytes, savedAt, tagged ->
                             listOfNotNull(downloadOf(key, title, artistText, album, durationSeconds, coverUrl, externalUrl, fileName, coverFileName, bytes, savedAt, tagged))
                             }.executeAsList().flatten()
                            q.deleteItemsByKeys(chunk)
                        }
                        out
                    }
                }
            Outcome.Ok(removed)
        }
    }

    override suspend fun replaceDownloads(downloads: List<Download>): AppResult<Unit> =
        guarded {
            withContext(dispatchers.io) {
                db.transaction {
                    q.deleteAllItems()
                    var position = 0L
                    for (item in downloads) if (isStorableDownload(item)) insertItem(position++, item)
                }
            }
            Outcome.Ok(Unit)
        }

    override suspend fun addMissingDownloads(downloads: List<Download>): AppResult<Int> =
        guarded {
            val added =
                withContext(dispatchers.io) {
                    db.transactionWithResult {
                        val seen = q.selectItemKeys().executeAsList().toHashSet()
                        var position = q.maxItemPosition().executeAsOne() + 1
                        var count = 0
                        for (item in downloads) {
                            if (!isStorableDownload(item) || !seen.add(item.key)) continue
                            insertItem(position++, item)
                            count++
                        }
                        count
                    }
                }
            Outcome.Ok(added)
        }

    override suspend fun loadQueue(): SavedDownloadQueue =
        withContext(dispatchers.io) {
            db.transactionWithResult {
                SavedDownloadQueue(
                    queue = q.selectQueueTracks(::trackOf).executeAsList(),
                    failed =
                        q
                            .selectFailed { id, title, artist, album, seconds, cover, url, isrc, message ->
                                FailedDownload(trackOf(id, title, artist, album, seconds, cover, url, isrc), message)
                            }.executeAsList(),
                )
            }
        }

    override suspend fun saveQueue(saved: SavedDownloadQueue): AppResult<Unit> =
        guarded {
            withContext(dispatchers.io) {
                db.transaction {
                    q.deleteQueueTracks()
                    q.deleteFailed()
                    for ((pos, t) in saved.queue.withIndex()) {
                        q.insertQueueTrack(
                            pos.toLong(), t.id.value, t.title, t.artistText, t.album,
                            t.durationSeconds?.toLong(), t.coverUrl, t.externalUrl, t.isrc,
                        )
                    }
                    for ((pos, f) in saved.failed.withIndex()) {
                        val t = f.track
                        q.insertFailed(
                            pos.toLong(), t.id.value, t.title, t.artistText, t.album,
                            t.durationSeconds?.toLong(), t.coverUrl, t.externalUrl, t.isrc, f.message,
                        )
                    }
                }
            }
            Outcome.Ok(Unit)
        }

    override suspend fun settings(): DownloadSettings =
        withContext(dispatchers.io) {
            q
                .selectSettings { wifi, charging, export, quality, fallback ->
                    DownloadSettings(
                        wifiOnly = wifi,
                        chargingOnly = charging,
                        exportMusic = export,
                        quality = DownloadQuality.fromStoredName(quality) ?: DEFAULT_DOWNLOAD_QUALITY,
                        thirdPartyFallback = fallback,
                    )
                }.executeAsOneOrNull() ?: APP_DEFAULT_DOWNLOAD_SETTINGS
        }

    override suspend fun setSettings(settings: DownloadSettings): AppResult<Unit> =
        guarded {
            withContext(dispatchers.io) {
                q.upsertSettings(
                    settings.wifiOnly, settings.chargingOnly, settings.exportMusic,
                    settings.quality.storedName, settings.thirdPartyFallback,
                )
            }
            Outcome.Ok(Unit)
        }

    private fun insertItem(
        position: Long,
        d: Download,
    ) {
        val t = d.track
        q.insertItem(
            position, d.key, t.title, t.artistText, t.album, t.durationSeconds?.toLong(), t.coverUrl, t.externalUrl,
            d.fileName, d.coverFileName, d.bytes, d.savedAt, d.tagged,
        )
    }

    private fun updateItem(
        position: Long,
        d: Download,
    ) {
        val t = d.track
        q.updateItemAt(
            d.key, t.title, t.artistText, t.album, t.durationSeconds?.toLong(), t.coverUrl, t.externalUrl,
            d.fileName, d.coverFileName, d.bytes, d.savedAt, d.tagged, position,
        )
    }
}

/** Baris `download_item` -> [Download]; null bila kunci atau nama berkas audio tidak sah. Sampul tak sah -> null. */
private fun downloadOf(
    key: String,
    title: String,
    artistText: String,
    album: String,
    durationSeconds: Long?,
    coverUrl: String?,
    externalUrl: String?,
    fileName: String,
    coverFileName: String?,
    bytes: Long,
    savedAt: Long,
    tagged: Boolean,
): Download? {
    if (!isValidDownloadKey(key) || !isValidAudioFileName(fileName)) return null
    return Download(
        key = key,
        track =
            Track(
                id = TrackId(key),
                title = title,
                artistText = artistText,
                album = album,
                durationSeconds = durationSeconds?.toInt(),
                coverUrl = coverUrl,
                externalUrl = externalUrl,
                isrc = null,
            ),
        fileName = fileName,
        coverFileName = coverFileName?.takeIf { isValidCoverFileName(it) },
        bytes = bytes,
        savedAt = savedAt,
        tagged = tagged,
    )
}
