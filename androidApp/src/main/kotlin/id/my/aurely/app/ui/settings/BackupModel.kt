package id.my.aurely.app.ui.settings

import id.my.aurely.shared.core.result.AppResult
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.data.storage.BACKUP_THEME_KEYS
import id.my.aurely.shared.data.storage.BackupSummary
import id.my.aurely.shared.data.storage.LegacyImportOutcome
import id.my.aurely.shared.data.storage.isBackupOverwriteKey
import id.my.aurely.shared.data.storage.isMuchSmallerThanCloud
import id.my.aurely.shared.data.storage.parseBackupFile
import id.my.aurely.shared.data.storage.summarizeBackup
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

sealed interface BackupMessage {
    data class Exported(val name: String) : BackupMessage

    data object ExportFailed : BackupMessage

    data class Restored(
        val saved: Int,
        val mine: Int,
        val plays: Int,
        val duplicates: Int = 0,
        val settingsRestored: Boolean = false,
    ) : BackupMessage

    data class NotABackup(val detail: String = "") : BackupMessage

    data object ReadFailed : BackupMessage

    data class CloudUploaded(val kb: Int) : BackupMessage

    data object CloudNeedLogin : BackupMessage

    data object CloudNone : BackupMessage

    data object CloudTooLarge : BackupMessage

    data class CloudFailed(val detail: String) : BackupMessage
}

data class CloudSmallDataWarning(val local: BackupSummary, val cloud: BackupSummary)

sealed interface CloudUploadResult {
    data class Ok(val sizeBytes: Int) : CloudUploadResult

    data object NeedLogin : CloudUploadResult

    data object TooLarge : CloudUploadResult

    data class Failed(val detail: String) : CloudUploadResult
}

sealed interface CloudDownloadResult {
    data class Ok(val text: String, val createdAtMs: Long?) : CloudDownloadResult

    data object None : CloudDownloadResult

    data object NeedLogin : CloudDownloadResult

    data class Failed(val detail: String) : CloudDownloadResult
}

interface CloudBackupGateway {
    val configured: Boolean

    suspend fun upload(backupText: String): CloudUploadResult

    suspend fun download(previous: Boolean = false): CloudDownloadResult

    suspend fun info(): CloudBackupInfo? = null
}

data class CloudBackupInfo(val latestAtMs: Long?, val previousAtMs: Long?)

enum class AutoBackupMode { Off, Daily, Weekly }

data class AutoBackupStatus(
    val mode: AutoBackupMode,
    val lastOkMs: Long?,
    val lastSkippedSmall: Boolean,
)

interface AutoBackupControl {
    val status: StateFlow<AutoBackupStatus>

    fun setMode(mode: AutoBackupMode)

    fun recordUploaded(backupText: String)
}

