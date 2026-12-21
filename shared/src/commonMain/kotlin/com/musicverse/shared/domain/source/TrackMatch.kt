package com.musicverse.shared.domain.source

import com.musicverse.shared.core.text.JS_SPACE
import com.musicverse.shared.core.text.JS_WORD_BOUNDARY
import com.musicverse.shared.core.text.JS_WS_BODY
import com.musicverse.shared.core.text.normalizeSearchText
import com.musicverse.shared.core.text.trimJs
import com.musicverse.shared.domain.audio.durationFit
import com.musicverse.shared.domain.audio.podcastDurationFit
import com.musicverse.shared.domain.lyrics.stripArtistPrefix
import com.musicverse.shared.domain.playlist.isPodcastEpisodeTrack
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.extractSpotifyTrackId
import com.musicverse.shared.search.PODCAST_APPLE_ID_MARK
import com.musicverse.shared.search.PODCAST_TRACK_PREFIX
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Keyakinan pencocokan lagu playlist dengan hasil sumber audio (`utils/matchTrack.ts`, Fase 18 irisan 18.1).
 * Murni teks dan angka, tanpa jaringan. Skor 0..1 (bisa > 1 karena bonus); >= [ACCEPT_SCORE] diterima.
 *
 * Regex memakai potongan `JS_*` supaya artinya sama dengan JavaScript (`core/text/JsRegex.kt`). `\p{L}`/`\p{N}`
 * mengikuti versi Unicode JDK/ICU, bukan V8 [I].
 */

/** Lagu di playlist yang dijadikan patokan (legacy `WantedTrack`; durasi sudah detik, bukan teks "m:ss"). */
data class WantedTrack(
    val title: String,
    val artists: String,
    /** null = tidak diketahui; legacy: `parseDuration` menolak 0, jadi 0 juga null. */
    val durationSeconds: Int?,
    val url: String? = null,
    /** Episode podcast (bukan lagu): hanya penyedia yang mendukung podcast yang dipakai sebagai cadangan. */
    val podcast: Boolean = false,
    /** Id lagu aplikasi (mis. `ytpod:<videoId>`); dipakai agar episode podcast bisa diputar/diunduh langsung dari id-nya. */
    val trackId: String? = null,
    /** Album lagu di playlist; dipakai sebagai pembeda tambahan antar rekaman (kosong = tidak diketahui). */
    val album: String = "",
)

/** Hasil sumber audio yang dinilai (legacy `PlaybackInfo` yang dipakai sebagai "probe"). */
data class MatchCandidate(
    val title: String,
    val artist: String,
    /** null = tidak diketahui. */
    val durationSeconds: Int?,
    /** Kosong = bukan hasil dari tautan Spotify. Hasil pencarian YouTube SENGAJA kosong (lihat `registry.ts`). */
    val spotifyUrl: String = "",
)

/** Nama lain lagu yang sama dalam bahasa/aksara lain (legacy `TrackAlias`). */
data class TrackAlias(
    val title: String,
    val artist: String,
)

fun Track.toWanted(): WantedTrack =
    WantedTrack(
        title = title,
        artists = artistText,
        durationSeconds = durationSeconds?.takeIf { it > 0 },
        url = externalUrl,
        podcast = isPodcastEpisodeTrack(this) || externalUrl?.contains("open.spotify.com/episode/") == true,
        trackId = id.value,
        album = album,
    )

/** Skor minimum hasil pencarian diterima (`ACCEPT_SCORE`). */
const val ACCEPT_SCORE = 0.7

/** Selisih durasi maksimum (detik) bila judul beda aksara tetapi artis cocok (`GAP_DURATION_TOLERANCE_S`). */
const val GAP_DURATION_TOLERANCE_S = 6.0

private val REDUPLICATION = Regex("(\\p{L}{2,})2(\\p{L}*)")
private val NOT_WORD_OR_SPACE = Regex("[^\\p{L}\\p{N}$JS_WS_BODY]")
private val NOT_WORD = Regex("[^\\p{L}\\p{N}]+")
private val SPACE_RUN = Regex("$JS_SPACE+")
private val ARTIST_SPLIT = Regex("$JS_SPACE*(?:,|&|;| feat\\.? | ft\\.? | and | x )$JS_SPACE*")

/**
 * Angka 2 sebagai tanda kata ulang (Indonesia/Melayu): "Mati2an" = "Matimatian". Hanya angka 2 yang diapit huruf
 * (minimal dua huruf di depannya), jadi "U2", "2Pac", "Blink 182" tidak berubah.
 */
