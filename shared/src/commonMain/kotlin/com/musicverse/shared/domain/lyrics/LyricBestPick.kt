package com.musicverse.shared.domain.lyrics

import kotlin.math.abs

/** Selisih durasi terbesar yang masih dianggap rekaman PERSIS sama (detik); lebih dari ini = hanya "mirip". */
const val EXACT_DURATION_DIFF_S = 3.0

/** Seberapa cocok satu hasil dengan lagu yang diminta. */
enum class MatchGrade {
    /** Judul dan artis sama, durasi selisih <= [EXACT_DURATION_DIFF_S] (atau hasil provider kata yang lolos [plausibleFor]). */
    Exact,

    /** Lolos [matchesTrack] / saringan durasi biasa, tetapi tidak sampai persis (durasi/artis tidak diketahui atau agak beda). */
    Close,
}

/** Apakah waktu lirik sama dengan audio lagu ini. */
enum class TimeMatch {
    /** Terbukti sama: durasi rekaman selisih kecil, atau waktunya cocok dengan sumber lain yang durasinya terbukti sama. */
    Same,

    /** Terbukti beda: durasi/akhir lirik tidak cocok, atau waktunya menyimpang dari sumber yang terbukti sama. */
    Different,

    /** Belum bisa dipastikan (belum ada pembanding). */
    Unknown,
}

/**
 * Satu hasil lirik dari satu sumber, siap dibandingkan. [durationGap] = selisih durasi dengan lagu bila diketahui.
 * [timeMatch] `null` = turunkan dari [grade] (Exact = [TimeMatch.Same], selain itu [TimeMatch.Unknown]).
 */
data class LyricOffer(
    val origin: LyricOrigin,
    val result: LyricsResult,
    val grade: MatchGrade,
    val durationGap: Double? = null,
    val timeMatch: TimeMatch? = null,
) {
    val baseMatch: TimeMatch get() = timeMatch ?: if (grade == MatchGrade.Exact) TimeMatch.Same else TimeMatch.Unknown
}

/** Selisih mulai baris (median, detik) yang masih dianggap waktu SAMA antara dua sumber. */
const val SAME_TIMING_MEDIAN_S = 1.2

private const val MIN_AGREE_LINES = 3

/** Akhir lirik per kata harus tidak melewati durasi lagu lebih dari ini (detik). */
private const val WORD_END_OVERRUN_S = EXACT_DURATION_DIFF_S

/** Lirik per kata yang berakhir sebelum bagian ini dari lagu (lagu >= 60 dtk) dianggap versi lain. */
private const val WORD_END_MIN_FRACTION = 0.5

/**
 * Pemeriksaan tanpa pembanding untuk hasil provider kata (tidak membawa durasi): [TimeMatch.Different] bila lirik
 * berakhir melewati durasi lagu atau berakhir terlalu dini, selain itu [TimeMatch.Unknown] (durasi tak diketahui juga
 * Unknown). Tidak pernah [TimeMatch.Same]: itu butuh pembanding ([LyricPicker]).
 */
fun wordTimeCheck(
    lines: List<LyricLine>,
    durationSeconds: Double?,
): TimeMatch {
    if (durationSeconds == null || durationSeconds <= 0.0) return TimeMatch.Unknown
    val last = lines.lastOrNull() ?: return TimeMatch.Unknown
    val end = last.end ?: last.time
    if (end > durationSeconds + WORD_END_OVERRUN_S) return TimeMatch.Different
    if (durationSeconds >= 60.0 && end < durationSeconds * WORD_END_MIN_FRACTION) return TimeMatch.Different
    return TimeMatch.Unknown
}

/**
 * Median jarak mulai baris [candidate] ke baris [reference] (detik); baris yang teksnya sama dicocokkan ke teks yang
 * sama, selain itu ke mulai baris terdekat. `null` bila baris terlalu sedikit untuk dibandingkan.
 */
fun medianStartOffset(
    candidate: List<LyricLine>,
    reference: List<LyricLine>,
): Double? {
    val cand = candidate.filter { it.text.isNotBlank() }
    val ref = reference.filter { it.text.isNotBlank() }
    if (cand.size < MIN_AGREE_LINES || ref.size < MIN_AGREE_LINES) return null
    val allStarts = ref.map { it.time }
    val byText = ref.groupBy { normalizeLyricName(it.text) }.filterKeys { it.isNotEmpty() }
    val diffs =
        cand
            .map { c ->
                val pool = byText[normalizeLyricName(c.text)]?.map { it.time } ?: allStarts
                pool.minOf { abs(it - c.time) }
            }.sorted()
    return diffs[diffs.size / 2]
}

