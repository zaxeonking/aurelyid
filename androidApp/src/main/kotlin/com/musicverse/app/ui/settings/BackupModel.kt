package com.musicverse.app.ui.settings

import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.data.storage.BACKUP_THEME_KEYS
import com.musicverse.shared.data.storage.BackupSummary
import com.musicverse.shared.data.storage.LegacyImportOutcome
import com.musicverse.shared.data.storage.isBackupOverwriteKey
import com.musicverse.shared.data.storage.isMuchSmallerThanCloud
import com.musicverse.shared.data.storage.parseBackupFile
import com.musicverse.shared.data.storage.summarizeBackup
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Pesan hasil di layar Cadangan. Teksnya dipetakan di layar (string resource). */
sealed interface BackupMessage {
    data class Exported(val name: String) : BackupMessage

    data object ExportFailed : BackupMessage

    /** Jumlah YANG DITAMBAHKAN (pulihkan = gabung, bukan ganti; keputusan D10-5). */
    data class Restored(
        val saved: Int,
        val mine: Int,
        val plays: Int,
        val duplicates: Int = 0,
        /** Cadangan membawa tema/pengaturan yang kini diterapkan (tema langsung; sisanya saat aplikasi dibuka lagi). */
        val settingsRestored: Boolean = false,
    ) : BackupMessage

    /** [detail] = penyebab sebenarnya (kode galat), ditampilkan kecil di belakang pesan supaya mudah dilaporkan. */
    data class NotABackup(val detail: String = "") : BackupMessage

    data object ReadFailed : BackupMessage

    /** Cadangan cloud: berhasil diunggah ([kb] = ukuran terkirim). */
    data class CloudUploaded(val kb: Int) : BackupMessage

    data object CloudNeedLogin : BackupMessage

    /** Belum ada cadangan di cloud untuk akun ini. */
    data object CloudNone : BackupMessage

    data object CloudTooLarge : BackupMessage

    data class CloudFailed(val detail: String) : BackupMessage
}

/** Peringatan sebelum mengganti cadangan cloud: isi perangkat jauh lebih sedikit daripada isi cloud. */
data class CloudSmallDataWarning(val local: BackupSummary, val cloud: BackupSummary)

/** Hasil unggah ke R2. */
sealed interface CloudUploadResult {
    data class Ok(val sizeBytes: Int) : CloudUploadResult

    data object NeedLogin : CloudUploadResult

    data object TooLarge : CloudUploadResult

    data class Failed(val detail: String) : CloudUploadResult
}

sealed interface CloudDownloadResult {
    /** [text] = teks berkas cadangan (siap untuk jalur pulihkan/gabung). */
    data class Ok(val text: String, val createdAtMs: Long?) : CloudDownloadResult

    data object None : CloudDownloadResult

    data object NeedLogin : CloudDownloadResult

    data class Failed(val detail: String) : CloudDownloadResult
}

/** Jembatan ke Worker R2 (diisi `FirebaseCloudBackupGateway`). `configured` false = Worker belum dipasang, tombol cloud disembunyikan. */
interface CloudBackupGateway {
    val configured: Boolean

    /** Mengganti cadangan cloud akun yang sedang masuk dengan [backupText]. */
    suspend fun upload(backupText: String): CloudUploadResult

    /** [previous] = slot "cadangan sebelumnya" (Worker menyimpan dua slot sejak 6.1.1). */
    suspend fun download(previous: Boolean = false): CloudDownloadResult

    /** Waktu dua slot di cloud; null = tidak diketahui (belum masuk / gagal / Worker lama). */
    suspend fun info(): CloudBackupInfo? = null
}

/** Waktu cadangan cloud per slot (epoch ms; 0 = ada tetapi waktunya tak terbaca; null = tidak ada). */
data class CloudBackupInfo(val latestAtMs: Long?, val previousAtMs: Long?)

/** Pilihan cadangan otomatis. */
enum class AutoBackupMode { Off, Daily, Weekly }

/** Status cadangan otomatis untuk layar Cadangan (diisi `AutoBackup` di aplikasi). */
data class AutoBackupStatus(
    val mode: AutoBackupMode,
    /** Epoch ms unggahan otomatis terakhir yang berhasil; null = belum pernah. */
    val lastOkMs: Long?,
    /** true = putaran terakhir dilewati karena data perangkat jauh lebih sedikit daripada cloud. */
    val lastSkippedSmall: Boolean,
)

