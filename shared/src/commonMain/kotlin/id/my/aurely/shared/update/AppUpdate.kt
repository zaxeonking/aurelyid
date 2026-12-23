package id.my.aurely.shared.update

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

const val UPDATE_REPO: String = "zaxeonking/aurelyid"

data class ReleaseInfo(
    val version: String,
    val notes: String,
    val pageUrl: String,
    val apkUrl: String?,
)

fun latestReleaseApiUrl(repo: String): String = "https://api.github.com/repos/$repo/releases/latest"

private val VERSION_PATTERN = Regex("^v?(\\d+(?:\\.\\d+){0,3})", RegexOption.IGNORE_CASE)

private fun parseVersion(raw: String): List<Long>? {
    val match = VERSION_PATTERN.find(raw.trim()) ?: return null
    return match.groupValues[1].split('.').map { it.toLongOrNull() ?: return null }
}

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

fun versionCodeFor(version: String): Long? {
    val p = parseVersion(version) ?: return null
    fun part(i: Int) = p.getOrElse(i) { 0L }
    return ((part(0) * 100 + part(1)) * 100 + part(2)) * 100 + part(3)
}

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

fun updateProgress(
    downloaded: Long,
    total: Long,
): Float? = if (total > 0) minOf(1f, downloaded.toFloat() / total.toFloat()) else null