class BackupModel(
    private val scope: CoroutineScope,
    private val build: suspend () -> AppResult<String>,
    private val restoreText: suspend (String) -> AppResult<LegacyImportOutcome>,
    private val cloud: CloudBackupGateway? = null,
    val loggedIn: StateFlow<Boolean> = MutableStateFlow(false),
    val auto: AutoBackupControl? = null,
) {
    val cloudAvailable: Boolean get() = cloud?.configured == true

    private val infoState = MutableStateFlow<CloudBackupInfo?>(null)

    val cloudInfo: StateFlow<CloudBackupInfo?> = infoState

    fun refreshCloudInfo() {
        val gateway = cloud ?: return
        if (!loggedIn.value) {
            infoState.value = null
            return
        }
        scope.launch { infoState.value = gateway.info() }
    }

    private val warningState = MutableStateFlow<CloudSmallDataWarning?>(null)

    val smallDataWarning: StateFlow<CloudSmallDataWarning?> = warningState

    fun dismissWarning() {
        warningState.value = null
    }

    fun restoreInsteadOfReplace() {
        warningState.value = null
        cloudRestore()
    }

    fun replaceAnyway() {
        warningState.value = null
        cloudUpload(skipCheck = true)
    }

    private val busyState = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = busyState
    private val messageState = MutableStateFlow<BackupMessage?>(null)
    val message: StateFlow<BackupMessage?> = messageState
    private var pending: String? = null

    fun dismissMessage() {
        messageState.value = null
    }

    fun prepareExport(onReady: () -> Unit) {
        if (busyState.value) return
        busyState.value = true
        messageState.value = null
        scope.launch {
            when (val built = build()) {
                is Outcome.Ok -> {
                    pending = built.value
                    busyState.value = false
                    onReady()
                }
                is Outcome.Err -> {
                    busyState.value = false
                    messageState.value = BackupMessage.ExportFailed
                }
            }
        }
    }

    fun cancelExport() {
        pending = null
    }

    fun finishExport(
        name: String,
        write: suspend (String) -> Boolean,
    ) {
        val text = pending ?: return
        pending = null
        busyState.value = true
        scope.launch {
            val ok = write(text)
            busyState.value = false
            messageState.value = if (ok) BackupMessage.Exported(name) else BackupMessage.ExportFailed
        }
    }

    fun cloudUpload(skipCheck: Boolean = false) {
        val gateway = cloud ?: return
        if (busyState.value) return
        if (!loggedIn.value) {
            messageState.value = BackupMessage.CloudNeedLogin
            return
        }
        busyState.value = true
        messageState.value = null
        scope.launch {
            val text =
                when (val built = build()) {
                    is Outcome.Ok -> built.value
                    is Outcome.Err -> {
                        busyState.value = false
                        messageState.value = BackupMessage.ExportFailed
                        return@launch
                    }
                }
            if (!skipCheck) {
                when (val remote = gateway.download()) {
                    is CloudDownloadResult.Ok -> {
                        val local = (parseBackupFile(text) as? Outcome.Ok)?.value?.let(::summarizeBackup)
                        val cloudSummary = (parseBackupFile(remote.text) as? Outcome.Ok)?.value?.let(::summarizeBackup)
                        if (local != null && cloudSummary != null && isMuchSmallerThanCloud(local, cloudSummary)) {
                            busyState.value = false
                            warningState.value = CloudSmallDataWarning(local, cloudSummary)
                            return@launch
                        }
                    }
                    CloudDownloadResult.None -> Unit
                    CloudDownloadResult.NeedLogin -> {
                        busyState.value = false
                        messageState.value = BackupMessage.CloudNeedLogin
                        return@launch
                    }
                    is CloudDownloadResult.Failed -> {
                        busyState.value = false
                        messageState.value = BackupMessage.CloudFailed(remote.detail)
                        return@launch
                    }
                }
            }
            val result = gateway.upload(text)
            busyState.value = false
            when (result) {
                is CloudUploadResult.Ok -> {
                    auto?.recordUploaded(text)
                    messageState.value = BackupMessage.CloudUploaded((result.sizeBytes + 1023) / 1024)
                    refreshCloudInfo()
                }
                CloudUploadResult.NeedLogin -> messageState.value = BackupMessage.CloudNeedLogin
                CloudUploadResult.TooLarge -> messageState.value = BackupMessage.CloudTooLarge
                is CloudUploadResult.Failed -> messageState.value = BackupMessage.CloudFailed(result.detail)
            }
        }
    }

    fun cloudRestore() = cloudRestoreSlot(previous = false)

    fun cloudRestorePrevious() = cloudRestoreSlot(previous = true)

    private fun cloudRestoreSlot(previous: Boolean) {
        val gateway = cloud ?: return
        if (busyState.value) return
        if (!loggedIn.value) {
            messageState.value = BackupMessage.CloudNeedLogin
            return
        }
        busyState.value = true
        messageState.value = null
        scope.launch {
            when (val r = gateway.download(previous)) {
                is CloudDownloadResult.Ok -> {
                    busyState.value = false
                    restore(r.text)
                }
                CloudDownloadResult.None -> {
                    busyState.value = false
                    messageState.value = BackupMessage.CloudNone
                }
                CloudDownloadResult.NeedLogin -> {
                    busyState.value = false
                    messageState.value = BackupMessage.CloudNeedLogin
                }
                is CloudDownloadResult.Failed -> {
                    busyState.value = false
                    messageState.value = BackupMessage.CloudFailed(r.detail)
                }
            }
        }
    }

    fun restore(text: String?) {
        if (busyState.value) return
        if (text == null) {
            messageState.value = BackupMessage.ReadFailed
            return
        }
        busyState.value = true
        messageState.value = null
        scope.launch {
            val result = restoreText(text)
            busyState.value = false
            val settingsRestored =
                (parseBackupFile(text) as? Outcome.Ok)?.value?.items?.keys
                    ?.any { isBackupOverwriteKey(it) || it in BACKUP_THEME_KEYS } == true
            messageState.value =
                when (result) {
                    is Outcome.Err -> BackupMessage.NotABackup(errorDetail(result.error))
                    is Outcome.Ok ->
                        when (val o = result.value) {
                            is LegacyImportOutcome.Merged ->
                                BackupMessage.Restored(
                                    o.counts.addedSavedPlaylists,
                                    o.counts.addedUserPlaylists,
                                    o.counts.addedPlayLog,
                                    o.counts.skippedDuplicates,
                                    settingsRestored,
                                )
                            is LegacyImportOutcome.Imported ->
                                BackupMessage.Restored(o.counts.savedPlaylists, o.counts.userPlaylists, o.counts.playLog, settingsRestored = settingsRestored)
                            else -> BackupMessage.Restored(0, 0, 0)
                        }
                }
        }
    }
}

private fun errorDetail(error: id.my.aurely.shared.core.error.MvError): String =
    when (error) {
        is id.my.aurely.shared.core.error.MvError.BadResponse -> error.detail
        else -> error.toString()
    }.take(120)
