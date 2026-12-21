package com.musicverse.shared.home

import com.musicverse.shared.core.text.normalizeSearchText
import com.musicverse.shared.domain.history.PlayLogEntry
import com.musicverse.shared.domain.history.RecentPlay
import com.musicverse.shared.domain.history.recentKey
import com.musicverse.shared.domain.track.Track
import kotlin.math.ln
import kotlin.math.pow

/**
 * Profil selera pengguna untuk mempersonalisasi Beranda. Murni (tanpa jaringan dan tanpa waktu sistem: waktu diberikan
 * pemanggil) supaya bisa dites.
 *
 * Isyarat yang dipakai:
 *  - log putar: tiap putaran bobotnya meluruh menurut umurnya (paruh waktu [TASTE_HALF_LIFE_DAYS] hari), jadi selera
 *    bulan ini mengalahkan selera tahun lalu; satu lagu yang diulang puluhan kali tidak menguasai profil
 *    (peredam logaritma), tetapi artis dengan banyak lagu berbeda naik;
 *  - sinyal dengar ([ListenSignals]): artis yang sering dilewati turun, yang sering diputar sampai habis naik;
 *  - riwayat cari: bonus kecil untuk artis yang cocok dengan kata kunci yang pernah dicari;
 *  - judul playlist yang diputar (dari "Baru diputar"): penanda aliran seperti "koplo", "indie", "dangdut" yang tidak
 *    ada di daftar genre Deezer;
 *  - genre: menyusul setelah genre artis teratas diketahui ([withGenres]).
 *
 * Lagu di playlist "Lagu Disukai" memberi bonus tetap ke artisnya ([buildTasteProfile] `likedTracks`).
 */
const val TASTE_HALF_LIFE_DAYS = 21.0

/** Minimal putaran di log supaya profil dianggap cukup untuk mengubah Beranda (di bawahnya Beranda tetap bawaan). */
const val TASTE_MIN_PLAYS = 8

/** Berapa artis teratas yang dicari genrenya, dan berapa genre teratas yang jadi bagian sendiri di Beranda. */
const val TASTE_GENRE_ARTISTS = 6
const val TASTE_TOP_GENRES = 2

/** Bobot artis pendamping (setelah artis pertama) pada lagu kolaborasi. */
private const val CO_ARTIST_WEIGHT = 0.4

/** Bonus per lagu disukai untuk artis utamanya, dan batas total per artis. */
private const val LIKE_BONUS = 0.8
private const val LIKE_BONUS_CAP = 4.0

/** Bonus riwayat cari per artis yang cocok, meluruh menurut urutan (terbaru dulu). */
private const val SEARCH_BONUS = 0.6
private const val SEARCH_DECAY = 0.85

/** Kata penanda aliran yang dicari di judul playlist dan nama genre; sama dengan `tags` deretan di [HOME_SHELVES]. */
val TASTE_KEYWORDS: List<String> =
    listOf(
        "pop",
        "rock",
        "hip hop",
        "rap",
        "dance",
        "electro",
        "dangdut",
        "koplo",
        "indie",
        "folk",
        "jazz",
        "r&b",
        "metal",
        "reggae",
        "classical",
        "latin",
        "k-pop",
        "acoustic",
        "lofi",
    )

/** Nama genre Deezer yang tidak memuat kata penanda tetapi searahnya (nama diperiksa huruf kecil). */
private val GENRE_ALIASES: List<Pair<String, String>> =
    listOf(
        "alternative" to "indie",
        "electro" to "dance",
        "singer" to "acoustic",
    )

/** Artis dalam profil; [key] = nama ternormalisasi (pembanding), [name] = tulisan pertama di log. */
data class TasteArtist(
    val key: String,
    val name: String,
    val weight: Double,
)

data class TasteProfile(
    /** Jumlah putaran di log yang dipakai membangun profil. */
    val plays: Int,
    /** Terbesar dulu. */
    val artists: List<TasteArtist>,
    /** Id genre Deezer -> porsi (jumlah semua = 1). Kosong sampai [withGenres]. */
    val genreWeights: Map<Long, Double>,
    /** Kata penanda aliran -> kekuatan 0..1. */
    val keywords: Map<String, Double>,
) {
    /** Cukup data untuk mengubah Beranda; bila tidak, Beranda tampil seperti bawaan. */
    val isWarm: Boolean get() = plays >= TASTE_MIN_PLAYS && artists.isNotEmpty()

    /** [n] genre dengan porsi terbesar. */
    fun topGenres(n: Int): List<Pair<Long, Double>> =
        genreWeights.entries
            .sortedByDescending { it.value }
            .take(n)
            .map { it.key to it.value }

    companion object {
        val EMPTY = TasteProfile(0, emptyList(), emptyMap(), emptyMap())
    }
}

