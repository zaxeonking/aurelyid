package com.musicverse.shared.domain.download

import com.musicverse.shared.core.text.collapseJsWhitespace
import com.musicverse.shared.core.text.trimJs
import com.musicverse.shared.domain.track.LOCAL_KEY_PREFIX
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.extractSpotifyTrackLink
import com.musicverse.shared.domain.track.localIdOf

/** Berkas lebih kecil dari ini dianggap rusak, mis. halaman galat HTML tersimpan sebagai audio (`MIN_VALID_BYTES`). */
const val MIN_VALID_DOWNLOAD_BYTES = 100L * 1024L

/** Lagu penuh jarang di bawah ~40 kbps; berkas lebih kecil dari ini untuk durasinya hampir pasti cuplikan. */
const val MIN_DOWNLOAD_BYTES_PER_SECOND = 5000L

/**
 * Ekstensi audio yang dikenali (sesuai ISI berkas saat diunduh; unduhan lama selalu `mp3`). URUTAN dipertahankan:
 * legacy memakainya untuk mencari berkas yang ekstensinya berubah (`initOffline`), dan yang pertama cocok menang.
 */
val AUDIO_FILE_EXTENSIONS: List<String> = listOf("mp3", "m4a", "aac", "ogg", "flac", "webm", "wav")

private val KEY_PATTERN = Regex("[A-Za-z0-9_-]+")
private val COVER_FILE_PATTERN = Regex("[A-Za-z0-9_-]+\\.jpg")
private val AUDIO_FILE_PATTERN = Regex("([A-Za-z0-9_-]+)\\.(?:${AUDIO_FILE_EXTENSIONS.joinToString("|")})")

/**
 * Lagu yang sudah diunduh (kontrak `05` §3.8; legacy `DownloadedTrack`, `native/offline.ts`).
 *
 * Invarian dari pembaca: [key] lolos [isValidDownloadKey] dan sama dengan `track.id.value`; [fileName] lolos
 * [isValidAudioFileName] (nama polos, tanpa jalur) dan TIDAK harus berawalan [key]; [coverFileName] null atau lolos
 * [isValidCoverFileName]. Aturan nama itu mencegah path traversal dari data yang rusak.
 *
 * [track] dibentuk dari field legacy (`artists` -> `artistText`, `duration` teks -> detik, `cover` kosong -> null,
 * `url` kosong -> null). [bytes] dan [savedAt] ikut data apa adanya (legacy tidak membatasi, jadi bisa 0 atau negatif).
 * [tagged]: berkas sudah melewati penyelesaian native (tag + sampul tersemat, ekstensi sesuai isi).
 */
data class Download(
    val key: String,
    val track: Track,
    val fileName: String,
    val coverFileName: String?,
    val bytes: Long,
    val savedAt: Long,
    val tagged: Boolean,
)

/** Kunci unduhan: huruf, angka, `_`, `-`; tidak kosong (padanan `/^[A-Za-z0-9_-]+$/`). */
fun isValidDownloadKey(key: String): Boolean = KEY_PATTERN.matches(key)

/** `<nama>.<ekstensi dikenali>` huruf kecil, seluruh teks (padanan `AUDIO_FILE_RE`). */
fun isValidAudioFileName(fileName: String): Boolean = AUDIO_FILE_PATTERN.matches(fileName)

/** Nama sebelum ekstensi bila [fileName] berkas audio valid; selain itu null (padanan `AUDIO_FILE_RE.exec`). */
fun audioFileBaseName(fileName: String): String? = AUDIO_FILE_PATTERN.matchEntire(fileName)?.groupValues?.get(1)

/** `<nama>.jpg`, seluruh teks. */
fun isValidCoverFileName(fileName: String): Boolean = COVER_FILE_PATTERN.matches(fileName)

/** True bila ukuran terlalu kecil untuk durasi yang diharapkan (detik). Durasi tak diketahui atau <= 0 -> false. */
fun isTooSmallForDuration(
    bytes: Long,
    expectedSeconds: Int?,
): Boolean =
    expectedSeconds != null &&
        expectedSeconds > 0 &&
        bytes < expectedSeconds.toLong() * MIN_DOWNLOAD_BYTES_PER_SECOND

/**
 * Syarat `resolveOfflinePlayback` legacy untuk membuang unduhan yang jelas rusak/cuplikan: lebih kecil dari
 * [MIN_VALID_DOWNLOAD_BYTES], atau terlalu kecil untuk durasinya. [expectedSeconds] = durasi lagu yang diminta,
 * cadangannya durasi pada unduhan (`requested.durationSeconds ?: download.track.durationSeconds`).
 */
fun isCorruptDownloadFile(
    bytes: Long,
    expectedSeconds: Int?,
): Boolean = bytes < MIN_VALID_DOWNLOAD_BYTES || isTooSmallForDuration(bytes, expectedSeconds)

/**
 * Padanan `trackKey` legacy: kunci stabil sebuah lagu, dipakai sebagai nama berkas dan kunci indeks unduhan. Urutan:
 * 1. `local:<id>` -> `lc-<id>`;
 * 2. tautan lagu Spotify ([extractSpotifyTrackLink]) -> `sp-<id>`;
 * 3. cadangan `tt-<hash>`: hash djb2 (awal 5381, `h * 33 + kode`, 32 bit tanpa tanda, basis 36) atas
 *    `judul|artis` yang dijadikan huruf kecil, deret spasi JS jadi satu spasi, lalu dipangkas.
 *
 * Kuncinya harus SAMA dengan legacy supaya unduhan lama tetap ditemukan, jadi jangan diubah tanpa migrasi.
 * Huruf kecil memakai `lowercase()` (JVM) sebagai padanan `toLowerCase()` JS: untuk aksara non-Latin belum
 * dibandingkan dengan V8 **[I]** (`08` §5).
 */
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

/** Padanan `findDownloaded`: unduhan pertama dengan kunci yang sama (legacy tidak membuang kunci ganda). */
fun List<Download>.findDownload(track: Track): Download? {
    val key = downloadKeyOf(track)
    return firstOrNull { it.key == key }
}

/** Padanan `totalBytes` (jumlah apa adanya, termasuk nilai tak lazim). */
fun List<Download>.totalBytes(): Long = sumOf { it.bytes }