/**
 * Menilai rekaman dari sumber per baris (LRCLIB / NetEase / ovh / YouTube Music): [MatchGrade.Exact] bila judul (setelah
 * dibersihkan) sama persis, artis saling memuat dan KEDUA durasi diketahui dengan selisih <= [EXACT_DURATION_DIFF_S].
 */
fun gradeRecord(
    trackName: String,
    artistName: String,
    recordDurationSeconds: Double?,
    lookup: LyricsLookup,
): MatchGrade {
    val recordTitle = normalizeLyricName(cleanTitle(trackName).ifEmpty { trackName })
    val wantedTitle = normalizeLyricName(lookup.title)
    if (recordTitle.isEmpty() || recordTitle != wantedTitle) return MatchGrade.Close
    val wantedArtist = normalizeLyricName(lookup.primaryArtist)
    val gotArtist = normalizeLyricName(artistName)
    if (wantedArtist.isEmpty() || gotArtist.isEmpty()) return MatchGrade.Close
    if (!(gotArtist.contains(wantedArtist) || wantedArtist.contains(gotArtist))) return MatchGrade.Close
    val wantedDuration = lookup.durationSeconds
    if (wantedDuration == null || recordDurationSeconds == null) return MatchGrade.Close
    return if (abs(recordDurationSeconds - wantedDuration) <= EXACT_DURATION_DIFF_S) MatchGrade.Exact else MatchGrade.Close
}

/** Selisih durasi rekaman dengan lagu, `null` bila salah satunya tidak diketahui. */
fun durationGapOf(
    recordDurationSeconds: Double?,
    lookup: LyricsLookup,
): Double? {
    val wanted = lookup.durationSeconds ?: return null
    val got = recordDurationSeconds ?: return null
    return abs(got - wanted)
}

private fun LyricsResult.isLyric(): Boolean = this is LyricsResult.Synced || this is LyricsResult.Plain

private fun LyricsResult.isWordSynced(): Boolean = this is LyricsResult.Synced && wordSynced

/**
 * Memilih satu hasil dari semua yang terkumpul (mode "cari di semua sumber dulu"). Tingkat, yang lebih kecil menang:
 * 0. Per kata ASLI dan waktunya sama dengan lagu (bila [LyricProviderPrefs.wordFirst]).
 * 1. Berwaktu dan waktunya sama (per baris dari sumber mana pun yang durasinya terbukti cocok; per kata yang belum
 *    bisa dibuktikan tapi tidak bertentangan juga di sini bila "Utamakan per kata" mati).
 * 2. Berwaktu tetapi waktunya beda / belum pasti.
 * 3. Lirik polos.
 * Dalam satu tingkat: waktu terbukti sama sebelum yang belum pasti, lalu urutan prioritas pengguna
 * ([LyricProviderPrefs.sourceOrder]), lalu selisih durasi terkecil.
 *
 * Waktu lirik per kata tidak membawa durasi, jadi dibandingkan dengan sumber per baris yang durasinya terbukti sama
 * ([medianStartOffset] <= [SAME_TIMING_MEDIAN_S]) dari SEMUA sumber yang sudah menjawab. Tanpa pembanding, dipakai
 * pemeriksaan akhir lirik vs durasi ([wordTimeCheck]).
 */