fun expandReduplication(value: String): String = REDUPLICATION.replace(value, "\$1\$1\$2")

private fun tokens(value: String): List<String> =
    expandReduplication(normalizeSearchText(value))
        .replace(NOT_WORD_OR_SPACE, " ")
        .split(SPACE_RUN)
        .filter { it.isNotEmpty() }

/** Ejaan Latin yang mirip: spasi/tanda baca dibuang, vokal panjang romaji disamakan (ou/oo->o, uu->u). */
private fun compact(value: String): String =
    expandReduplication(normalizeSearchText(value))
        .replace(NOT_WORD, "")
        .replace("ou", "o")
        .replace("oo", "o")
        .replace("uu", "u")

private fun editDistance(
    a: String,
    b: String,
): Int {
    val row = IntArray(b.length + 1) { it }
    for (i in 1..a.length) {
        var prev = row[0]
        row[0] = i
        for (j in 1..b.length) {
            val tmp = row[j]
            row[j] = min(min(row[j] + 1, row[j - 1] + 1), prev + if (a[i - 1] == b[j - 1]) 0 else 1)
            prev = tmp
        }
    }
    return row[b.length]
}

/** Dua teks Latin dianggap sama bila setelah dipadatkan hampir identik ("Ho - Kago Tea Time" ~ "Houkago Teatime"). */
fun sameSpelling(
    a: String,
    b: String,
): Boolean {
    val x = compact(a)
    val y = compact(b)
    if (x.length < 4 || y.length < 4) return false
    return 1.0 - editDistance(x, y).toDouble() / max(x.length, y.length) >= 0.85
}

private fun artistNames(value: String): List<String> =
    normalizeSearchText(value)
        .split(ARTIST_SPLIT)
        .map { it.replace(NOT_WORD_OR_SPACE, " ").replace(SPACE_RUN, " ").trimJs() }
        .filter { it.isNotEmpty() }

private const val NON_LATIN_CLASS =
    "\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}\\p{IsHangul}\\p{IsCyrillic}\\p{IsArabic}\\p{IsThai}\\p{IsHebrew}" +
        "\\p{IsDevanagari}\\p{IsGreek}"
private val NON_LATIN = Regex("[$NON_LATIN_CLASS]")
private val LATIN = Regex("\\p{IsLatin}")

/**
 * Beda aksara: judul/artis di playlist berhuruf Latin/romaji, sedangkan di sumber berhuruf asli (Jepang, Korea,
 * Mandarin, Cyrillic, dst.), atau sebaliknya. Skor kata 0 di sini bukan bukti salah lagu, melainkan "tidak bisa
 * dibandingkan".
 */
fun scriptGap(
    a: String,
    b: String,
): Boolean {
    val aNon = NON_LATIN.containsMatchIn(a)
    val bNon = NON_LATIN.containsMatchIn(b)
    if (aNon == bNon) return false
    return if (aNon) LATIN.containsMatchIn(b) else LATIN.containsMatchIn(a)
}

/** 0..1, atau null jika hasil tidak membawa data judul. */
private fun titleScore(
    wanted: WantedTrack,
    info: MatchCandidate,
): Double? {
    val got = tokens(info.title)
    if (got.isEmpty()) return null
    val wantTitle = stripArtistPrefix(wanted.title, wanted.artists)
    val want = tokens(wantTitle)
    if (want.isEmpty()) return null
    if (sameSpelling(wantTitle, info.title)) return 1.0
    val wantSet = want.toSet()
    val artistTokens = tokens(wanted.artists).toSet()
    // Judul API cadangan berformat "Judul - Artis": token artis tidak dihitung sebagai kelebihan.
    val gotTitleOnly = got.filter { it !in artistTokens || it in wantSet }
    // Hitung per kemunculan: "Pure Pure Heart" vs "Pure Heart" -> 2 dari 3 kata, bukan 3 dari 3.
    val pool = HashMap<String, Int>()
    for (t in got) pool[t] = (pool[t] ?: 0) + 1
    var hit = 0
    for (t in want) {
        val left = pool[t] ?: 0
        if (left > 0) {
            hit += 1
            pool[t] = left - 1
        }
    }
    val coverage = hit.toDouble() / want.size
    val precision = if (gotTitleOnly.isEmpty()) coverage else min(1.0, hit.toDouble() / gotTitleOnly.size)
    return 0.7 * coverage + 0.3 * precision
}

private fun cleanForCompare(value: String): String =
    normalizeSearchText(value).replace(NOT_WORD_OR_SPACE, " ")

