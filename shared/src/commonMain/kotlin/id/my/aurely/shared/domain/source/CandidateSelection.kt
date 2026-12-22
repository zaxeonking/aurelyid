package id.my.aurely.shared.domain.source

import id.my.aurely.shared.core.text.JS_SPACE
import id.my.aurely.shared.core.text.jsRound
import id.my.aurely.shared.core.text.trimJs
import id.my.aurely.shared.domain.lyrics.stripArtistPrefix

const val MAX_CANDIDATES = 2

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

fun checkBudgetMs(expectedSeconds: Double?): Long {
    if (expectedSeconds == null || expectedSeconds <= CHECK_BUDGET_SHORT_S) return CHECK_BUDGET_MIN_MS
    if (expectedSeconds >= CHECK_BUDGET_LONG_S) return CHECK_BUDGET_MAX_MS
    val ratio = (expectedSeconds - CHECK_BUDGET_SHORT_S) / (CHECK_BUDGET_LONG_S - CHECK_BUDGET_SHORT_S)
    return jsRound(CHECK_BUDGET_MIN_MS + ratio * (CHECK_BUDGET_MAX_MS - CHECK_BUDGET_MIN_MS))
}

fun probeTimeoutMs(
    strict: Boolean,
    tier: NetworkTier,
    check: Boolean,
): Long {
    if (check) return CHECK_PROBE_TIMEOUT_MS
    return if (strict || tier != NetworkTier.Good) 12_000L else 7_000L
}

fun clockSecondsOf(seconds: Double?): Int? {
    if (seconds == null || seconds.isNaN() || seconds.isInfinite()) return null
    val rounded = jsRound(seconds)
    return if (rounded > 0) rounded.toInt() else null
}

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

data class RankedHit(
    val hit: SourceHit,
    val score: Double,
    val tolerant: Boolean,
    val rank: Double,
)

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
            val versionBias = if (hit.isSongRecording) 0.1 else if (hit.isOtherVersion) -0.1 else 0.0
            val sameAlbum = wanted.album.isNotEmpty() && hit.album.isNotEmpty() && sameSpelling(wanted.album, hit.album)
            val albumBias = if (sameAlbum) 0.1 else 0.0
            val rank =
                score - (if (differs) 0.3 else 0.0) + (if (exact) 0.05 else 0.0) + (if (sameArtist) 0.2 else 0.0) + versionBias + albumBias
            Triple(RankedHit(hit, score, tolerant, rank), blocked || unrelated, rankInResults)
        }
    val accepted = scored.filter { it.first.score >= ACCEPT_SCORE && !it.second }
    val hasSongRecording = accepted.any { it.first.hit.isSongRecording }
    return accepted
        .filter { !hasSongRecording || !it.first.hit.isOtherVersion }
        .sortedByDescending { it.first.rank }
        .take(MAX_CANDIDATES)
        .map { it.first }
}