/** Jembatan layar Cadangan ke penjadwal cadangan otomatis. */
interface AutoBackupControl {
    val status: StateFlow<AutoBackupStatus>

    fun setMode(mode: AutoBackupMode)

    /** Dipanggil setelah unggah MANUAL berhasil supaya putaran otomatis tidak mengunggah isi yang sama lagi. */
    fun recordUploaded(backupText: String)
}

/**
 * Pengaturan > Cadangan (legacy `BackupPage`). Ekspor: teks dibuat dulu ([prepareExport]), lalu layar membuka pemilih
 * berkas dan memanggil [finishExport] dengan penulisnya. Pulihkan: [restore] menggabung tanpa duplikat; BEDA dari
 * legacy yang mengganti semua data, jadi tidak ada dialog "Ganti dan pulihkan" (tidak ada yang dihapus).
 */
class BackupModel(
    private val scope: CoroutineScope,
    private val build: suspend () -> AppResult<String>,
    private val restoreText: suspend (String) -> AppResult<LegacyImportOutcome>,
    /** null / tidak `configured` = fitur Cadangan cloud tidak tampil. */
    private val cloud: CloudBackupGateway? = null,
    /** true = pengguna sudah masuk (Google). Cadangan cloud hanya bisa dipakai saat true; tombolnya nonaktif bila false. */
    val loggedIn: StateFlow<Boolean> = MutableStateFlow(false),
    /** null = pilihan cadangan otomatis tidak tampil. */
    val auto: AutoBackupControl? = null,
) {
    val cloudAvailable: Boolean get() = cloud?.configured == true

    private val infoState = MutableStateFlow<CloudBackupInfo?>(null)

    /** Waktu dua slot cloud (dimuat [refreshCloudInfo]). */
    val cloudInfo: StateFlow<CloudBackupInfo?> = infoState

    /** Muat ulang waktu dua slot (saat layar dibuka dan sesudah unggah). Gagal = dibiarkan null, tidak ada pesan. */
    fun refreshCloudInfo() {
        val gateway = cloud ?: return
        if (!loggedIn.value) {
            infoState.value = null
            return
        }
        scope.launch { infoState.value = gateway.info() }
    }

    private val warningState = MutableStateFlow<CloudSmallDataWarning?>(null)

    /** Tidak null = layar menampilkan popup rekomendasi "pulihkan dulu" (data perangkat terlalu sedikit dibanding cloud). */
    val smallDataWarning: StateFlow<CloudSmallDataWarning?> = warningState

    fun dismissWarning() {
        warningState.value = null
    }

    /** "Pulihkan dulu" dari popup: tutup popup lalu gabungkan cadangan cloud ke perangkat. */
    fun restoreInsteadOfReplace() {
        warningState.value = null
        cloudRestore()
    }

    /** "Tetap ganti" dari popup: ganti cadangan cloud tanpa pemeriksaan lagi. */
    fun replaceAnyway() {
        warningState.value = null
        cloudUpload(skipCheck = true)
    }

    private val busyState = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = busyState
    private val messageState = MutableStateFlow<BackupMessage?>(null)
    val message: StateFlow<BackupMessage?> = messageState
    private var pending: String? = null

    /** Buang pesan yang sudah ditampilkan (popup ditutup). */
    fun dismissMessage() {
        messageState.value = null
    }

    /** Membuat teks cadangan; [onReady] dipanggil bila berhasil (layar lalu membuka pemilih berkas). */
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

    /** Pemilih berkas ditutup tanpa memilih. */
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

    /**
     * Unggah cadangan ke R2: satu cadangan per akun, yang lama DIGANTI oleh yang baru. Hanya untuk pengguna yang sudah masuk.
     * Cadangan dibuat dengan [build] yang sama seperti ekspor berkas.
     */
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
                // Cadangan cloud sudah ada dan isi perangkat ini jauh lebih sedikit (mis. HP baru): jangan ganti diam-diam.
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

    /** Pulihkan dari R2 = GABUNG (sama seperti dari berkas): tidak ada data lokal yang diganti atau dihapus. */
    fun cloudRestore() = cloudRestoreSlot(previous = false)

    /** Pulihkan dari slot "cadangan sebelumnya" (juga GABUNG). */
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

    /** [text] null = berkas tidak terbaca. */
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

private fun errorDetail(error: com.musicverse.shared.core.error.MvError): String =
    when (error) {
        is com.musicverse.shared.core.error.MvError.BadResponse -> error.detail
        else -> error.toString()
    }.take(120)
