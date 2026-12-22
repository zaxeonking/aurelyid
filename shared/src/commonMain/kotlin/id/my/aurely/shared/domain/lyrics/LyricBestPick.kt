package id.my.aurely.shared.domain.lyrics

import kotlin.math.abs

const val EXACT_DURATION_DIFF_S = 3.0

enum class MatchGrade {
    Exact,

    Close,
}

enum class TimeMatch {
    Same,

    Different,

    Unknown,
}

data class LyricOffer(
    val origin: LyricOrigin,
    val result: LyricsResult,
    val grade: MatchGrade,
    val durationGap: Double? = null,
    val timeMatch: TimeMatch? = null,
) {
    val baseMatch: TimeMatch get() = timeMatch ?: if (grade == MatchGrade.Exact) TimeMatch.Same else TimeMatch.Unknown
}

const val SAME_TIMING_MEDIAN_S = 1.2

private const val MIN_AGREE_LINES = 3

private const val WORD_END_OVERRUN_S = EXACT_DURATION_DIFF_S

private const val WORD_END_MIN_FRACTION = 0.5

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

class LyricPicker(
    private val prefs: LyricProviderPrefs,
    songText: String = "",
) {
    private val songScript = LyricScript.dominantScript(songText)
    private val order = LyricSourceOrder.normalize(prefs.sourceOrder)

    private fun indexOf(origin: LyricOrigin): Int = order.indexOf(origin).let { if (it < 0) order.size else it }

    private data class Rank(
        val lastResort: Int,
        val foreign: Int,
        val language: Int,
        val tier: Int,
        val unproven: Int,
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

    fun pick(offers: List<LyricOffer>): LyricOffer? = best(offers)?.offer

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

    fun canStop(
        offers: List<LyricOffer>,
        pending: Collection<LyricOrigin>,
    ): Boolean {
        val best = best(offers) ?: return false
        if (best.offer.result.isWordSynced() && best.match != TimeMatch.Same && pending.any { it in REFERENCE_ORIGINS }) return false
        if (pending.isNotEmpty() && !matchesSongScript(best.offer.result, songScript)) return false
        val current = rankOf(best).copy(features = 0)
        return pending.none { optimistic(it) < current }
    }

    private companion object {
        const val UNKNOWN_GAP = 99.0

        val LINE_ONLY = setOf(LyricOrigin.YtSubtitle, LyricOrigin.YtAutoCaption)

        val REFERENCE_ORIGINS = setOf(LyricOrigin.YtMusic, LyricOrigin.Lrclib, LyricOrigin.Netease, LyricOrigin.Ovh)
    }
}
