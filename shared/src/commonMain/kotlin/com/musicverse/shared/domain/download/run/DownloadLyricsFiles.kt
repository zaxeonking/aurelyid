package com.musicverse.shared.domain.download.run

import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.data.dto.parseJsonText
import com.musicverse.shared.data.stored.encodeLyricsResult
import com.musicverse.shared.data.stored.parseStoredLyricsResult
import com.musicverse.shared.domain.download.downloadKeyOf
import com.musicverse.shared.domain.download.isValidDownloadKey
import com.musicverse.shared.domain.download.transfer.DownloadLayout
import com.musicverse.shared.domain.lyrics.lacksRequiredCredit
import com.musicverse.shared.domain.lyrics.LyricsFetcher
import com.musicverse.shared.domain.lyrics.LyricsResult
import com.musicverse.shared.domain.lyrics.OfflineLyricsStore
import com.musicverse.shared.domain.lyrics.isStorable
import com.musicverse.shared.domain.track.Track
import kotlinx.coroutines.CancellationException

/** Port berkas teks kecil (jalur RELATIF terhadap folder data aplikasi). Implementasi menolak `..` dan awalan `/`. */
interface TextFilePort {
    /** Isi berkas; null bila tak ada atau tak terbaca. */
    suspend fun read(path: String): String?

    /** Tulis atomik (berkas sementara lalu ganti). false bila gagal. */
    suspend fun write(
        path: String,
        text: String,
    ): Boolean
}

/** `download/lyrics/<kunci>.json` (`LYRICS_DIR` legacy), atau null bila kunci tak sah. */
fun lyricsFilePath(key: String): String? =
    if (isValidDownloadKey(key)) "${DownloadLayout.LYRICS_DIR}/$key.json" else null

/**
 * Berkas lirik unduhan (`native/offlineLyrics.ts`): satu JSON per lagu di `download/lyrics/`, bentuk sama dengan
 * cache persisten (`encodeLyricsResult`), jadi berkas dari versi lama tetap terbaca. Isi rusak = tidak ada lirik.
 */
class DownloadLyricsFiles(
    private val files: TextFilePort,
) {
    suspend fun read(key: String): LyricsResult? {
        val path = lyricsFilePath(key) ?: return null
        val text = files.read(path) ?: return null
        val element = (parseJsonText(text) as? Outcome.Ok)?.value
        // Unison/lrc.red tanpa kredit (simpanan lama) dianggap tidak ada, supaya diunduh ulang lengkap.
        return parseStoredLyricsResult(element)?.takeUnless { it.lacksRequiredCredit() }
    }

    /** false bila hasil tak boleh disimpan ("tidak ditemukan"), kunci tak sah, atau penulisan gagal. */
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

/**
 * [OfflineLyricsStore] di atas berkas unduhan: lirik dibaca dari berkas lagu yang sudah diunduh (jalur offline
 * `LyricsLoader`). [save] hanya menulis untuk lagu yang SUDAH diunduh (legacy: lagu lain diabaikan).
 */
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

/**
 * [DownloadLyricsSaver] nyata (`fetchAndSaveLyrics`): setelah lagu selesai diunduh, cari liriknya (rantai sumber yang
 * sama dengan layar lirik, termasuk pilihan sumber pengguna) lalu simpan di samping audio. Usaha terbaik: tidak ketemu,
 * galat jaringan, atau gagal menulis = diam (unduhan tidak pernah gagal karena lirik). Lirik yang sudah tersimpan
 * tidak dicari ulang.
 */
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
            // usaha terbaik
        }
    }
}
