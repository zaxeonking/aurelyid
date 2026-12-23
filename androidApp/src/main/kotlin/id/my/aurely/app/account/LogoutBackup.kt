package id.my.aurely.app.account

import id.my.aurely.app.AurelyApp
import id.my.aurely.app.R
import id.my.aurely.app.ui.settings.CloudDownloadResult
import id.my.aurely.app.ui.settings.CloudUploadResult
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.data.storage.BackupOnly
import id.my.aurely.shared.data.storage.BackupRelation
import id.my.aurely.shared.data.storage.compareBackups
import id.my.aurely.shared.data.storage.parseBackupFile
import kotlinx.coroutines.withTimeoutOrNull

private const val TIMEOUT_MS = 60_000L

private suspend fun AurelyApp.synced(): Boolean = withTimeoutOrNull(TIMEOUT_MS) { accountCloudSync.syncOnce() } is Outcome.Ok

private suspend fun AurelyApp.localBackup(): String? = (backupExporter.build() as? Outcome.Ok)?.value

/** null = aman keluar; selain itu pesan untuk ditanyakan ke pengguna. */
suspend fun AurelyApp.logoutWarning(): String? {
    val unchecked = getString(R.string.logout_check_failed)
    if (!synced()) return unchecked
    if (!cloudBackupGateway.configured) return null
    val text = localBackup() ?: return unchecked
    val local = (parseBackupFile(text) as? Outcome.Ok)?.value ?: return unchecked
    return when (val remote = cloudBackupGateway.download()) {
        CloudDownloadResult.None -> getString(R.string.logout_no_backup)
        is CloudDownloadResult.Ok -> {
            val cloud = (parseBackupFile(remote.text) as? Outcome.Ok)?.value ?: return unchecked
            val cmp = compareBackups(local, cloud)
            if (cmp.relation == BackupRelation.Same || cmp.relation == BackupRelation.CloudHasMore) {
                null
            } else {
                getString(R.string.logout_differs, describe(cmp.localOnly))
            }
        }
        else -> unchecked
    }
}

/** Sinkron lalu unggah cadangan. Isi cadangan lama digabung dulu supaya tidak tertimpa. */
suspend fun AurelyApp.backupBeforeLogout(): Boolean {
    if (!synced()) return false
    if (!cloudBackupGateway.configured) return true
    when (val remote = cloudBackupGateway.download()) {
        CloudDownloadResult.None -> Unit
        is CloudDownloadResult.Ok -> if (restoreBackup(remote.text) !is Outcome.Ok) return false
        else -> return false
    }
    val text = localBackup() ?: return false
    if (cloudBackupGateway.upload(text) !is CloudUploadResult.Ok) return false
    autoBackup.recordUploaded(text)
    return true
}

private fun AurelyApp.describe(o: BackupOnly): String {
    val parts = ArrayList<String>()
    if (o.playlists > 0) parts += getString(R.string.login_sync_part_playlists, o.playlists)
    if (o.tracks > 0) parts += getString(R.string.login_sync_part_tracks, o.tracks)
    if (o.saved > 0) parts += getString(R.string.login_sync_part_saved, o.saved)
    if (o.plays > 0) parts += getString(R.string.login_sync_part_plays, o.plays)
    if (parts.isEmpty()) parts += getString(R.string.login_sync_part_settings)
    return parts.joinToString(", ")
}
