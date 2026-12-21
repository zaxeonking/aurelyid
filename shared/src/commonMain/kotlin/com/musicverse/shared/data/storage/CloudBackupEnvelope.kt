package com.musicverse.shared.data.storage

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.data.dto.asObjectOrNull
import com.musicverse.shared.data.dto.numberOrNull
import com.musicverse.shared.data.dto.parseJsonText
import com.musicverse.shared.data.dto.stringOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Pembungkus cadangan untuk Worker R2 (`cloudflare/r2-backup-worker`, kontrak di docs/firebase-r2/MIGRATION-PLAN.md):
 * `{ format: "musicverse-backup", schemaVersion: N, createdAt: ISO-8601, payload: { ...berkas cadangan... } }`.
 * `payload` = berkas cadangan yang SAMA dengan ekspor ke berkas ([BackupExporter]), jadi pulihkan dari cloud memakai
 * jalur gabung yang sama ([unwrapCloudBackup] mengembalikan teks berkas cadangan untuk `restoreBackup`).
 */
const val CLOUD_BACKUP_FORMAT = "musicverse-backup"

object CloudBackupError {
    const val NOT_JSON = "cloud_backup_not_json"
    const val INVALID = "cloud_backup_invalid"
}

/** Membungkus teks berkas cadangan. [backupText] harus JSON objek (hasil [BackupExporter.build]). */
fun wrapCloudBackup(
    backupText: String,
    createdAtMs: Long,
): Outcome<String, MvError.BadResponse> {
    val payload =
        when (val parsed = parseJsonText(backupText, CloudBackupError.NOT_JSON)) {
            is Outcome.Err -> return parsed
            is Outcome.Ok -> parsed.value.asObjectOrNull() ?: return Outcome.Err(MvError.BadResponse(CloudBackupError.INVALID))
        }
    val schema = payload["schema"].numberOrNull()?.toInt()?.takeIf { it >= 1 } ?: BACKUP_VERSION
    return Outcome.Ok(
        buildJsonObject {
            put("format", CLOUD_BACKUP_FORMAT)
            put("schemaVersion", schema)
            put("createdAt", isoUtc(createdAtMs))
            put("payload", payload)
        }.toString(),
    )
}

/** Isi hasil unduhan Worker -> teks berkas cadangan (untuk `restoreBackup`). Format/payload salah = galat. */
fun unwrapCloudBackup(text: String): Outcome<String, MvError.BadResponse> {
    val obj =
        when (val parsed = parseJsonText(text, CloudBackupError.NOT_JSON)) {
            is Outcome.Err -> return parsed
            is Outcome.Ok -> parsed.value.asObjectOrNull() ?: return Outcome.Err(MvError.BadResponse(CloudBackupError.INVALID))
        }
    if (obj["format"].stringOrNull() != CLOUD_BACKUP_FORMAT) return Outcome.Err(MvError.BadResponse(CloudBackupError.INVALID))
    val payload = obj["payload"].asObjectOrNull() ?: return Outcome.Err(MvError.BadResponse(CloudBackupError.INVALID))
    return Outcome.Ok(payload.toString())
}

/** Waktu cadangan (ms) dari `createdAt` pembungkus, untuk ditampilkan; null bila tidak terbaca. */
fun cloudBackupCreatedAtMs(text: String): Long? {
    val obj = (parseJsonText(text, CloudBackupError.NOT_JSON) as? Outcome.Ok)?.value.asObjectOrNull() ?: return null
    return parseIsoUtc(obj["createdAt"].stringOrNull() ?: return null)
}

/** Epoch ms -> `yyyy-MM-ddTHH:mm:ss.SSSZ` (UTC), tanpa java.time supaya tetap commonMain. */
internal fun isoUtc(ms: Long): String {
    val days = ms.floorDiv(86_400_000L)
    val msOfDay = ms.mod(86_400_000L)
    // Algoritma civil-from-days (Howard Hinnant).
    val z = days + 719_468
    val era = z.floorDiv(146_097L)
    val doe = z - era * 146_097
    val yoe = (doe - doe / 1_460 + doe / 36_524 - doe / 146_096) / 365
    val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
    val mp = (5 * doy + 2) / 153
    val d = (doy - (153 * mp + 2) / 5 + 1).toInt()
    val m = (if (mp < 10) mp + 3 else mp - 9).toInt()
    val y = (yoe + era * 400 + if (m <= 2) 1 else 0).toInt()
    val h = (msOfDay / 3_600_000).toInt()
    val mi = (msOfDay / 60_000 % 60).toInt()
    val s = (msOfDay / 1_000 % 60).toInt()
    val milli = (msOfDay % 1_000).toInt()
    fun p(n: Int, w: Int) = n.toString().padStart(w, '0')
    return "${p(y, 4)}-${p(m, 2)}-${p(d, 2)}T${p(h, 2)}:${p(mi, 2)}:${p(s, 2)}.${p(milli, 3)}Z"
}

fun parseIsoUtc(iso: String): Long? {
    val m = Regex("""^(\d{4})-(\d{2})-(\d{2})T(\d{2}):(\d{2}):(\d{2})(?:\.(\d{1,3}))?Z$""").matchEntire(iso) ?: return null
    val g = m.groupValues
    val y = g[1].toInt()
    val mo = g[2].toInt()
    val d = g[3].toInt()
    if (mo !in 1..12 || d !in 1..31) return null
    val yy = if (mo <= 2) y - 1 else y
    val era = yy.floorDiv(400)
    val yoe = yy - era * 400
    val doy = (153 * (if (mo > 2) mo - 3 else mo + 9) + 2) / 5 + d - 1
    val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
    val days = era * 146_097L + doe - 719_468
    val frac = g[7].padEnd(3, '0').take(3).ifEmpty { "0" }.toInt()
    return days * 86_400_000L + g[4].toInt() * 3_600_000L + g[5].toInt() * 60_000L + g[6].toInt() * 1_000L + frac
}

/** Jumlah isi yang berarti dalam cadangan: playlist tersimpan + playlist saya + putaran riwayat. */
fun BackupSummary.contentCount(): Int = savedPlaylists + myPlaylists + plays

/**
 * Data di perangkat ini "terlalu sedikit" dibanding cadangan cloud: cloud berisi sesuatu dan isi perangkat kurang dari
 * separuhnya (termasuk perangkat kosong). Dipakai untuk memperingatkan sebelum cadangan cloud diganti (mis. login di HP baru).
 */
fun isMuchSmallerThanCloud(
    local: BackupSummary,
    cloud: BackupSummary,
): Boolean {
    val c = cloud.contentCount()
    return c > 0 && local.contentCount() * 2 < c
}