/** Bobot peluruhan: 1.0 untuk putaran sekarang, 0.5 setelah satu paruh waktu. Waktu mundur dianggap 0 hari. */
internal fun decayWeight(
    ageMs: Long,
    halfLifeDays: Double = TASTE_HALF_LIFE_DAYS,
): Double {
    val days = (ageMs.coerceAtLeast(0L)).toDouble() / DAY_MS
    return 0.5.pow(days / halfLifeDays)
}

/**
 * Membangun profil dari log putar ([log]), riwayat cari terbaru-dulu ([searchHistory]) dan "Baru diputar" ([recent],
 * untuk judul playlist). Genre belum terisi; panggil [withGenres] setelah genre artis diketahui.
 */
fun buildTasteProfile(
    log: List<PlayLogEntry>,
    searchHistory: List<String>,
    recent: List<RecentPlay>,
    nowMs: Long,
    signals: ListenSignals = ListenSignals.EMPTY,
    likedTracks: List<Track> = emptyList(),
): TasteProfile {
    // 1) Skor tiap lagu = jumlah putaran berbobot; lalu diredam ln(1 + x) sebelum disumbangkan ke artisnya.
    val perTrack = LinkedHashMap<String, Pair<List<String>, Double>>()
    for (entry in log) {
        val key = recentKey(entry.track)
        val names = splitArtists(entry.track.artistText)
        val w = decayWeight(nowMs - entry.at)
        val old = perTrack[key]
        perTrack[key] = names to ((old?.second ?: 0.0) + w)
    }
    val weights = LinkedHashMap<String, Double>()
    val display = HashMap<String, String>()
    for ((names, sum) in perTrack.values) {
        val score = ln(1.0 + sum)
        names.forEachIndexed { i, name ->
            val k = normalizeSearchText(name)
            if (k.isEmpty()) return@forEachIndexed
            display.getOrPut(k) { name }
            weights[k] = (weights[k] ?: 0.0) + score * (if (i == 0) 1.0 else CO_ARTIST_WEIGHT)
        }
    }

    // 1b) Sinyal dilewati / selesai diputar menggeser bobot artis (0,3x..1,4x).
    for (k in weights.keys.toList()) weights[k] = (weights[k] ?: 0.0) * signals.multiplier(k)

    // 1c) Lagu di "Lagu Disukai": bonus tetap untuk artisnya (tanpa peluruhan: tidak ada waktu suka),
    //     dibatasi per artis supaya satu artis dengan puluhan lagu disukai tidak menutup yang lain.
    val likeBonus = HashMap<String, Double>()
    for (track in likedTracks) {
        splitArtists(track.artistText).forEachIndexed { i, name ->
            val k = normalizeSearchText(name)
            if (k.isEmpty()) return@forEachIndexed
            display.getOrPut(k) { name }
            val add = if (i == 0) LIKE_BONUS else LIKE_BONUS * CO_ARTIST_WEIGHT
            likeBonus[k] = minOf(LIKE_BONUS_CAP, (likeBonus[k] ?: 0.0) + add)
        }
    }
    for ((k, bonus) in likeBonus) weights[k] = (weights[k] ?: 0.0) + bonus

    // 2) Bonus kecil untuk artis yang namanya cocok dengan kata kunci yang pernah dicari.
    searchHistory.take(MAX_SEARCH_TERMS).forEachIndexed { index, query ->
        val bonus = SEARCH_BONUS * SEARCH_DECAY.pow(index)
        for (k in weights.keys.toList()) {
            if (sameArtist(query, k)) weights[k] = (weights[k] ?: 0.0) + bonus
        }
    }

    val artists =
        weights.entries
            .map { TasteArtist(it.key, display[it.key] ?: it.key, it.value) }
            .sortedByDescending { it.weight }

    // 3) Kata penanda aliran dari judul playlist yang diputar (bobot meluruh sama seperti log).
    val kw = LinkedHashMap<String, Double>()
    for (play in recent) {
        val title = play.playlistTitle?.let { normalizeSearchText(it) }.orEmpty()
        if (title.isEmpty()) continue
        val w = decayWeight(nowMs - play.playedAt)
        for (word in TASTE_KEYWORDS) if (title.contains(word)) kw[word] = (kw[word] ?: 0.0) + w
    }
    return TasteProfile(log.size, artists, emptyMap(), normalizeToMax(kw))
}

private const val MAX_SEARCH_TERMS = 10