/** 0..1, atau null jika tidak ada data artis yang bisa dibandingkan. */
private fun artistScore(
    wanted: WantedTrack,
    info: MatchCandidate,
): Double? {
    val wantNames = artistNames(wanted.artists)
    if (wantNames.isEmpty()) return null
    var haystack = cleanForCompare(info.artist)
    if (haystack.trimJs().isEmpty()) {
        // Tanpa field artis: hanya bisa dibaca dari judul berformat "Judul - Artis".
        if (!info.title.contains(" - ")) return null
        haystack = cleanForCompare(info.title)
    }
    haystack = haystack.replace(SPACE_RUN, " ")
    if (wantNames.any { haystack.contains(it) }) return 1.0
    if (sameSpelling(wanted.artists, info.artist.ifEmpty { haystack })) return 1.0
    // Uploader YouTube sering label/channel, sedangkan nama artis aslinya ada di judul ("Artis - Judul").
    val titleText = cleanForCompare(info.title).replace(SPACE_RUN, " ")
    if (wantNames.any { it.length >= 4 && " $titleText ".contains(" $it ") }) return 1.0
    val gotTokens = haystack.split(' ').filter { it.isNotEmpty() }.toSet()
    // Urutan nama beda ("Kamiya Hiroshi" vs "Hiroshi Kamiya"): semua kata satu nama artis ada = cocok.
    if (wantNames.any { name -> name.split(' ').filter { it.isNotEmpty() }.all { it in gotTokens } }) return 1.0
    val wantTokens = wantNames.flatMap { name -> name.split(' ') }.filter { it.isNotEmpty() }
    val overlap = wantTokens.count { it in gotTokens }
    return if (overlap.toDouble() / max(1, wantTokens.size) >= 0.5) 0.5 else 0.0
}

/** Durasi untuk judul beda aksara + artis cocok: <= 1,5 dtk = 1, sampai toleransi = 0,75, lebih dari itu = 0. */
fun gapDurationFit(
    actual: Double,
    expected: Double,
): Double {
    val diff = abs(actual - expected)
    if (diff <= 1.5) return 1.0
    return if (diff <= GAP_DURATION_TOLERANCE_S) 0.75 else 0.0
}

/** 0..1, atau null jika salah satu durasi tidak diketahui. */
private fun durationScore(
    wanted: WantedTrack,
    info: MatchCandidate,
    actualDuration: Double?,
): Double? {
    val a = wanted.durationSeconds?.toDouble()
    // Durasi file audio yang sebenarnya lebih dapat dipercaya daripada metadata API.
    if (actualDuration != null) return if (wanted.podcast) podcastDurationFit(actualDuration, a) else durationFit(actualDuration, a)
    val b = info.durationSeconds?.toDouble()
    if (a == null || b == null) return null
    if (wanted.podcast) return podcastDurationFit(b, a)
    val diff = abs(a - b)
    return when {
        diff <= 3 -> 1.0
        diff <= 8 -> 0.6
        diff <= 15 -> 0.3
        else -> 0.0
    }
}

/**
 * Seberapa cocok hasil dengan lagu di playlist (judul, artis, durasi). Skor >= 1 dianggap pasti cocok. Nilai tidak
 * dibatasi 1 supaya bonus bisa menjadi pembeda. [actualDuration] = durasi berkas/stream sebenarnya (detik), bila ada.
 */
