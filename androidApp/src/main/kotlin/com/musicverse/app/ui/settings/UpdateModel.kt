package com.musicverse.app.ui.settings

import com.musicverse.app.update.ApkUpdater
import com.musicverse.app.update.DownloadStatus
import com.musicverse.app.update.InstallResult
import com.musicverse.shared.update.ReleaseInfo
import com.musicverse.shared.update.UPDATE_REPO
import com.musicverse.shared.update.UpdatePolling
import com.musicverse.shared.update.canInstallOver
import com.musicverse.shared.update.compareVersions
import com.musicverse.shared.update.parseLatestRelease
import com.musicverse.shared.update.updateProgress
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Padanan `Phase` di `UpdateSettingsPage.tsx` legacy. */
enum class UpdatePhase { Idle, Checking, UpToDate, Available, Error, Downloading, Ready, Failed, NeedPermission }

data class UpdateUiState(
    val installed: String? = null,
    val phase: UpdatePhase = UpdatePhase.Idle,
    val release: ReleaseInfo? = null,
    /** 0..1, null bila ukuran total belum diketahui. */
    val progress: Float? = null,
    /**
     * Versi yang ditutup pengguna dari banner SELAMA proses aplikasi ini hidup. Sengaja tidak disimpan: aplikasi dibuka
     * lagi = pengingat muncul lagi (legacy `dismissed`).
     */
    val dismissedVersion: String? = null,
) {
    /** Banner tampil: ada rilis lebih baru, belum ditutup, dan sedang di salah satu tahap yang punya tindakan. */
    val bannerVisible: Boolean
        get() =
            release != null && release.version != dismissedVersion &&
                phase in setOf(UpdatePhase.Available, UpdatePhase.Downloading, UpdatePhase.Ready, UpdatePhase.Failed, UpdatePhase.NeedPermission)
}

/**
 * Pengaturan > Pembaruan (legacy `UpdateSettingsPage` + `appUpdate.ts`): cek manual versi APK terbaru di GitHub Releases,
 * unduh, lalu pasang. Selain cek manual ada cek otomatis senyap ([onForeground]: 4 dtk setelah dibuka, lalu tiap 5 menit
 * selama aplikasi terlihat dan saat kembali dari aplikasi lain) yang hanya memunculkan banner bila ada versi lebih baru;
 * cek senyap tidak pernah mengubah layar Pembaruan menjadi "memeriksa"/"galat" (legacy `useAppUpdate`).
 * Pembaruan tampilan OTA legacy (Capgo) tidak berlaku di aplikasi native. Mutasi dipanggil dari thread UI.
 */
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

    /** Dipanggil sekali saat aplikasi mulai: bersihkan berkas pembaruan sisa. */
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

    /** Ada versi lebih baru: simpan rilisnya, lalu sesuaikan dengan unduhan yang mungkin sudah berjalan/selesai. */
    private suspend fun applyAvailable(latest: ReleaseInfo) {
        stateFlow.update { it.copy(release = latest, phase = UpdatePhase.Available) }
        val (downloading, ready) = updater.state()
        if (downloading) {
            autoInstallTried = true // jangan melempar installer sendiri saat pengguna kembali
            stateFlow.update { it.copy(phase = UpdatePhase.Downloading, progress = null) }
            watch()
        } else if (ready) {
            stateFlow.update { it.copy(phase = UpdatePhase.Ready) }
        }
    }

    /**
     * Cek senyap untuk banner: tidak mengubah layar saat memeriksa, saat galat, atau saat sudah terbaru. Dilewati bila
     * pengguna sedang di tengah proses (memeriksa, mengunduh, menunggu izin) atau belum lewat [gapMs].
     */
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
                // Rilis sama dan pengguna sedang di Siap/Gagal: jangan menimpa tahap itu.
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

    /** Aplikasi terlihat: mulai cek berkala. Panggil [onBackground] saat tidak terlihat. */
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

    /** "X" di banner: sembunyikan sampai aplikasi dibuka lagi atau ada versi yang lebih baru. */
    fun dismiss() {
        val version = stateFlow.value.release?.version ?: return
        stateFlow.update { it.copy(dismissedVersion = version) }
    }

    /** "Perbarui" / "Coba lagi". Rilis tanpa APK: buka halaman rilis lewat [openPage]. */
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

    /** "Pasang": buka installer; tanpa izin, buka layar izinnya dan tunggu sampai izin diberikan. */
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
                                install() // legacy: installer terbuka sendiri begitu unduhan selesai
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

    /** Kembali dari layar izin "pasang aplikasi": tombol Pasang aktif lagi begitu izin benar-benar diberikan. */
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
