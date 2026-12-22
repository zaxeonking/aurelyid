package id.my.aurely.app.ui.settings

import id.my.aurely.app.update.ApkUpdater
import id.my.aurely.app.update.DownloadStatus
import id.my.aurely.app.update.InstallResult
import id.my.aurely.shared.update.ReleaseInfo
import id.my.aurely.shared.update.UPDATE_REPO
import id.my.aurely.shared.update.UpdatePolling
import id.my.aurely.shared.update.canInstallOver
import id.my.aurely.shared.update.compareVersions
import id.my.aurely.shared.update.parseLatestRelease
import id.my.aurely.shared.update.updateProgress
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class UpdatePhase { Idle, Checking, UpToDate, Available, Error, Downloading, Ready, Failed, NeedPermission }

data class UpdateUiState(
    val installed: String? = null,
    val phase: UpdatePhase = UpdatePhase.Idle,
    val release: ReleaseInfo? = null,
    val progress: Float? = null,
    val dismissedVersion: String? = null,
) {
    val bannerVisible: Boolean
        get() =
            release != null && release.version != dismissedVersion &&
                phase in setOf(UpdatePhase.Available, UpdatePhase.Downloading, UpdatePhase.Ready, UpdatePhase.Failed, UpdatePhase.NeedPermission)
}

class UpdateModel(
    private val scope: CoroutineScope,
    private val updater: ApkUpdater,
    private val repo: String = UPDATE_REPO,
    private val nowMs: () -> Long = { System.currentTimeMillis() },
) {
    private val stateFlow = MutableStateFlow(UpdateUiState(installed = updater.installedVersion()))
    val state: StateFlow<UpdateUiState> = stateFlow
    private var checking = false
    private var autoInstallTried = false
    private var watchJob: Job? = null
    private var permissionJob: Job? = null
    private var pollJob: Job? = null
    private var lastCheckMs = 0L
    private var firstForeground = true

    fun start() {
        scope.launch { updater.cleanupStale() }
    }

    fun check() {
        if (checking) return
        checking = true
        lastCheckMs = nowMs()
        stateFlow.update { it.copy(phase = UpdatePhase.Checking) }
        scope.launch {
            try {
                val current = updater.installedVersion()
                val latest = updater.fetchLatestReleaseJson(repo)?.let { parseLatestRelease(it, repo) }
                if (current != null) stateFlow.update { it.copy(installed = current) }
                val diff = if (current != null && latest != null) compareVersions(latest.version, current) else null
                if (latest == null || diff == null) {
                    stateFlow.update { it.copy(phase = UpdatePhase.Error) }
                } else if (diff <= 0 || !canInstallOver(updater.installedVersionCode(), latest.version)) {
                    stateFlow.update { it.copy(phase = UpdatePhase.UpToDate) }
                } else {
                    applyAvailable(latest)
                }
            } finally {
                checking = false
            }
        }
    }

    private suspend fun applyAvailable(latest: ReleaseInfo) {
        stateFlow.update { it.copy(release = latest, phase = UpdatePhase.Available) }
        val (downloading, ready) = updater.state()
        if (downloading) {
            autoInstallTried = true
            stateFlow.update { it.copy(phase = UpdatePhase.Downloading, progress = null) }
            watch()
        } else if (ready) {
            stateFlow.update { it.copy(phase = UpdatePhase.Ready) }
        }
    }

    private fun checkQuietly(gapMs: Long) {
        val phase = stateFlow.value.phase
        val busy = checking || phase == UpdatePhase.Checking || phase == UpdatePhase.Downloading || phase == UpdatePhase.NeedPermission
        if (repo.isBlank() || !UpdatePolling.shouldCheck(nowMs(), lastCheckMs, gapMs, busy)) return
        checking = true
        lastCheckMs = nowMs()
        scope.launch {
            try {
                val current = updater.installedVersion() ?: return@launch
                val latest = updater.fetchLatestReleaseJson(repo)?.let { parseLatestRelease(it, repo) } ?: return@launch
                stateFlow.update { it.copy(installed = current) }
                val diff = compareVersions(latest.version, current) ?: return@launch
                if (diff <= 0 || !canInstallOver(updater.installedVersionCode(), latest.version)) return@launch
                val now = stateFlow.value
                if (now.release?.version == latest.version && now.phase != UpdatePhase.Available && now.phase != UpdatePhase.Idle &&
                    now.phase != UpdatePhase.UpToDate && now.phase != UpdatePhase.Error
                ) {
                    return@launch
                }
                applyAvailable(latest)
            } finally {
                checking = false
            }
        }
    }

    fun onForeground() {
        pollJob?.cancel()
        val first = firstForeground
        firstForeground = false
        pollJob =
            scope.launch {
                if (first) {
                    delay(UpdatePolling.FIRST_CHECK_MS)
                    checkQuietly(UpdatePolling.MIN_GAP_MS)
                } else {
                    checkQuietly(UpdatePolling.RESUME_GAP_MS)
                }
                while (true) {
                    delay(UpdatePolling.POLL_MS)
                    checkQuietly(UpdatePolling.MIN_GAP_MS)
                }
            }
    }

    fun onBackground() {
        pollJob?.cancel()
        pollJob = null
    }

    fun dismiss() {
        val version = stateFlow.value.release?.version ?: return
        stateFlow.update { it.copy(dismissedVersion = version) }
    }

    fun startDownload(openPage: (String) -> Unit) {
        val release = stateFlow.value.release ?: return
        val apk = release.apkUrl
        if (apk == null) {
            openPage(release.pageUrl)
            return
        }
        autoInstallTried = false
        stateFlow.update { it.copy(phase = UpdatePhase.Downloading, progress = null) }
        scope.launch {
            if (updater.startDownload(apk, release.version)) {
                watch()
            } else {
                stateFlow.update { it.copy(phase = UpdatePhase.Failed) }
            }
        }
    }

    fun install() {
        when (updater.install()) {
            InstallResult.Launched -> stateFlow.update { it.copy(phase = UpdatePhase.Ready) }
            InstallResult.NeedPermission -> {
                stateFlow.update { it.copy(phase = UpdatePhase.NeedPermission) }
                waitForPermission()
            }
            InstallResult.NoFile, InstallResult.Failed -> stateFlow.update { it.copy(phase = UpdatePhase.Failed) }
        }
    }

    private fun watch() {
        watchJob?.cancel()
        watchJob =
            scope.launch {
                updater.watch().collect { event ->
                    when (event.status) {
                        DownloadStatus.Ready -> {
                            stateFlow.update { it.copy(progress = 1f, phase = UpdatePhase.Ready) }
                            if (!autoInstallTried) {
                                autoInstallTried = true
                                install()
                            }
                        }
                        DownloadStatus.Failed -> stateFlow.update { it.copy(phase = UpdatePhase.Failed) }
                        DownloadStatus.Downloading, DownloadStatus.Paused ->
                            stateFlow.update {
                                it.copy(phase = UpdatePhase.Downloading, progress = updateProgress(event.downloaded, event.total))
                            }
                    }
                }
            }
    }

    private fun waitForPermission() {
        permissionJob?.cancel()
        permissionJob =
            scope.launch {
                while (stateFlow.value.phase == UpdatePhase.NeedPermission) {
                    delay(1000)
                    if (updater.canInstall()) stateFlow.update { it.copy(phase = UpdatePhase.Ready) }
                }
            }
    }
}
