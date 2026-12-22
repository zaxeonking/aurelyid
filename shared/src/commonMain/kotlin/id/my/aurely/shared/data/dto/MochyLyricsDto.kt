package id.my.aurely.shared.data.dto

import id.my.aurely.shared.domain.lyrics.LyricLine
import id.my.aurely.shared.domain.lyrics.LyricWord
import id.my.aurely.shared.domain.lyrics.finalizeLines
import id.my.aurely.shared.domain.lyrics.parseLrc
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement

internal data class SimpMusicHit(
    val title: String,
    val artist: String,
    val durationSeconds: Double?,
    val syncedLyrics: String?,
    val richSyncLyrics: String?,
)

internal fun parseSimpMusicHits(body: JsonElement?): List<SimpMusicHit> {
    val root = body.asObjectOrNull()?.get("data") ?: body
    val entries: List<JsonElement> =
        when (root) {
            is JsonArray -> root
            else -> if (root.asObjectOrNull() != null) listOf(root!!) else emptyList()
        }
    return entries.mapNotNull { element ->
        val o = element.asObjectOrNull() ?: return@mapNotNull null
        val synced = o["syncedLyrics"].stringOrNull()?.takeIf { it.isNotBlank() }
        val rich = o["richSyncLyrics"].stringOrNull()?.takeIf { it.isNotBlank() }
        if (synced == null && rich == null) return@mapNotNull null
        SimpMusicHit(
            title = o["songTitle"].text(),
            artist = o["artistName"].text(),
            durationSeconds = o["durationSeconds"].numberOrNull()?.takeIf { it > 0.0 },
            syncedLyrics = synced,
            richSyncLyrics = rich,
        )
    }
}

internal fun parseSimpMusicRichSync(text: String): List<LyricLine>? {
    val parsed = (parseJsonText(text) as? id.my.aurely.shared.core.result.Outcome.Ok)?.value as? JsonArray ?: return null
    val lines = ArrayList<LyricLine>(parsed.size)
    for (entry in parsed) {
        val o = entry.asObjectOrNull() ?: continue
        val start = o["ts"].numberOrNull() ?: continue
        val end = o["te"].numberOrNull()
        val pieces = (o["l"] as? JsonArray) ?: JsonArray(emptyList())
        val words = ArrayList<LyricWord>(pieces.size)
        for (piece in pieces) {
            val p = piece.asObjectOrNull() ?: continue
            val c = p["c"].stringOrNull() ?: continue
            val offset = p["o"].numberOrNull() ?: 0.0
            if (c.isBlank() && words.isNotEmpty()) {
                val last = words.removeAt(words.lastIndex)
                words += last.copy(text = last.text + c)
            } else if (c.isNotEmpty()) {
                words += LyricWord(start + offset, 0.0, c)
            }
        }
        val fixed =
            words.mapIndexed { i, w ->
                val next = words.getOrNull(i + 1)?.time ?: end
                w.copy(end = if (next != null && next > w.time) next else 0.0)
            }
        val lineText = (o["x"].stringOrNull()?.takeIf { it.isNotBlank() } ?: fixed.joinToString("") { it.text }).trimEnd()
        if (lineText.isBlank()) continue
        lines += LyricLine(time = start, text = lineText, end = end, words = fixed)
    }
    if (lines.isEmpty()) return null
    return finalizeLines(lines.sortedBy { it.time })
}

internal fun SimpMusicHit.toLines(): List<LyricLine>? {
    richSyncLyrics?.let { parseSimpMusicRichSync(it) }?.let { return it }
    val lrc = syncedLyrics ?: return null
    return parseLrc(lrc).takeIf { it.isNotEmpty() }?.let { finalizeLines(it) }
}

internal data class KugouCandidate(
    val id: String,
    val accessKey: String,
    val song: String,
    val singer: String,
    val durationMs: Double?,
)

internal fun parseKugouCandidates(body: JsonElement?): List<KugouCandidate> {
    val array = body.asObjectOrNull()?.get("candidates") as? JsonArray ?: return emptyList()
    return array.mapNotNull { element ->
        val o = element.asObjectOrNull() ?: return@mapNotNull null
        val id = (o["id"].stringOrNull() ?: o["id"].numberOrNull()?.toLong()?.toString()) ?: return@mapNotNull null
        val key = o["accesskey"].stringOrNull() ?: return@mapNotNull null
        KugouCandidate(id, key, o["song"].text(), o["singer"].text(), o["duration"].numberOrNull())
    }
}

internal data class KugouSong(
    val hash: String,
    val name: String,
    val singer: String,
    val durationSeconds: Double?,
)

internal fun parseKugouSongs(body: JsonElement?): List<KugouSong> {
    val info = body.asObjectOrNull()?.get("data").asObjectOrNull()?.get("info") as? JsonArray ?: return emptyList()
    return info.mapNotNull { element ->
        val o = element.asObjectOrNull() ?: return@mapNotNull null
        val hash = o["hash"].stringOrNull()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
        KugouSong(hash, o["songname"].text(), o["singername"].text(), o["duration"].numberOrNull())
    }
}

internal fun parseKugouContent(body: JsonElement?): String? =
    body.asObjectOrNull()?.get("content").stringOrNull()?.takeIf { it.isNotEmpty() }
