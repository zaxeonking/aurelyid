package com.musicverse.shared.domain.download.transfer

import com.musicverse.shared.domain.download.isValidAudioFileName
import com.musicverse.shared.domain.download.isValidCoverFileName
import com.musicverse.shared.domain.download.isValidDownloadKey

/**
 * Tata letak folder unduhan, relatif ke folder data aplikasi (`offline.ts`: `DOWNLOAD_DIR`, `COVER_DIR`, `META_DIR`,
 * `LYRICS_DIR`). Sama dengan legacy supaya unduhan lama tetap ditemukan.
 */
object DownloadLayout {
    const val DOWNLOAD_DIR: String = "download"
    const val COVER_DIR: String = "$DOWNLOAD_DIR/covers"
    const val LYRICS_DIR: String = "$DOWNLOAD_DIR/lyrics"
    const val META_DIR: String = "$DOWNLOAD_DIR/meta"

    /** Berkas sementara; berakhiran `.mp3` supaya durasinya bisa dibaca sebelum dianggap sah (`downloadOne`). */
    fun partName(key: String): String? = if (isValidDownloadKey(key)) "$key.part.mp3" else null

    /** Jalur relatif berkas sementara, atau null bila [key] tak sah (mencegah path traversal). */
    fun partPath(key: String): String? = partName(key)?.let { "$DOWNLOAD_DIR/$it" }

    /** Jalur relatif berkas audio jadi; null bila [fileName] bukan nama audio polos. */
    fun audioPath(fileName: String): String? = if (isValidAudioFileName(fileName)) "$DOWNLOAD_DIR/$fileName" else null

    fun coverPath(fileName: String): String? = if (isValidCoverFileName(fileName)) "$COVER_DIR/$fileName" else null

    /** `download/meta/<key>.json` (jurnal metadata). */
    fun metaPath(key: String): String? = if (isValidDownloadKey(key)) "$META_DIR/$key.json" else null
}
