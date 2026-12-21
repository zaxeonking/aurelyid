package com.musicverse.shared.domain.lyrics

import com.musicverse.shared.core.text.JS_ANY
import com.musicverse.shared.core.text.JS_END
import com.musicverse.shared.core.text.JS_SPACE
import com.musicverse.shared.core.text.JS_WORD_BOUNDARY
import com.musicverse.shared.core.text.decomposeCanonical
import com.musicverse.shared.core.text.trimEndJs
import com.musicverse.shared.core.text.trimJs
import kotlin.math.abs

/**
 * Pencocokan lagu dan pemeringkatan kandidat lirik (`services/lyricsApi.ts`, irisan 17.4). Murni teks dan angka.
 * Regex memakai potongan `JS_*` supaya artinya sama dengan JavaScript (lihat `core/text/JsRegex.kt`).
 */

/** Selisih durasi terbesar antara lagu dan data lirik yang masih dianggap lagu yang sama (`MAX_DURATION_DIFF_S`). */
const val MAX_DURATION_DIFF_S = 8.0

/** Versi lain hanya disertakan bila durasinya mirip versi utama (selisih <= 6 dtk); live/extended menyesatkan. */
const val MAX_ALTERNATIVE_DIFF_S = 6.0

/**
 * Satu kandidat lirik mentah (`LrclibRecord` legacy), bentuk bersama LRCLIB, NetEase, lyrics.ovh, dan YouTube Music.
 * Teks kosong dianggap TIDAK ada (legacy: string kosong itu falsy).
 */
data class LyricCandidate(
    val trackName: String,
    val artistName: String,
    val durationSeconds: Double?,
    val instrumental: Boolean,
    val plainLyrics: String?,
    val syncedLyrics: String?,
    val origin: LyricOrigin,
)

private val BRACKETED = Regex("$JS_SPACE*[(\\[][^)\\]]*[)\\]]")

private val VERSION_SUFFIX =
    Regex(
        "$JS_SPACE+-$JS_SPACE+(?:$JS_ANY*$JS_WORD_BOUNDARY)?" +
            "(?:remaster(?:ed)?|live|version|edit|mix|radio|acoustic|mono|stereo|deluxe|bonus|anniversary|" +
            "single|from|ost|soundtrack|feat\\.?|ft\\.?)" +
            "$JS_WORD_BOUNDARY$JS_ANY*$JS_END",
        RegexOption.IGNORE_CASE,
    )

/** Judul tanpa "(feat. ...)", "[Remastered]" atau " - Remastered 2011" agar pencarian lebih longgar (`cleanTitle`). */
fun cleanTitle(title: String): String = title.replace(BRACKETED, "").replaceFirst(VERSION_SUFFIX, "").trimJs()

private val ARTIST_SEPARATOR =
    Regex(
        "$JS_SPACE*(?:,|&|;|${JS_WORD_BOUNDARY}feat\\.?|${JS_WORD_BOUNDARY}ft\\.?|" +
            "${JS_WORD_BOUNDARY}x$JS_WORD_BOUNDARY)$JS_SPACE*",
        RegexOption.IGNORE_CASE,
    )

/**
 * Artis utama: "A, B" / "A & B" / "A feat. B" -> "A" (`primaryArtist`). Bagian sebelum pemisah pertama; pemisah tidak
 * pernah cocok kosong, jadi ini sama dengan `split(...)[0]` JS.
 */
fun primaryArtist(artists: String): String {
    val first = ARTIST_SEPARATOR.find(artists)
    return (if (first == null) artists else artists.substring(0, first.range.first)).trimJs()
}

private val NON_ALPHANUMERIC_RUN = Regex("[^\\p{L}\\p{N}]+")

/**
 * Padanan `normalizeName` (`lyricsApi.ts`): NFD, buang tanda gabung, huruf kecil, setiap deret karakter bukan
 * huruf/angka Unicode jadi satu spasi, dipangkas. BEDA dari `normalizeSearchText` (yang hanya merapikan spasi).
 */
internal fun normalizeLyricName(value: String): String {
    val withoutMarks =
        buildString {
            for (ch in decomposeCanonical(value)) {
                if (ch !in '\u0300'..'\u036F') append(ch)
            }
        }
    return withoutMarks.lowercase().replace(NON_ALPHANUMERIC_RUN, " ").trimJs()
}

/** Dua nama dianggap sama jika identik, atau yang satu memuat yang lain dan panjangnya tidak terlalu beda. */
private fun similarName(
    a: String,
    b: String,
): Boolean {
    if (a.isEmpty() || b.isEmpty()) return false
    if (a == b) return true
    val short = if (a.length <= b.length) a else b
    val long = if (a.length <= b.length) b else a
    return long.contains(short) && short.length.toDouble() / long.length.toDouble() >= 0.6
}

/**
 * Data lirik harus benar-benar lagu yang diminta: judul DAN artis cocok (`matchesTrack`). Judul rekaman dibersihkan
 * dulu ([cleanTitle]; bila hasilnya kosong dipakai aslinya). Artis kosong di salah satu sisi = lolos.
 */
