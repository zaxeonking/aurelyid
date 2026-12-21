package com.musicverse.shared.domain.source

import com.musicverse.shared.core.text.JS_SPACE
import com.musicverse.shared.core.text.jsRound
import com.musicverse.shared.core.text.trimJs
import com.musicverse.shared.domain.lyrics.stripArtistPrefix

/**
 * Pemilihan kandidat dari hasil pencarian (bagian murni `plugins/registry.ts`, Fase 18 irisan 18.2): kata kunci
 * bertahap, peringkat, dan batas waktu. Tanpa jaringan dan tanpa coroutine, jadi bisa diuji langsung.
 */

/** Berapa kandidat teratas per kata kunci yang diperiksa streamnya. */
const val MAX_CANDIDATES = 2

/** Berapa stream per kandidat yang dicoba. */
const val MAX_STREAMS_PER_CANDIDATE = 2

const val PLUGIN_BUDGET_GOOD_MS = 9_000L
const val PLUGIN_BUDGET_MEDIUM_MS = 16_000L
const val PLUGIN_BUDGET_POOR_MS = 28_000L
const val PLUGIN_BUDGET_STRICT_MS = 35_000L
const val CHECK_BUDGET_MIN_MS = 25_000L
const val CHECK_BUDGET_MAX_MS = 30_000L
private const val CHECK_BUDGET_SHORT_S = 180.0
private const val CHECK_BUDGET_LONG_S = 360.0
const val CHECK_PROBE_TIMEOUT_MS = 8_000L

private val ARTIST_SEPARATOR = Regex("$JS_SPACE*[,&;]$JS_SPACE*")
private val SPACED_DASH = Regex("$JS_SPACE+[-\\u2013\\u2014]$JS_SPACE+")

/** Batas total satu resolve pemutaran/unduhan menurut kualitas jaringan (unduhan paling longgar). */
fun pluginBudgetMs(
    strict: Boolean,
    tier: NetworkTier,
): Long =
    if (strict) {
        PLUGIN_BUDGET_STRICT_MS
    } else {
        when (tier) {
            NetworkTier.Good -> PLUGIN_BUDGET_GOOD_MS
            NetworkTier.Medium -> PLUGIN_BUDGET_MEDIUM_MS
            NetworkTier.Poor -> PLUGIN_BUDGET_POOR_MS
        }
    }

/** Batas waktu cek ketersediaan SATU lagu: 25 dtk (<= 3 mnt) naik bertahap ke 30 dtk (>= 6 mnt). */
fun checkBudgetMs(expectedSeconds: Double?): Long {
    if (expectedSeconds == null || expectedSeconds <= CHECK_BUDGET_SHORT_S) return CHECK_BUDGET_MIN_MS
    if (expectedSeconds >= CHECK_BUDGET_LONG_S) return CHECK_BUDGET_MAX_MS
    val ratio = (expectedSeconds - CHECK_BUDGET_SHORT_S) / (CHECK_BUDGET_LONG_S - CHECK_BUDGET_SHORT_S)
    return jsRound(CHECK_BUDGET_MIN_MS + ratio * (CHECK_BUDGET_MAX_MS - CHECK_BUDGET_MIN_MS))
}

/** Batas baca metadata audio per stream. */
fun probeTimeoutMs(
    strict: Boolean,
    tier: NetworkTier,
    check: Boolean,
): Long {
    if (check) return CHECK_PROBE_TIMEOUT_MS
    return if (strict || tier != NetworkTier.Good) 12_000L else 7_000L
}

/** Penanda waktu "m:ss" yang dibulatkan lalu dibaca lagi (legacy memutar durasi lewat teks); <= 0 atau null = null. */
fun clockSecondsOf(seconds: Double?): Int? {
    if (seconds == null || seconds.isNaN() || seconds.isInfinite()) return null
    val rounded = jsRound(seconds)
    return if (rounded > 0) rounded.toInt() else null
}

/**
 * Kata kunci pencarian bertahap, berhenti di yang pertama menghasilkan lagu yang lolos. Judul tidak pernah ditambah
 * kata apa pun: (0) judul + artis tanpa tanda hubung di tengah nama (bila beda), (1) judul + artis, (2) judul,
 * (3) artis.
 */
fun buildSearchQueries(wanted: WantedTrack): List<String> {
    val cleanTitle = stripArtistPrefix(wanted.title, wanted.artists)
    val firstRaw = wanted.artists.split(ARTIST_SEPARATOR).first()
    val query = listOf(cleanTitle, firstRaw).filter { it.isNotEmpty() }.joinToString(" ")
    val firstArtist = firstRaw.trimJs()
    val plainArtist = firstArtist.replace(SPACED_DASH, "").trimJs()
    val plainQuery = if (plainArtist.isNotEmpty() && plainArtist != firstArtist) "$cleanTitle $plainArtist" else ""
    return listOf(plainQuery, query, cleanTitle, firstArtist)
        .map { it.trimJs() }
        .filter { it.isNotEmpty() }
        .distinct()
}

