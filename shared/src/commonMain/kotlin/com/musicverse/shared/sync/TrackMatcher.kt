package com.musicverse.shared.sync

import com.musicverse.shared.core.text.normalizeSearchText
import com.musicverse.shared.domain.track.Track
import kotlin.math.abs

/**
 * Pencocokan lagu LINTAS layanan. Spotify punya ISRC, YouTube Music tidak, jadi satu lagu punya sampai dua
 * identitas ([ids]): `isrc:<KODE>` dan `t:<judul>|<artis pertama>` (sudah dilipat). Dua lagu dianggap sama bila
 * SALAH SATU identitasnya sama.
 */
object TrackMatcher {
    private val BRACKETS = Regex("""[(\[{][^)\]}]*[)\]}]""")
    private val FEAT = Regex("""\b(feat|ft|featuring)\b.*$""")
    private val DASH_SUFFIX = Regex("""\s[-–]\s.*$""")
    private val ARTIST_SPLIT = Regex("""\s*(,|&|;|\bx\b|\bfeat\b|\bft\b)\s*""")

    private fun alnum(text: String): String =
        buildString {
            for (c in text) if (c.isLetterOrDigit()) append(c)
        }

    private fun foldTitle(title: String): String {
        val lowered = normalizeSearchText(title)
        val stripped = alnum(FEAT.replace(DASH_SUFFIX.replace(BRACKETS.replace(lowered, " "), ""), " "))
        return stripped.ifEmpty { alnum(lowered) }
    }

    private fun foldFirstArtist(artistText: String): String {
        val first = normalizeSearchText(artistText).split(ARTIST_SPLIT).firstOrNull().orEmpty()
        return alnum(first)
    }

    private fun foldAllArtists(artistText: String): String = alnum(normalizeSearchText(artistText))

    fun ids(track: Track): Set<String> {
        val out = LinkedHashSet<String>(2)
        track.isrc
            ?.trim()
            ?.uppercase()
            ?.takeIf { it.isNotEmpty() }
            ?.let { out.add("isrc:$it") }
        val title = foldTitle(track.title)
        if (title.isNotEmpty()) out.add("t:$title|${foldFirstArtist(track.artistText)}")
        return out
    }

    /** Skor 0..100. >= [MIN_SCORE] = cukup yakin. */
    fun score(
        wanted: Track,
        candidate: Track,
    ): Int {
        val a = wanted.isrc?.trim()?.uppercase().orEmpty()
        val b = candidate.isrc?.trim()?.uppercase().orEmpty()
        if (a.isNotEmpty() && a == b) return 100
        var score = 0
        val wt = foldTitle(wanted.title)
        val ct = foldTitle(candidate.title)
        if (wt.isNotEmpty() && wt == ct) {
            score += 50
        } else if (wt.isNotEmpty() && ct.isNotEmpty() && (wt in ct || ct in wt)) {
            score += 25
        }
        val wa = foldFirstArtist(wanted.artistText)
        val ca = foldFirstArtist(candidate.artistText)
        if (wa.isNotEmpty() && wa == ca) {
            score += 30
        } else if (wa.isNotEmpty() && ca.isNotEmpty() && (wa in foldAllArtists(candidate.artistText) || ca in foldAllArtists(wanted.artistText))) {
            score += 15
        }
        val wd = wanted.durationSeconds
        val cd = candidate.durationSeconds
        if (wd != null && cd != null) {
            val diff = abs(wd - cd)
            score +=
                when {
                    diff <= 3 -> 20
                    diff <= 8 -> 10
                    diff > 15 -> -30
                    else -> 0
                }
        }
        return score.coerceIn(0, 99)
    }

    const val MIN_SCORE = 70

    fun best(
        wanted: Track,
        candidates: List<RemoteTrack>,
        minScore: Int = MIN_SCORE,
    ): RemoteTrack? =
        candidates
            .map { it to score(wanted, it.track) }
            .filter { it.second >= minScore }
            .maxByOrNull { it.second }
            ?.first
}
