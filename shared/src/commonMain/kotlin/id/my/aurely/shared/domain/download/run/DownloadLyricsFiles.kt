package id.my.aurely.shared.domain.download.run

import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.data.dto.parseJsonText
import id.my.aurely.shared.data.stored.encodeLyricsResult
import id.my.aurely.shared.data.stored.parseStoredLyricsResult
import id.my.aurely.shared.domain.download.downloadKeyOf
import id.my.aurely.shared.domain.download.isValidDownloadKey
import id.my.aurely.shared.domain.download.transfer.DownloadLayout
import id.my.aurely.shared.domain.lyrics.lacksRequiredCredit
import id.my.aurely.shared.domain.lyrics.LyricsFetcher
import id.my.aurely.shared.domain.lyrics.LyricsResult
import id.my.aurely.shared.domain.lyrics.OfflineLyricsStore
import id.my.aurely.shared.domain.lyrics.isStorable
import id.my.aurely.shared.domain.track.Track
import kotlinx.coroutines.CancellationException

interface TextFilePort {
    suspend fun read(path: String): String?

    suspend fun write(
        path: String,
        text: String,
    ): Boolean
}

fun lyricsFilePath(key: String): String? =
    if (isValidDownloadKey(key)) "${DownloadLayout.LYRICS_DIR}/$key.json" else null

class DownloadLyricsFiles(
    private val files: TextFilePort,
) {
    suspend fun read(key: String): LyricsResult? {
        val path = lyricsFilePath(key) ?: return null
        val text = files.read(path) ?: return null
        val element = (parseJsonText(text) as? Outcome.Ok)?.value
        return parseStoredLyricsResult(element)?.takeUnless { it.lacksRequiredCredit() }
    }

    suspend fun write(
        key: String,
        result: LyricsResult,
    ): Boolean {
        if (!result.isStorable()) return false
        val path = lyricsFilePath(key) ?: return false
        val json = encodeLyricsResult(result) ?: return false
        return files.write(path, json)
    }
}

class FileOfflineLyrics(
    private val lyrics: DownloadLyricsFiles,
    private val isDownloaded: suspend (key: String) -> Boolean,
) : OfflineLyricsStore {
    override suspend fun read(track: Track): LyricsResult? = lyrics.read(downloadKeyOf(track))

    override suspend fun save(
        track: Track,
        result: LyricsResult,
    ) {
        val key = downloadKeyOf(track)
        if (isDownloaded(key)) lyrics.write(key, result)
    }
}

class FetchingDownloadLyrics(
    private val fetcher: LyricsFetcher,
    private val lyrics: DownloadLyricsFiles,
) : DownloadLyricsSaver {
    override suspend fun save(
        track: Track,
        key: String,
    ) {
        try {
            if (lyrics.read(key) != null) return
            val fetched = fetcher.fetchLyrics(track)
            if (fetched is Outcome.Ok) lyrics.write(key, fetched.value)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
        }
    }
}
