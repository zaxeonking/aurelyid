package id.my.aurely.shared.animatedcover

import id.my.aurely.shared.data.dto.YoutubeHitDto
import id.my.aurely.shared.sync.remote.normalizeForMatch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.abs

private const val MAX_DURATION_DIFF_SEC = 8L

private val OFFICIAL_MARKERS =
    listOf("official video", "official music video", "official mv", "official hd video", "music video", "mv")

private val FILLER_WORDS = listOf("hd", "4k", "uhd", "hq", "1080p", "60fps", "remastered", "remaster", "official", "video", "clip", "explicit")

private val BANNED_WORDS =
    listOf(
        "lyric", "lyrics", "audio", "live", "cover", "remix", "reaction", "karaoke", "instrumental", "slowed",
        "sped up", "speed up", "8d", "nightcore", "reverb", "tutorial", "behind the scenes", "making of", "teaser",
        "trailer", "full album", "visualizer", "visualiser", "dance practice",
    )

private fun words(text: String): String =
    " " + text.lowercase().replace(Regex("""[^\p{L}\p{N}]+"""), " ").trim() + " "

internal fun pickMusicVideo(
    hits: List<YoutubeHitDto>,
    title: String,
    artist: String,
    durationSec: Int?,
): String? {
    val wantTitle = normalizeForMatch(title)
    val artists = artist.split(',', '&').map { normalizeForMatch(it) }.filter { it.isNotEmpty() }
    if (wantTitle.isEmpty() || artists.isEmpty()) return null
    val wantWords = words(title)
    val banned = BANNED_WORDS.filter { " $it " !in wantWords }

    class Candidate(
        val hit: YoutubeHitDto,
        val channelMatch: Boolean,
        val marked: Boolean,
        val diff: Long,
    )

    val candidates =
        hits.mapNotNull { hit ->
            val raw = words(hit.title)
            val cleaned = " ${normalizeForMatch(hit.title)} "
            var rest = cleaned
            for (a in artists) rest = rest.replace(" $a ", " ")
            for (m in OFFICIAL_MARKERS + FILLER_WORDS) rest = rest.replace(" $m ", " ")
            if (rest.trim().replace(Regex("""\s+"""), " ") != wantTitle) return@mapNotNull null
            if (banned.any { " $it " in raw }) return@mapNotNull null
            val marked = OFFICIAL_MARKERS.any { " $it " in raw }
            val channel = normalizeForMatch(hit.artist)
            val channelMatch = channel.isNotEmpty() && artists.any { it == channel || channel.contains(it) || it.contains(channel) }
            if (!marked && (!channelMatch || channel.endsWith(" topic"))) return@mapNotNull null
            val inTitle = artists.any { " $it " in cleaned }
            if (!channelMatch && !inTitle) return@mapNotNull null
            val diff =
                if (durationSec != null && hit.durationSec != null) abs(hit.durationSec - durationSec.toLong()) else 3L
            if (diff > MAX_DURATION_DIFF_SEC) return@mapNotNull null
            Candidate(hit, channelMatch, marked, diff)
        }
    return candidates.sortedWith(compareByDescending<Candidate> { it.marked }.thenByDescending { it.channelMatch }.thenBy { it.diff }).firstOrNull()?.hit?.id
}

class MusicVideoFinder(
    private val search: suspend (query: String) -> List<YoutubeHitDto>?,
    private val memoSize: Int = 300,
    private val trace: (String) -> Unit = {},
) {
    private val lock = Mutex()
    private val memo =
        object : LinkedHashMap<String, String?>(memoSize, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String?>) = size > memoSize
        }

    suspend fun find(
        title: String,
        artist: String,
        durationSec: Int?,
    ): String? {
        val firstArtist = artist.split(',', '&').firstOrNull()?.trim().orEmpty()
        if (title.isBlank() || firstArtist.isEmpty()) return null
        val key = "${firstArtist.lowercase()}|${title.trim().lowercase()}|${durationSec ?: -1}"
        lock.withLock { if (memo.containsKey(key)) return memo[key] }
        val hits =
            search("$firstArtist $title official video") ?: run {
                trace("video clip: YouTube search failed")
                return null
            }
        val id = pickMusicVideo(hits, title, artist, durationSec)
        trace("video clip: ${if (id != null) "picked" else "none matched"}")
        lock.withLock { memo[key] = id }
        return id
    }
}