private fun normalizeToMax(values: Map<String, Double>): Map<String, Double> {
    val max = values.values.maxOrNull() ?: return emptyMap()
    if (max <= 0.0) return emptyMap()
    return values.mapValues { it.value / max }
}

/** Kata penanda aliran untuk satu nama genre Deezer ("Rap/Hip Hop" -> "rap", "hip hop"). */
fun genreKeywords(genreName: String): List<String> {
    val n = normalizeSearchText(genreName)
    val direct = TASTE_KEYWORDS.filter { n.contains(it) }
    val alias = GENRE_ALIASES.filter { n.contains(it.first) }.map { it.second }
    return (direct + alias).distinct()
}

/**
 * Menambahkan genre. [genresByArtist] = id genre per kunci artis ([TasteArtist.key]); bobot artis dibagi rata ke
 * genre-genrenya, lalu dinormalkan jadi porsi. [genreNames] (id -> nama) menambah kata penanda aliran supaya deretan
 * bertanda ikut naik; kekuatan kata penanda dari genre = porsi genre dibagi porsi terbesar (terbesar = 1).
 */
fun TasteProfile.withGenres(
    genresByArtist: Map<String, List<Long>>,
    genreNames: Map<Long, String>,
): TasteProfile {
    val raw = HashMap<Long, Double>()
    for (artist in artists) {
        val ids = genresByArtist[artist.key].orEmpty().distinct()
        if (ids.isEmpty()) continue
        for (id in ids) raw[id] = (raw[id] ?: 0.0) + artist.weight / ids.size
    }
    val total = raw.values.sum()
    if (total <= 0.0) return this
    val shares = raw.mapValues { it.value / total }
    val top = shares.values.maxOrNull() ?: 1.0
    val merged = LinkedHashMap(keywords)
    for ((id, share) in shares) {
        val name = genreNames[id] ?: continue
        for (word in genreKeywords(name)) {
            merged[word] = minOf(1.0, (merged[word] ?: 0.0) + share / top)
        }
    }
    return copy(genreWeights = shares, keywords = merged)
}

/**
 * Artis favorit menurut profil (bukan jumlah putaran seumur hidup): urutan = bobot, jumlah putaran tetap jumlah
 * sebenarnya di [log] supaya tampilan "N kali" tidak berubah arti.
 */
fun TasteProfile.topArtists(
    log: List<PlayLogEntry>,
    limit: Int = HOME_TOP_ARTISTS,
): List<TopArtist> {
    val counts = HashMap<String, Int>()
    for (entry in log) {
        for (name in splitArtists(entry.track.artistText)) {
            val k = normalizeSearchText(name)
            counts[k] = (counts[k] ?: 0) + 1
        }
    }
    return artists.take(limit).map { TopArtist(it.name, counts[it.key] ?: 0) }
}

/** Satu judul lagu terbaru per kunci artis (untuk mencari album artis itu di Deezer). Log terbaru-dulu. */
fun sampleTitlesByArtist(log: List<PlayLogEntry>): Map<String, String> {
    val out = LinkedHashMap<String, String>()
    for (entry in log) {
        for (name in splitArtists(entry.track.artistText)) {
            val k = normalizeSearchText(name)
            if (k.isNotEmpty()) out.putIfAbsent(k, entry.track.title)
        }
    }
    return out
}

/** Kekuatan deretan untuk profil ini: kata penanda terkuat di [ShelfDef.tags]; deretan tanpa tanda = 0. */
fun shelfAffinity(
    shelf: ShelfDef,
    taste: TasteProfile,
): Double = shelf.tags.maxOfOrNull { taste.keywords[it] ?: 0.0 } ?: 0.0

/**
 * Mengurutkan ulang deretan menurut selera tanpa merusak irama tata letak: deretan TANPA tanda (Rilis baru, Chart,
 * dll.) tetap di posisinya; deretan bertanda saling bertukar tempat di antara posisi milik deretan bertanda, yang
 * paling cocok di depan (urutan sama dipertahankan). Profil belum cukup atau tidak ada yang cocok = urutan asli.
 */
fun rankShelves(
    shelves: List<ShelfDef>,
    taste: TasteProfile,
): List<ShelfDef> {
    if (!taste.isWarm) return shelves
    val slots = shelves.indices.filter { shelves[it].tags.isNotEmpty() }
    val ranked = slots.map { shelves[it] }.sortedByDescending { shelfAffinity(it, taste) } // sortir stabil
    if (ranked.none { shelfAffinity(it, taste) > 0.0 }) return shelves
    val out = shelves.toMutableList()
    slots.forEachIndexed { i, slot -> out[slot] = ranked[i] }
    return out
}