fun matchesTrack(
    trackName: String,
    artistName: String,
    title: String,
    artist: String,
): Boolean {
    val recordTitle = normalizeLyricName(cleanTitle(trackName).ifEmpty { trackName })
    if (!similarName(recordTitle, normalizeLyricName(title))) return false
    val wanted = normalizeLyricName(artist)
    val got = normalizeLyricName(artistName)
    if (wanted.isEmpty() || got.isEmpty()) return true
    return got.contains(wanted) || wanted.contains(got)
}

private val LINE_BREAK = Regex("\\r?\\n")

private fun String?.present(): Boolean = !isNullOrEmpty()

/** Jumlah baris berisi (bertanda waktu atau polos) untuk menilai kelengkapan antar-sumber (`lyricLineCount`). */
private fun lyricLineCount(record: LyricCandidate): Int {
    if (record.syncedLyrics.present()) {
        val n = parseLrc(record.syncedLyrics!!).size
        if (n > 0) return n
    }
    val plain = record.plainLyrics
    return if (plain.present()) plain!!.split(LINE_BREAK).count { it.trimJs() != "" } else 0
}

/** Penalti skor untuk lirik yang jauh lebih pendek dari versi terpanjang sumber lain (kemungkinan tidak lengkap). */
fun incompletenessPenalty(
    lines: Int,
    maxLines: Int,
): Int {
    if (maxLines <= 0 || lines <= 0) return 0
    val ratio = lines.toDouble() / maxLines.toDouble()
    return if (ratio < 0.6) 25 else if (ratio < 0.8) 10 else 0
}

/**
 * Kandidat yang cocok judul + artis, diurutkan: durasi paling dekat dulu, yang bertanda waktu diutamakan
 * (`rankCandidates`). Urutan sama skor mengikuti urutan masukan (pengurutan stabil, seperti `Array.sort`).
 *
 * Saringan (berurutan): ada isi atau instrumental; judul+artis cocok; selisih durasi <= [MAX_DURATION_DIFF_S] bila
 * keduanya diketahui; NetEase tanpa durasi dibuang. Skor: selisih durasi (5 bila tak diketahui) + 20 bila tanpa waktu
 * + 4 untuk NetEase + penalti ketidaklengkapan (kecuali instrumental).
 */
fun rankCandidates(
    records: List<LyricCandidate>,
    durationSeconds: Double?,
    title: String,
    artist: String,
): List<LyricCandidate> {
    val candidates =
        records
            .filter { it.instrumental || it.syncedLyrics.present() || it.plainLyrics.present() }
            .filter { matchesTrack(it.trackName, it.artistName, title, artist) }
            .filter { r ->
                val d = r.durationSeconds
                durationSeconds == null || d == null || abs(d - durationSeconds) <= MAX_DURATION_DIFF_S
            }
            .filter { it.origin != LyricOrigin.Netease || it.durationSeconds != null }
    val counts = candidates.map { lyricLineCount(it) }
    val maxLines = counts.fold(0) { acc, n -> if (n > acc) n else acc }

    fun score(
        index: Int,
        r: LyricCandidate,
    ): Double {
        val d = r.durationSeconds
        val gap = if (durationSeconds != null && d != null) abs(d - durationSeconds) else 5.0
        return gap +
            (if (r.syncedLyrics.present()) 0 else 20) +
            (if (r.origin == LyricOrigin.Netease) 4 else 0) +
            (if (r.instrumental) 0 else incompletenessPenalty(counts[index], maxLines))
    }
    val scores = candidates.mapIndexed { i, r -> score(i, r) }
    return candidates.indices.sortedBy { scores[it] }.map { candidates[it] }
}

/**
 * Padanan `toResult`: [record] terbaik jadi hasil; versi bertanda waktu lain ([others]) yang durasinya mirip
 * (<= [MAX_ALTERNATIVE_DIFF_S]) jadi `alternatives`. Urutan keputusan: LRC yang terbaca > teks biasa > instrumental >
 * tidak ada. Teks biasa dipecah per baris dan dipangkas ujung kanannya.
 */
fun toLyricsResult(
    record: LyricCandidate,
    others: List<LyricCandidate> = emptyList(),
): LyricsResult {
    if (record.syncedLyrics.present()) {
        val lines = parseLrc(record.syncedLyrics!!)
        if (lines.isNotEmpty()) {
            val alternatives = mutableListOf<LyricVersion>()
            for (other in others) {
                if (!other.syncedLyrics.present()) continue
                val a = record.durationSeconds
                val b = other.durationSeconds
                if (a != null && b != null && abs(b - a) > MAX_ALTERNATIVE_DIFF_S) continue
                val parsed = parseLrc(other.syncedLyrics!!)
                if (parsed.isNotEmpty()) alternatives += LyricVersion(parsed, b)
            }
            return LyricsResult.Synced(lines, record.durationSeconds, alternatives, record.origin)
        }
    }
    if (record.plainLyrics.present()) {
        return LyricsResult.Plain(
            lines = record.plainLyrics!!.split(LINE_BREAK).map { it.trimEndJs() },
            duration = record.durationSeconds,
            source = record.origin,
        )
    }
    return if (record.instrumental) LyricsResult.Instrumental else LyricsResult.None
}
