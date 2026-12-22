package id.my.aurely.app.update

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import id.my.aurely.shared.update.latestReleaseApiUrl
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext

enum class DownloadStatus { Downloading, Paused, Ready, Failed }

class DownloadEvent(
    val status: DownloadStatus,
    val downloaded: Long,
    val total: Long,
)

enum class InstallResult { Launched, NoFile, NeedPermission, Failed }

class ApkUpdater(
    private val context: Context,
) {
    private val prefs get() = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val downloads get() = context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager

    private fun updateFile(): File = File(context.getExternalFilesDir(UPDATE_DIR), UPDATE_FILE)

    fun installedVersion(): String? =
        try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName?.takeIf { it.isNotBlank() }
        } catch (e: Exception) {
            null
        }

    @Suppress("DEPRECATION")
    fun installedVersionCode(): Long? =
        try {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
        } catch (e: Exception) {
            null
        }

    suspend fun fetchLatestReleaseJson(repo: String): String? =
        withContext(Dispatchers.IO) {
            var connection: HttpURLConnection? = null
            try {
                connection = URL(latestReleaseApiUrl(repo)).openConnection() as HttpURLConnection
                connection.connectTimeout = 10_000
                connection.readTimeout = 15_000
                connection.setRequestProperty("Accept", "application/vnd.github+json")
                connection.setRequestProperty("User-Agent", "Aurely-Android")
                if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                    null
                } else {
                    val bytes = connection.inputStream.use { it.readBytes() }
                    if (bytes.size > MAX_RELEASE_JSON_BYTES) null else bytes.toString(Charsets.UTF_8)
                }
            } catch (e: Exception) {
                null
            } finally {
                connection?.disconnect()
            }
        }

    suspend fun startDownload(
        url: String,
        version: String,
    ): Boolean =
        withContext(Dispatchers.IO) {
            if (!url.startsWith("https://")) return@withContext false
            if (!url.startsWith("https://github.com/${id.my.aurely.shared.update.UPDATE_REPO}/releases/download/")) return@withContext false
            val dm = downloads ?: return@withContext false
            val previous = prefs.getLong(PREF_ID, -1)
            if (previous >= 0) dm.remove(previous)
            val file = updateFile()
            if (file.exists() && !file.delete()) return@withContext false
            try {
                val request =
                    DownloadManager
                        .Request(Uri.parse(url))
                        .setTitle("Aurely" + if (version.isEmpty()) "" else " v$version")
                        .setDescription("Downloading update")
                        .setMimeType(APK_MIME)
                        .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                        .setDestinationInExternalFilesDir(context, UPDATE_DIR, UPDATE_FILE)
                prefs.edit().putLong(PREF_ID, dm.enqueue(request)).apply()
                true
            } catch (e: RuntimeException) {
                false
            }
        }

    suspend fun state(): Pair<Boolean, Boolean> =
        withContext(Dispatchers.IO) {
            val id = prefs.getLong(PREF_ID, -1)
            val status = if (id >= 0) queryStatus(id) else null
            val ready = status == DownloadManager.STATUS_SUCCESSFUL && updateFile().length() > 0
            val running =
                status == DownloadManager.STATUS_RUNNING ||
                    status == DownloadManager.STATUS_PENDING ||
                    status == DownloadManager.STATUS_PAUSED
            running to ready
        }

    private fun queryStatus(id: Long): Int? =
        downloads?.query(DownloadManager.Query().setFilterById(id))?.use { c ->
            if (c.moveToFirst()) c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)) else null
        }

    fun watch(): Flow<DownloadEvent> =
        flow {
            val id = prefs.getLong(PREF_ID, -1)
            val dm = downloads
            if (id < 0 || dm == null) return@flow
            while (true) {
                val event =
                    dm.query(DownloadManager.Query().setFilterById(id))?.use { c ->
                        if (!c.moveToFirst()) {
                            null
                        } else {
                            val status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                            val soFar = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                            val total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                            when (status) {
                                DownloadManager.STATUS_SUCCESSFUL -> DownloadEvent(DownloadStatus.Ready, soFar, total)
                                DownloadManager.STATUS_FAILED -> DownloadEvent(DownloadStatus.Failed, soFar, total)
                                DownloadManager.STATUS_PAUSED -> DownloadEvent(DownloadStatus.Paused, soFar, total)
                                else -> DownloadEvent(DownloadStatus.Downloading, soFar, total)
                            }
                        }
                    } ?: DownloadEvent(DownloadStatus.Failed, 0, 0)
                emit(event)
                if (event.status == DownloadStatus.Ready || event.status == DownloadStatus.Failed) return@flow
                delay(500)
            }
        }.flowOn(Dispatchers.IO)

    fun canInstall(): Boolean = Build.VERSION.SDK_INT < 26 || context.packageManager.canRequestPackageInstalls()

    fun install(): InstallResult {
        val file = updateFile()
        if (!file.exists() || file.length() == 0L) return InstallResult.NoFile
        if (!canInstall()) {
            val settings =
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + context.packageName))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                context.startActivity(settings)
            } catch (e: RuntimeException) {
            }
            return InstallResult.NeedPermission
        }
        return try {
            val uri = FileProvider.getUriForFile(context, context.packageName + ".updatefileprovider", file)
            val intent =
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, APK_MIME)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            InstallResult.Launched
        } catch (e: RuntimeException) {
            InstallResult.Failed
        }
    }

    suspend fun cleanupStale() {
        withContext(Dispatchers.IO) {
            try {
                val dm = downloads
                val id = prefs.getLong(PREF_ID, -1)
                if (id >= 0 && dm != null) {
                    val status = queryStatus(id)
                    if (status == DownloadManager.STATUS_RUNNING ||
                        status == DownloadManager.STATUS_PENDING ||
                        status == DownloadManager.STATUS_PAUSED
                    ) {
                        return@withContext
                    }
                }
                val file = updateFile()
                var stale = true
                if (file.exists() && file.length() > 0) {
                    val pm = context.packageManager
                    val apk = pm.getPackageArchiveInfo(file.absolutePath, 0)
                    val me = pm.getPackageInfo(context.packageName, 0)
                    if (apk != null && versionCodeOf(apk) > versionCodeOf(me)) stale = false
                }
                if (!stale) return@withContext
                if (id >= 0 && dm != null) dm.remove(id)
                prefs.edit().remove(PREF_ID).apply()
                file.parentFile?.listFiles()?.forEach { f ->
                    if (f.isFile && f.name.lowercase().endsWith(".apk")) f.delete()
                }
            } catch (e: Exception) {
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun versionCodeOf(info: PackageInfo): Long =
        if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()

    private companion object {
        const val PREFS = "aurely_update"
        const val PREF_ID = "download_id"
        const val UPDATE_DIR = "app-update"
        const val UPDATE_FILE = "aurely-update.apk"
        const val APK_MIME = "application/vnd.android.package-archive"
        const val MAX_RELEASE_JSON_BYTES = 1_000_000
    }
}