fun scoreCandidate(
    wanted: WantedTrack,
    info: MatchCandidate,
    viaLink: Boolean,
    actualDuration: Double? = null,
    ignoreTitle: Boolean = false,
): Double {
    var title = if (ignoreTitle) null else titleScore(wanted, info)
    var artist = artistScore(wanted, info)
    // Aksara berbeda: skor kata rendah bukan tanda salah lagu; yang menentukan tinggal durasi.
    var unverifiable = false
    var titleGap = false
    var artistGap = false
    val wantTitle = stripArtistPrefix(wanted.title, wanted.artists)
    if (title != null && title < 0.5 && scriptGap(wantTitle, info.title)) {
        title = null
        unverifiable = true
        titleGap = true
    }
    if (artist != null && artist < 0.5 && scriptGap(wanted.artists, info.artist.ifEmpty { info.title })) {
        artist = null
        unverifiable = true
        artistGap = true
    }
    var duration = durationScore(wanted, info, actualDuration)
    // Judul beda aksara tetapi artis cocok: master Spotify vs YouTube Music sering beda beberapa detik.
    val wantSec = wanted.durationSeconds?.toDouble()
    if (titleGap && !artistGap && artist == 1.0 && actualDuration != null && wantSec != null) {
        duration = gapDurationFit(actualDuration, wantSec)
    }
    val parts = listOf(Pair(title, 0.3), Pair(artist, 0.2), Pair(duration, if (actualDuration != null) 0.5 else 0.35))
    var weight = 0.0
    var sum = 0.0
    for ((value, w) in parts) {
        if (value == null) continue
        weight += w
        sum += value * w
    }
    var score = if (weight > 0) sum / weight else 0.5
    // Tanpa kecocokan teks, durasi saja harus nyaris sempurna.
    if (unverifiable) score *= 0.92
    // Judul DAN artis sama-sama beda aksara: hanya durasi yang bisa dicocokkan, jadi skor diturunkan.
    if (titleGap && artistGap) score *= 0.8
    // GERBANG JUDUL: artis dan durasi yang cocok tidak boleh menutupi judul yang jelas beda.
    if (title != null && title < 0.4) score = min(score, 0.45)
    // GERBANG ARTIS: artis sama sekali tidak cocok (aksara sama) = kemungkinan lagu lain; kecuali judul PERSIS sama.
    if (artist != null && artist == 0.0 && !artistGap) {
        val exactTitle =
            title != null &&
                ((title >= 1 && tokens(wantTitle).joinToString(" ") == tokens(info.title).joinToString(" ")) ||
                    sameSpelling(wantTitle, info.title))
        if (!exactTitle) score = min(score, 0.45)
    }
    if (viaLink) {
        score += 0.15
    } else {
        val wantedId = extractSpotifyTrackId(wanted.url.orEmpty())
        val gotId = extractSpotifyTrackId(info.spotifyUrl)
        if (wantedId != null && gotId != null && wantedId == gotId) score += 0.25
    }
    return score
}

/**
 * Skor terbaik dari judul asli DAN nama-nama lain lagu yang sama dalam bahasa lain; artis ikut diganti sesuai
 * nama lain itu (kosong = artis asli).
 */
fun scoreWithAliases(
    wanted: WantedTrack,
    info: MatchCandidate,
    viaLink: Boolean,
    actualDuration: Double?,
    aliases: List<TrackAlias>,
): Double {
    var best = scoreCandidate(wanted, info, viaLink, actualDuration)
    for (alias in aliases) {
        val score =
            scoreCandidate(
                wanted.copy(title = alias.title, artists = alias.artist.ifEmpty { wanted.artists }),
                info,
                viaLink,
                actualDuration,
            )
        if (score > best) best = score
    }
    return best
}

/** Artis hasil dianggap SAMA dengan artis lagu walau aksaranya berbeda (artis di playlist atau nama lain). */
fun artistVerified(
    wanted: WantedTrack,
    info: MatchCandidate,
    aliases: List<TrackAlias>,
): Boolean {
    val variants = listOf(wanted.artists) + aliases.map { it.artist }.filter { it.isNotEmpty() }
    return variants.any { name ->
        val score = artistScore(wanted.copy(artists = name), info)
        score != null && score >= 1
    }
}

/** True bila judul DAN artis hasil beda aksara dari lagu di playlist (hanya durasi yang bisa dicocokkan). */
fun bothScriptGap(
    wanted: WantedTrack,
    info: MatchCandidate,
): Boolean =
    scriptGap(stripArtistPrefix(wanted.title, wanted.artists), info.title) &&
        scriptGap(wanted.artists, info.artist.ifEmpty { info.title })

/** Penanda versi lain dari lagu yang sama. Judul asli dan audio harus sama-sama punya atau sama-sama tidak. */
private fun wordsRegex(vararg words: String): Regex =
    Regex(words.joinToString("|") { "$JS_WORD_BOUNDARY$it$JS_WORD_BOUNDARY" })

private val VERSION_MARKERS: List<Pair<String, Regex>> =
    listOf(
        "live" to wordsRegex("live", "unplugged", "konser"),
        "remix" to wordsRegex("remix", "mashup", "bootleg", "edit"),
        "instrumental" to wordsRegex("instrumental", "karaoke", "backing track"),
        "acoustic" to wordsRegex("acoustic", "akustik", "piano version"),
        "cover" to wordsRegex("cover", "tribute"),
        "speed" to wordsRegex("sped up", "speed up", "slowed", "reverb", "8d", "nightcore", "daycore"),
        "lofi" to wordsRegex("lo ?-?fi"),
        "demo" to wordsRegex("demo", "session"),
    )

