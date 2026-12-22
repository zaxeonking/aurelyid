package id.my.aurely.shared.domain.download.transfer

import id.my.aurely.shared.domain.download.isValidAudioFileName
import id.my.aurely.shared.domain.download.isValidCoverFileName
import id.my.aurely.shared.domain.download.isValidDownloadKey

object DownloadLayout {
    const val DOWNLOAD_DIR: String = "download"
    const val COVER_DIR: String = "$DOWNLOAD_DIR/covers"
    const val LYRICS_DIR: String = "$DOWNLOAD_DIR/lyrics"
    const val META_DIR: String = "$DOWNLOAD_DIR/meta"

    fun partName(key: String): String? = if (isValidDownloadKey(key)) "$key.part.mp3" else null

    fun partPath(key: String): String? = partName(key)?.let { "$DOWNLOAD_DIR/$it" }

    fun audioPath(fileName: String): String? = if (isValidAudioFileName(fileName)) "$DOWNLOAD_DIR/$fileName" else null

    fun coverPath(fileName: String): String? = if (isValidCoverFileName(fileName)) "$COVER_DIR/$fileName" else null

    fun metaPath(key: String): String? = if (isValidDownloadKey(key)) "$META_DIR/$key.json" else null
}
