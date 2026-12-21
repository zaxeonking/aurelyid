package com.musicverse.shared.update

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Repo rilis APK (GitHub Releases), sama dengan `src/config/apk.ts` legacy dan `LEGAL_CONTACT_URL`. PERIKSA: bila aplikasi
 * native memakai garis versi atau repo rilis yang berbeda dari legacy, ubah di sini; `releases/latest` yang salah akan
 * menawarkan APK yang keliru atau tidak pernah menawarkan pembaruan.
 */
const val UPDATE_REPO: String = "zaxeonking/musicverse"

/** Padanan `ReleaseInfo` legacy. */
data class ReleaseInfo(
    /** Tanpa awalan "v", mis. "0.5.55". */
    val version: String,
    /** Catatan rilis (isi release GitHub), bisa kosong. */
    val notes: String,
    /** Halaman release di GitHub. */
    val pageUrl: String,
    /** Link berkas .apk di release; null bila release tidak melampirkan APK (atau bukan https). */
    val apkUrl: String?,
)

fun latestReleaseApiUrl(repo: String): String = "https://api.github.com/repos/$repo/releases/latest"

private val VERSION_PATTERN = Regex("^v?(\\d+(?:\\.\\d+){0,3})", RegexOption.IGNORE_CASE)

private fun parseVersion(raw: String): List<Long>? {
    val match = VERSION_PATTERN.find(raw.trim()) ?: return null
    return match.groupValues[1].split('.').map { it.toLongOrNull() ?: return null }
}

/** Padanan `compareVersions` legacy: positif bila [a] lebih baru dari [b]; null bila salah satunya bukan versi angka. */
fun compareVersions(
    a: String,
    b: String,
): Int? {
    val pa = parseVersion(a) ?: return null
    val pb = parseVersion(b) ?: return null
    for (i in 0 until maxOf(pa.size, pb.size)) {
        val diff = (pa.getOrElse(i) { 0L }).compareTo(pb.getOrElse(i) { 0L })
        if (diff != 0) return diff
    }
    return 0
}

/**
 * versionCode yang dihitung CI dari nama versi: `((maj*100+min)*100+pat)*100+rev` (sama dengan `apk.yml`; 0.5.54.7 = 505407).
 * null bila bukan versi angka.
 */
fun versionCodeFor(version: String): Long? {
    val p = parseVersion(version) ?: return null
    fun part(i: Int) = p.getOrElse(i) { 0L }
    return ((part(0) * 100 + part(1)) * 100 + part(2)) * 100 + part(3)
}

/**
 * Android menolak memasang APK yang versionCode-nya TIDAK lebih tinggi dari yang terpasang. Setelah build rollback
 * (nama lama, kode dinaikkan; lihat `apk.yml`), rilis bernama lebih baru bisa punya kode lebih rendah: jangan ditawarkan,
 * karena pemasangannya pasti gagal. true bila kode terpasang atau kode rilis tak diketahui (jangan menyembunyikan pembaruan).
 */
fun canInstallOver(
    installedCode: Long?,
    latestVersion: String,
): Boolean {
    if (installedCode == null) return true
    val code = versionCodeFor(latestVersion) ?: return true
    return code > installedCode
}

private fun stringField(
    obj: JsonObject,
    key: String,
): String? {
    val p = obj[key] as? JsonPrimitive ?: return null
    return if (p.isString) p.content else null
}

/**
 * Padanan `fetchLatestRelease` legacy (bagian membaca JSON): `tag_name` wajib string berversi angka; APK = aset PERTAMA yang
 * namanya berakhiran `.apk` dan punya `browser_download_url` string; tautannya dipakai hanya bila diawali `https://`.
 */
fun parseLatestRelease(
    json: String,
    repo: String = UPDATE_REPO,
): ReleaseInfo? {
    val parsed =
        try {
            Json.parseToJsonElement(json)
        } catch (e: Exception) {
            null
        }
    val root = parsed as? JsonObject ?: return null
    val tag = stringField(root, "tag_name") ?: return null
    if (parseVersion(tag) == null) return null
    val assets = root["assets"] as? JsonArray
    val apk =
        assets?.firstNotNullOfOrNull { item ->
            val asset = item as? JsonObject ?: return@firstNotNullOfOrNull null
            val name = stringField(asset, "name")
            val url = stringField(asset, "browser_download_url")
            if (name != null && name.lowercase().endsWith(".apk") && url != null) url else null
        }
    return ReleaseInfo(
        version = tag.replace(Regex("^v", RegexOption.IGNORE_CASE), ""),
        notes = stringField(root, "body")?.trim() ?: "",
        pageUrl = stringField(root, "html_url") ?: "https://github.com/$repo/releases/latest",
        apkUrl = apk?.takeIf { it.startsWith("https://") },
    )
}

/** Progres 0..1; null bila ukuran total belum diketahui (legacy: `total > 0 ? min(1, downloaded/total) : null`). */
fun updateProgress(
    downloaded: Long,
    total: Long,
): Float? = if (total > 0) minOf(1f, downloaded.toFloat() / total.toFloat()) else null