class LyricPicker(
    private val prefs: LyricProviderPrefs,
    /** Judul + artis + album: bukti bahasa asli lagu. Kosong = hanya dari lirik yang masuk. */
    songText: String = "",
) {
    private val songScript = LyricScript.dominantScript(songText)
    private val order = LyricSourceOrder.normalize(prefs.sourceOrder)

    private fun indexOf(origin: LyricOrigin): Int = order.indexOf(origin).let { if (it < 0) order.size else it }

    private data class Rank(
        val lastResort: Int,
        /** 1 = sumber Tiongkok untuk lagu yang bukan berbahasa Mandarin. */
        val foreign: Int,
        /** Jarak dari hasil yang bahasanya paling cocok (0 = cocok). */
        val language: Int,
        val tier: Int,
        val unproven: Int,
        /** Duet dan vokal latar (negatif = lebih kaya). */
        val features: Int,
        val order: Int,
        val gap: Double,
    ) : Comparable<Rank> {
        override fun compareTo(other: Rank): Int {
            lastResort.compareTo(other.lastResort).let { if (it != 0) return it }
            language.compareTo(other.language).let { if (it != 0) return it }
            tier.compareTo(other.tier).let { if (it != 0) return it }
            unproven.compareTo(other.unproven).let { if (it != 0) return it }
            foreign.compareTo(other.foreign).let { if (it != 0) return it }
            features.compareTo(other.features).let { if (it != 0) return it }
            order.compareTo(other.order).let { if (it != 0) return it }
            return gap.compareTo(other.gap)
        }
    }

    private class Judged(
        val offer: LyricOffer,
        val match: TimeMatch,
        val language: Int,
        val foreign: Boolean,
    )

    /** Waktu tiap tawaran: hasil per kata yang belum Same dibandingkan dengan semua sumber yang terbukti Same. */
    private fun judge(offers: List<LyricOffer>): List<Judged> {
        val refs =
            offers.filter { it.baseMatch == TimeMatch.Same && it.result is LyricsResult.Synced }
        return offers.map { o ->
            var match = o.baseMatch
            val lyric = o.result
            if (match != TimeMatch.Same && o.result.isWordSynced() && lyric is LyricsResult.Synced) {
                val offsets = refs.mapNotNull { r -> medianStartOffset(lyric.lines, (r.result as LyricsResult.Synced).lines) }
                if (offsets.isNotEmpty()) match = if (offsets.any { it <= SAME_TIMING_MEDIAN_S }) TimeMatch.Same else TimeMatch.Different
            }
            match
        }.let { matches ->
            val language = judgeLyricLanguages(offers, songScript)
            offers.mapIndexed { i, o -> Judged(o, matches[i], language[i].distance, language[i].foreign) }
        }
    }

    private fun timeOk(
        match: TimeMatch,
        word: Boolean,
    ): Boolean = match == TimeMatch.Same || (word && match == TimeMatch.Unknown)

    private fun rankOf(j: Judged): Rank {
        val o = j.offer
        val word = o.result.isWordSynced() && !isSyllableSplit((o.result as LyricsResult.Synced).lines)
        val synced = o.result is LyricsResult.Synced
        val ok = timeOk(j.match, word)
        val tier =
            when {
                prefs.wordFirst && word && ok -> 0
                synced && ok -> 1
                synced -> 2
                else -> 3
            }
        return Rank(
            lastResort = if (o.origin == LyricOrigin.YtAutoCaption) 1 else 0,
            foreign = if (j.foreign) 1 else 0,
            language = j.language,
            tier = tier,
            features = -lyricFeatureScore(o.result),
            unproven = if (j.match == TimeMatch.Same) 0 else 1,
            order = indexOf(o.origin),
            gap = o.durationGap ?: UNKNOWN_GAP,
        )
    }

    private fun best(offers: List<LyricOffer>): Judged? =
        judge(offers.map { it.copy(result = repairLyrics(it.result)) }.filter { it.result.isLyric() })
            .minByOrNull { rankOf(it) }

    /** Hasil terbaik, `null` bila tidak ada satu pun lirik (instrumental/kosong tidak dihitung). */
    fun pick(offers: List<LyricOffer>): LyricOffer? = best(offers)?.offer

    /**
     * Batas atas terbaik yang MUNGKIN dari sumber yang belum menjawab: per kata bila sumbernya provider kata, waktunya
     * sama, pada posisinya di urutan.
     */
    private fun optimistic(origin: LyricOrigin): Rank =
        Rank(
            lastResort = if (origin == LyricOrigin.YtAutoCaption) 1 else 0,
            foreign = 0,
            language = 0,
            tier = if (prefs.wordFirst && LyricSourceOrder.isWordProvider(origin) && origin !in LINE_ONLY) 0 else 1,
            unproven = 0,
            features = 0,
            order = indexOf(origin),
            gap = 0.0,
        )

    /**
     * `true` bila hasil terbaik sekarang tidak mungkin dikalahkan sumber yang masih ditunggu: pencarian boleh
     * dihentikan. Hasil per kata yang waktunya belum terbukti Same tetap menunggu sumber per baris yang bisa
     * menjadi pembandingnya.
     */
    fun canStop(
        offers: List<LyricOffer>,
        pending: Collection<LyricOrigin>,
    ): Boolean {
        val best = best(offers) ?: return false
        if (best.offer.result.isWordSynced() && best.match != TimeMatch.Same && pending.any { it in REFERENCE_ORIGINS }) return false
        // Judul beraksara non-Latin tetapi hasil terbaik bukan aksara itu (terjemahan/romanisasi): terus cari.
        if (pending.isNotEmpty() && !matchesSongScript(best.offer.result, songScript)) return false
        // Fitur (duet/latar) sumber yang belum menjawab tidak diketahui: tidak menahan henti dini.
        val current = rankOf(best).copy(features = 0)
        return pending.none { optimistic(it) < current }
    }

    private companion object {
        const val UNKNOWN_GAP = 99.0

        /** Provider yang tidak pernah memberi waktu per kata. */
        val LINE_ONLY = setOf(LyricOrigin.YtSubtitle, LyricOrigin.YtAutoCaption)

        /** Sumber per baris yang durasinya bisa dibuktikan, jadi bisa menjadi pembanding waktu. */
        val REFERENCE_ORIGINS = setOf(LyricOrigin.YtMusic, LyricOrigin.Lrclib, LyricOrigin.Netease, LyricOrigin.Ovh)
    }
}
