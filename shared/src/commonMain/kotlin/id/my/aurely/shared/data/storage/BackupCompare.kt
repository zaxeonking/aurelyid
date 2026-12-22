package id.my.aurely.shared.data.storage

import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.data.dto.asObjectOrNull
import id.my.aurely.shared.data.dto.numberOrNull
import id.my.aurely.shared.data.dto.parseJsonText
import id.my.aurely.shared.data.dto.stringOrNull
import id.my.aurely.shared.domain.playlist.trackIdentity
import kotlinx.serialization.json.JsonArray

enum class BackupRelation {
    Same,

    LocalHasMore,

    CloudHasMore,

    Mixed,
}

data class BackupOnly(
    val playlists: Int = 0,
    val tracks: Int = 0,
    val plays: Int = 0,
    val saved: Int = 0,
    val settings: Int = 0,
) {
    val total: Int get() = playlists + tracks + plays + saved + settings
}

data class BackupCompare(
    val relation: BackupRelation,
    val cloudOnly: BackupOnly,
    val localOnly: BackupOnly,
)

fun compareBackups(
    local: LegacyExport,
    cloud: LegacyExport,
): BackupCompare {
    val l = backupEntries(local)
    val c = backupEntries(cloud)
    val localOnly = tally(l - c)
    val cloudOnly = tally(c - l)
    val relation =
        when {
            localOnly.total == 0 && cloudOnly.total == 0 -> BackupRelation.Same
            cloudOnly.total == 0 -> BackupRelation.LocalHasMore
            localOnly.total == 0 -> BackupRelation.CloudHasMore
            else -> BackupRelation.Mixed
        }
    return BackupCompare(relation, cloudOnly, localOnly)
}

private val SKIPPED_KEYS = setOf(LegacyKeys.RECENT)

private fun backupEntries(export: LegacyExport): Set<String> {
    val out = HashSet<String>()
    for ((key, raw) in export.items) {
        when (key) {
            in SKIPPED_KEYS -> Unit
            LegacyKeys.MY_PLAYLISTS -> collectPlaylists(raw, out)
            LegacyKeys.LIBRARY -> collectSaved(raw, out)
            LegacyKeys.PLAY_LOG -> collectPlays(raw, out)
            else -> out += "k:$key"
        }
    }
    return out
}

private fun jsonArrayField(
    raw: String,
    field: String,
): JsonArray? =
    ((parseJsonText(raw) as? Outcome.Ok)?.value).asObjectOrNull()?.get(field) as? JsonArray

private fun collectPlaylists(
    raw: String,
    out: MutableSet<String>,
) {
    for (el in jsonArrayField(raw, "playlists").orEmpty()) {
        val p = el.asObjectOrNull() ?: continue
        val id = p["id"].stringOrNull() ?: continue
        out += "pl:$id"
        for (t in (p["tracks"] as? JsonArray).orEmpty()) {
            val o = t.asObjectOrNull() ?: continue
            val tid = o["id"].stringOrNull() ?: continue
            out += "tr:$id:" + trackIdentity(tid, o["url"].stringOrNull()?.takeIf { it.isNotEmpty() })
        }
    }
}

private fun collectSaved(
    raw: String,
    out: MutableSet<String>,
) {
    for (el in jsonArrayField(raw, "playlists").orEmpty()) {
        val id = el.asObjectOrNull()?.get("id").stringOrNull() ?: continue
        out += "sv:$id"
    }
}

private fun collectPlays(
    raw: String,
    out: MutableSet<String>,
) {
    for (el in jsonArrayField(raw, "items").orEmpty()) {
        val o = el.asObjectOrNull() ?: continue
        val tid = o["track"].asObjectOrNull()?.get("id").stringOrNull() ?: continue
        val at = o["at"].numberOrNull()?.toLong() ?: 0L
        out += "pg:$tid@$at"
    }
}

private fun tally(entries: Set<String>): BackupOnly {
    var pl = 0
    var tr = 0
    var pg = 0
    var sv = 0
    var k = 0
    for (e in entries) {
        when {
            e.startsWith("pl:") -> pl++
            e.startsWith("tr:") -> tr++
            e.startsWith("pg:") -> pg++
            e.startsWith("sv:") -> sv++
            else -> k++
        }
    }
    return BackupOnly(pl, tr, pg, sv, k)
}
