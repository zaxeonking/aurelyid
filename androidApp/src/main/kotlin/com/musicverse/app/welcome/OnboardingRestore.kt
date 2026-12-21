package com.musicverse.app.welcome

import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.Dispatchers
import java.io.File
import com.musicverse.app.MusicVerseApp
import com.musicverse.app.ui.settings.CloudDownloadResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.data.storage.BackupSummary
import com.musicverse.shared.data.storage.parseBackupFile
import com.musicverse.shared.data.storage.summarizeBackup
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

internal sealed interface RestoreState {
    data object Idle : RestoreState

    data object Running : RestoreState

    data class Done(
        val summary: BackupSummary?,
    ) : RestoreState

    data object Failed : RestoreState
}

private const val PENDING_KEY = "musicverse:onboarding:pending-restore"
private const val CLOUD = "cloud"
private const val FILE = "file"

/**
 * Pemulihan cadangan cloud dari onboarding. Berjalan di scope aplikasi supaya tidak terpotong bila layar dibuat ulang.
 * Memakai jalur pulihkan yang ada (GABUNG, tanpa duplikat), jadi aman diulang bila proses mati di tengah jalan.
 */
class OnboardingRestore(
    private val app: MusicVerseApp,
    private val scope: CoroutineScope,
) {
    private val mutable = MutableStateFlow<RestoreState>(RestoreState.Idle)
    internal val state: StateFlow<RestoreState> = mutable

    private val pendingFile get() = File(app.filesDir, "onboarding_restore.json")

    /** Hanya mencatat pilihan; datanya baru dimuat di layar "Menyiapkan". */
    suspend fun queueCloud() {
        app.keyValueStore.set(PENDING_KEY, CLOUD)
        mutable.value = RestoreState.Idle
    }

    suspend fun queueFile(text: String) {
        withContext(Dispatchers.IO) { pendingFile.writeText(text) }
        app.keyValueStore.set(PENDING_KEY, FILE)
        mutable.value = RestoreState.Idle
    }

    suspend fun hasPending(): Boolean = app.keyValueStore.get(PENDING_KEY) != null

    suspend fun clear() {
        app.keyValueStore.remove(PENDING_KEY)
        withContext(Dispatchers.IO) { pendingFile.delete() }
    }

    /** Menjalankan pilihan yang tertunda (bila ada) dan menunggu sampai selesai. */
    suspend fun runPending() {
        if (!hasPending()) return
        start()
        state.first { it != RestoreState.Running }
    }

    fun start() {
        if (mutable.value == RestoreState.Running) return
        mutable.value = RestoreState.Running
        scope.launch {
            mutable.value =
                try {
                    restore()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    app.logger.warn("Onboarding restore failed")
                    RestoreState.Failed
                }
        }
    }

    private suspend fun restore(): RestoreState {
        val text =
            if (app.keyValueStore.get(PENDING_KEY) == FILE) {
                withContext(Dispatchers.IO) { pendingFile.readText() }
            } else {
                // Akun tanpa cadangan bukan kegagalan: tidak ada yang perlu dimuat.
                val info = app.cloudBackupGateway.info() ?: return RestoreState.Failed
                if (info.latestAtMs == null) {
                    clear()
                    return RestoreState.Done(null)
                }
                (app.cloudBackupGateway.download() as? CloudDownloadResult.Ok)?.text ?: return RestoreState.Failed
            }
        val result = app.restoreBackup(text)
        // Cadangan bisa membawa penanda "sambutan sudah dilewati"; onboarding di HP ini masih berjalan.
        app.keyValueStore.remove(WELCOME_DONE_KEY)
        if (result !is Outcome.Ok) return RestoreState.Failed
        val export = (parseBackupFile(text) as? Outcome.Ok)?.value
        clear()
        return RestoreState.Done(export?.let(::summarizeBackup))
    }
}
