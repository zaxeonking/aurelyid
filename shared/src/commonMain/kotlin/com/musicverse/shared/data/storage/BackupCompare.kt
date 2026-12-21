package com.musicverse.shared.data.storage

import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.data.dto.asObjectOrNull
import com.musicverse.shared.data.dto.numberOrNull
import com.musicverse.shared.data.dto.parseJsonText
import com.musicverse.shared.data.dto.stringOrNull
import com.musicverse.shared.domain.playlist.trackIdentity
import kotlinx.serialization.json.JsonArray

/** Hubungan isi data di HP dengan isi cadangan cloud (dipakai pemeriksaan cadangan sesudah login). */
enum class BackupRelation {
    /** Tidak ada yang berbeda: langsung lolos. */
    Same,

    /** HP punya data yang belum ada di cadangan, cadangan tidak punya yang kurang di HP: cadangan cukup ditambah. */
    LocalHasMore,

    /** Cadangan punya data yang belum ada di HP (HP tidak punya yang lebih): tawarkan pulihkan. */
    CloudHasMore,

    /** Dua-duanya punya data yang tidak dimiliki pihak lain: pulihkan (gabung) dulu, lalu cadangan ditambah. */
    Mixed,
}

/** Jumlah entri yang ADA di satu sisi saja, per jenis. */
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
    /** Isi yang hanya ada di cadangan cloud (untuk dialog "pulihkan?"). */
    val cloudOnly: BackupOnly,
    /** Isi yang hanya ada di HP ini (akan ditambahkan ke cadangan). */
    val localOnly: BackupOnly,
)

/**
 * Bandingkan DUA cadangan (HP vs cloud) per entri, bukan per jumlah: playlist (id), lagu di playlist (identitas lagu),
 * playlist tersimpan (id), log putar (lagu + waktu), dan keberadaan kunci pengaturan lain. NILAI pengaturan yang berbeda
 * tidak dihitung "lebih/kurang" (pengaturan sering berubah dan bukan data yang hilang). Riwayat "terakhir diputar"
 * dilewati: urutannya selalu berubah.
 */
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