/** Himpunan (berurutan) penanda versi di sebuah judul; nama artis dibuang dulu agar tidak terbaca sebagai penanda. */
fun versionMarkers(
    title: String,
    artists: String,
): Set<String> {
    var text = " ${normalizeSearchText(title)} "
    for (name in artistNames(artists)) text = text.replace(name, " ")
    text = text.replace(NOT_WORD_OR_SPACE, " ")
    val found = LinkedHashSet<String>()
    for ((name, pattern) in VERSION_MARKERS) if (pattern.containsMatchIn(text)) found.add(name)
    return found
}

/** True bila judul hasil memuat instrumental/karaoke sedangkan lagu di playlist bukan versi itu. */
fun isUnwantedInstrumental(
    wanted: WantedTrack,
    gotTitle: String,
): Boolean {
    val want = versionMarkers(stripArtistPrefix(wanted.title, wanted.artists), wanted.artists)
    val got = versionMarkers(gotTitle, wanted.artists)
    return "instrumental" in got && "instrumental" !in want
}

/**
 * Pemeriksaan ketat untuk unduhan: null bila identitas audio cocok dengan lagu di playlist, selain itu alasannya.
 * Yang dibandingkan: ID lagu Spotify (bila kedua sisi punya), artis (bila server menyebutnya), penanda versi.
 * Durasi diperiksa terpisah dari berkas aslinya (`strictDurationProblem`).
 */
fun metadataMismatch(
    wanted: WantedTrack,
    info: MatchCandidate,
): String? {
    val wantedId = extractSpotifyTrackId(wanted.url.orEmpty())
    val gotId = extractSpotifyTrackId(info.spotifyUrl)
    if (wantedId != null && gotId != null && wantedId != gotId) {
        return "The server audio comes from a different Spotify song than the playlist song."
    }
    val idMatches = wantedId != null && gotId != null && wantedId == gotId
    val artist = if (idMatches || info.artist.trimJs().isEmpty()) null else artistScore(wanted, info)
    if (artist != null && artist < 0.5) {
        return "The server audio artist (\"${info.artist}\") does not match the playlist song's artist " +
            "(\"${wanted.artists}\")."
    }
    if (info.title.trimJs().isNotEmpty()) {
        val want = versionMarkers(stripArtistPrefix(wanted.title, wanted.artists), wanted.artists)
        val got = versionMarkers(info.title, wanted.artists)
        val differ = (want.toList() + got.toList()).filter { (it in want) != (it in got) }
        if (differ.isNotEmpty()) {
            return "The server audio version (\"${info.title}\") differs from the playlist song " +
                "(\"${wanted.title}\"): ${differ.distinct().joinToString(", ")}."
        }
    }
    return null
}

/**
 * Pilihan sumber untuk episode podcast yang id-nya sudah memuat sumbernya (`ytpod:<videoId>` = YouTube Music,
 * `ytpod:apple.<id>` = Apple Podcasts), tanpa harus ada pin tersimpan. Null bila bukan episode seperti itu.
 * Ini yang membuat episode di playlist podcast bisa diputar/diunduh walau belum pernah diputar dari tab Cari.
 */
fun WantedTrack.podcastPickFromId(): ManualPick? {
    val raw = trackId?.takeIf { it.startsWith(PODCAST_TRACK_PREFIX) }?.removePrefix(PODCAST_TRACK_PREFIX) ?: return null
    if (raw.isBlank()) return null
    val apple = raw.startsWith(PODCAST_APPLE_ID_MARK)
    val id = if (apple) raw.removePrefix(PODCAST_APPLE_ID_MARK) else raw
    if (id.isBlank()) return null
    val hit = SourceHit(id, title, artists, "", durationSeconds?.toDouble(), "")
    return if (apple) ManualPick("applepodcast", "Apple Podcasts", hit) else ManualPick("ytmusic", "YouTube Music", hit)
}

/** Awalan id lagu yang berasal dari katalog YouTube Music (`ytm-<videoId>`). */
const val YTM_TRACK_PREFIX = "ytm-"

/**
 * Rekaman lagu milik lagu itu sendiri bila id-nya memuat `videoId` YouTube Music (`ytm-<videoId>`): audionya diambil
 * langsung dari id tersebut, tanpa mencari lalu menebak lewat judul/artis. Null bila id bukan jenis itu.
 */
fun WantedTrack.ytmSongPickFromId(): ManualPick? {
    val id = trackId?.takeIf { it.startsWith(YTM_TRACK_PREFIX) }?.removePrefix(YTM_TRACK_PREFIX)?.trim() ?: return null
    if (id.isEmpty() || podcast) return null
    return ManualPick("ytmusic", "YouTube Music", SourceHit(id, title, artists, "", durationSeconds?.toDouble(), ""))
}