/** Kata kunci tambahan dari nama lain lagu (bahasa/aksara lain), tanpa duplikat dengan [queue]. */
fun aliasQueries(
    aliases: List<TrackAlias>,
    queue: List<String>,
): List<String> {
    val out = ArrayList<String>()
    for (alias in aliases) {
        val extra =
            listOf("${alias.title} ${alias.artist}", alias.title).map { it.trimJs() }.filter { it.isNotEmpty() }
        for (x in extra) if (x !in queue && x !in out) out.add(x)
    }
    return out
}

/** Satu hasil yang lolos skor, siap diperiksa streamnya. [rank] dipakai mengurutkan, [score] untuk log. */
data class RankedHit(
    val hit: SourceHit,
    val score: Double,
    /** Judul beda aksara + artis terverifikasi: selisih durasi file boleh sampai [GAP_DURATION_TOLERANCE_S]. */
    val tolerant: Boolean,
    val rank: Double,
)

/**
 * Menilai, menyaring, dan mengurutkan hasil pencarian satu kata kunci (maks [MAX_CANDIDATES]). [found] = hasil
 * mentah (urutan relevansi sumber); [seen] = id yang sudah dinilai pada kata kunci sebelumnya untuk penyedia ini,
 * diisi di sini. Versi live/remix/cover yang tidak ada di lagu aslinya turun peringkat (tetap diterima bila hanya itu);
 * instrumental/karaoke TIDAK PERNAH dipilih bila lagu aslinya bukan versi itu.
 */
fun rankHits(
    wanted: WantedTrack,
    found: List<SourceHit>,
    seen: MutableSet<String>,
    aliases: List<TrackAlias>,
    strict: Boolean,
): List<RankedHit> {
    val fresh = found.withIndex().filter { it.value.id !in seen }
    for (h in fresh) seen.add(h.value.id)
    val wantTitle = stripArtistPrefix(wanted.title, wanted.artists)
    val want = versionMarkers(wantTitle, wanted.artists)
    val scored =
        fresh.map { (rankInResults, hit) ->
            // spotifyUrl SENGAJA kosong: hasil pencarian bukan hasil dari tautan Spotify (kalau diisi, semua kandidat
            // mendapat bonus "ID Spotify sama" +0,25 dan lagu lain berdurasi mirip lolos).
            val probe = MatchCandidate(hit.title, hit.artist, clockSecondsOf(hit.durationSeconds), "")
            val score = scoreWithAliases(wanted, probe, false, hit.durationSeconds, aliases)
            val got = versionMarkers(hit.title, wanted.artists)
            val differs = (want.toList() + got.toList()).any { (it in want) != (it in got) }
            val exact = hit.title.trimJs().lowercase() == wantTitle.trimJs().lowercase()
            val blocked = "instrumental" in got && "instrumental" !in want
            val titleGap = scriptGap(wantTitle, hit.title)
            val unrelated = if (bothScriptGap(wanted, probe)) rankInResults > 2 else titleGap && rankInResults > 1
            val sameArtist = artistVerified(wanted, probe, aliases)
            val tolerant = !strict && titleGap && sameArtist
            // Rekaman lagu resmi didahulukan; klip/unggahan boleh beda intro-outro sehingga lirik berwaktu bergeser.
            val versionBias = if (hit.isSongRecording) 0.1 else if (hit.isOtherVersion) -0.1 else 0.0
            val sameAlbum = wanted.album.isNotEmpty() && hit.album.isNotEmpty() && sameSpelling(wanted.album, hit.album)
            val albumBias = if (sameAlbum) 0.1 else 0.0
            val rank =
                score - (if (differs) 0.3 else 0.0) + (if (exact) 0.05 else 0.0) + (if (sameArtist) 0.2 else 0.0) + versionBias + albumBias
            Triple(RankedHit(hit, score, tolerant, rank), blocked || unrelated, rankInResults)
        }
    val accepted = scored.filter { it.first.score >= ACCEPT_SCORE && !it.second }
    // Ada rekaman lagu resmi di antara hasil: klip dan unggahan pengguna (intro/outro lain) tidak ikut dipertimbangkan.
    val hasSongRecording = accepted.any { it.first.hit.isSongRecording }
    return accepted
        .filter { !hasSongRecording || !it.first.hit.isOtherVersion }
        .sortedByDescending { it.first.rank }
        .take(MAX_CANDIDATES)
        .map { it.first }
}
