package id.my.aurely.shared.domain.download

import id.my.aurely.shared.core.text.collapseJsWhitespace
import id.my.aurely.shared.core.text.trimJs
import id.my.aurely.shared.domain.track.LOCAL_KEY_PREFIX
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.domain.track.extractSpotifyTrackLink
import id.my.aurely.shared.domain.track.localIdOf

const val MIN_VALID_DOWNLOAD_BYTES = 100L * 1024L

const val MIN_DOWNLOAD_BYTES_PER_SECOND = 5000L

val AUDIO_FILE_EXTENSIONS: List<String> = listOf("mp3", "m4a", "aac", "ogg", "flac", "webm", "wav")

private val KEY_PATTERN = Regex("[A-Za-z0-9_-]+")
private val COVER_FILE_PATTERN = Regex("[A-Za-z0-9_-]+\\.jpg")
private val AUDIO_FILE_PATTERN = Regex("([A-Za-z0-9_-]+)\\.(?:${AUDIO_FILE_EXTENSIONS.joinToString("|")})")

data class Download(
    val key: String,
    val track: Track,
    val fileName: String,
    val coverFileName: String?,
    val bytes: Long,
    val savedAt: Long,
    val tagged: Boolean,
)

fun isValidDownloadKey(key: String): Boolean = KEY_PATTERN.matches(key)

fun isValidAudioFileName(fileName: String): Boolean = AUDIO_FILE_PATTERN.matches(fileName)

fun audioFileBaseName(fileName: String): String? = AUDIO_FILE_PATTERN.matchEntire(fileName)?.groupValues?.get(1)

fun isValidCoverFileName(fileName: String): Boolean = COVER_FILE_PATTERN.matches(fileName)

fun isTooSmallForDuration(
    bytes: Long,
    expectedSeconds: Int?,
): Boolean =
    expectedSeconds != null &&
        expectedSeconds > 0 &&
        bytes < expectedSeconds.toLong() * MIN_DOWNLOAD_BYTES_PER_SECOND

fun isCorruptDownloadFile(
    bytes: Long,
    expectedSeconds: Int?,
): Boolean = bytes < MIN_VALID_DOWNLOAD_BYTES || isTooSmallForDuration(bytes, expectedSeconds)

fun downloadKeyOf(
    title: String,
    artists: String?,
    url: String?,
): String {
    localIdOf(url)?.let { return "$LOCAL_KEY_PREFIX$it" }
    extractSpotifyTrackLink(url.orEmpty())?.let { return "sp-${it.substringAfterLast('/')}" }
    val text = "$title|${artists.orEmpty()}".lowercase().collapseJsWhitespace().trimJs()
    var hash = 5381L
    for (ch in text) hash = ((hash shl 5) + hash + ch.code) and 0xFFFFFFFFL
    return "tt-${hash.toString(36)}"
}

fun downloadKeyOf(track: Track): String = downloadKeyOf(track.title, track.artistText, track.externalUrl)

fun List<Download>.findDownload(track: Track): Download? {
    val key = downloadKeyOf(track)
    return firstOrNull { it.key == key }
}

fun List<Download>.totalBytes(): Long = sumOf { it.bytes }
