package com.musicverse.app.backup

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.musicverse.app.MainActivity
import com.musicverse.app.MusicVerseApp
import com.musicverse.app.R
import com.musicverse.app.ui.settings.AutoBackupControl
import com.musicverse.app.ui.settings.AutoBackupMode
import com.musicverse.app.ui.settings.AutoBackupStatus
import com.musicverse.app.ui.settings.CloudBackupGateway
import com.musicverse.app.ui.settings.CloudDownloadResult
import com.musicverse.app.ui.settings.CloudUploadResult
import com.musicverse.shared.account.sync.FirestoreAccountSyncApi
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.data.storage.BackupRelation
import com.musicverse.shared.data.storage.compareBackups
import com.musicverse.shared.data.storage.parseBackupFile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.TimeUnit

/**
 * Cadangan cloud otomatis (6.1.1). Putaran WorkManager periodik (harian/mingguan) saat masuk Google, ada internet, dan
 * baterai tidak lemah. Aturan:
 * - Isi tidak berubah sejak unggahan terakhir (otomatis ATAU manual) = tidak diunggah (hemat kuota B2).
 * - Data perangkat jauh lebih sedikit daripada cadangan cloud (mis. habis instal ulang) = TIDAK menimpa; kirim notifikasi
 *   supaya pengguna memulihkan dulu atau mencadangkan manual.
 * - Worker menyimpan dua slot (terbaru + sebelumnya) dan hanya memutar slot bila cadangan terbaru berumur >= 12 jam.
 * Status disimpan di SharedPreferences sendiri (bukan kunci yang ikut dicadangkan).
 */
class AutoBackup(context: Context) : AutoBackupControl {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val work = WorkManager.getInstance(app)
    private val state = MutableStateFlow(readStatus())

    override val status: StateFlow<AutoBackupStatus> = state

    override fun setMode(mode: AutoBackupMode) {
        prefs.edit().putString(KEY_MODE, mode.name).apply()
        state.value = readStatus()
        apply(signedIn = (app as MusicVerseApp).isFirebaseSignedIn())
    }

    override fun recordUploaded(backupText: String) {
        val hash = contentHash(backupText) ?: return
        prefs.edit().putString(KEY_HASH, hash).apply()
    }

    /** Pasang/ganti/batalkan jadwal sesuai pilihan dan status login. Aman dipanggil berulang (UPDATE). */
    fun apply(signedIn: Boolean) {
        val mode = state.value.mode
        if (!signedIn || mode == AutoBackupMode.Off) {
            work.cancelUniqueWork(WORK_NAME)
            return
        }
        val hours = if (mode == AutoBackupMode.Weekly) 24L * 7 else 24L
        val constraints =
            Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .setRequiresBatteryNotLow(true)
                .build()
        val req =
            PeriodicWorkRequestBuilder<AutoBackupWorker>(hours, TimeUnit.HOURS)
                .setConstraints(constraints)
                .setInitialDelay(1, TimeUnit.HOURS)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
                .build()
        work.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, req)
    }

    internal sealed interface RunResult {
        data object Done : RunResult

        data object Retry : RunResult
    }

    /** Satu putaran (dipanggil worker). */
    internal suspend fun runOnce(
        build: suspend () -> com.musicverse.shared.core.result.AppResult<String>,
        gateway: CloudBackupGateway,
    ): RunResult {
        if (state.value.mode == AutoBackupMode.Off || !gateway.configured) return RunResult.Done
        val text =
            when (val built = build()) {
                is Outcome.Ok -> built.value
                is Outcome.Err -> return RunResult.Retry
            }
        val hash = contentHash(text) ?: return RunResult.Done
        if (hash == prefs.getString(KEY_HASH, null)) return RunResult.Done

        when (val remote = gateway.download()) {
            is CloudDownloadResult.Ok -> {
                val local = (parseBackupFile(text) as? Outcome.Ok)?.value
                val cloud = (parseBackupFile(remote.text) as? Outcome.Ok)?.value
                // Cadangan cloud ada tapi tidak terbaca = jangan ditimpa. Cadangan punya data yang belum ada di HP
                // (kurang ATAU campuran) = jangan ditimpa juga; pengguna memulihkan dulu (alur login / layar Cadangan).
                val cloudHasUnseen =
                    local != null && cloud != null &&
                        compareBackups(local, cloud).relation.let { it == BackupRelation.CloudHasMore || it == BackupRelation.Mixed }
                if (cloud == null || cloudHasUnseen) {
                    val firstSkip = !prefs.getBoolean(KEY_SKIPPED, false)
                    prefs.edit().putBoolean(KEY_SKIPPED, true).apply()
                    state.value = readStatus()
                    if (firstSkip) notifySkipped()
                    return RunResult.Done
                }
            }
            CloudDownloadResult.None -> Unit
            CloudDownloadResult.NeedLogin -> return RunResult.Done
            is CloudDownloadResult.Failed -> return RunResult.Retry
        }

        return when (gateway.upload(text)) {
            is CloudUploadResult.Ok -> {
                prefs.edit()
                    .putString(KEY_HASH, hash)
                    .putLong(KEY_LAST_OK, System.currentTimeMillis())
                    .putBoolean(KEY_SKIPPED, false)
                    .apply()
                state.value = readStatus()
                cancelSkippedNotice()
                RunResult.Done
            }
            CloudUploadResult.NeedLogin, CloudUploadResult.TooLarge -> RunResult.Done
            is CloudUploadResult.Failed -> RunResult.Retry
        }
    }

    private fun readStatus(): AutoBackupStatus =
        AutoBackupStatus(
            mode = runCatching { AutoBackupMode.valueOf(prefs.getString(KEY_MODE, null) ?: DEFAULT_MODE.name) }.getOrDefault(DEFAULT_MODE),
            lastOkMs = prefs.getLong(KEY_LAST_OK, 0L).takeIf { it > 0L },
            lastSkippedSmall = prefs.getBoolean(KEY_SKIPPED, false),
        )

    /** Sidik isi: hanya kunci + nilai, tanpa waktu buat (yang selalu berubah). null = teks bukan cadangan. */
    private fun contentHash(text: String): String? {
        val export = (parseBackupFile(text) as? Outcome.Ok)?.value ?: return null
        val joined = export.items.entries.sortedBy { it.key }.joinToString("\u0001") { it.key + "\u0002" + it.value }
        return FirestoreAccountSyncApi.fnv(joined)
    }

    private fun notifySkipped() {
        runCatching {
            val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL_ID, app.getString(R.string.backup_auto_channel), NotificationManager.IMPORTANCE_DEFAULT),
                )
            }
            val open =
                PendingIntent.getActivity(
                    app,
                    0,
                    // Ketukan membuka Pengaturan > Cadangan (musicverse://settings/backup), bukan sekadar membuka app.
                    Intent(app, MainActivity::class.java)
                        .setAction(Intent.ACTION_VIEW)
                        .setData(android.net.Uri.parse("musicverse://settings/backup"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            val builder =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Notification.Builder(app, CHANNEL_ID) else Notification.Builder(app)
            builder
                .setSmallIcon(R.drawable.ic_stat_musicverse)
                .setColor(com.musicverse.app.appearance.AppearancePrefs.notificationColor(app))
                .setContentTitle(app.getString(R.string.backup_auto_notif_title))
                .setContentText(app.getString(R.string.backup_auto_notif_text))
                .setStyle(Notification.BigTextStyle().bigText(app.getString(R.string.backup_auto_notif_text)))
                .setContentIntent(open)
                .setAutoCancel(true)
            nm.notify(NOTIFICATION_ID, builder.build())
        }
    }

    private fun cancelSkippedNotice() {
        runCatching { (app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(NOTIFICATION_ID) }
    }

    private companion object {
        const val PREFS = "mv_auto_backup"
        const val KEY_MODE = "mode"
        const val KEY_HASH = "last_hash"
        const val KEY_LAST_OK = "last_ok_ms"
        const val KEY_SKIPPED = "skipped_small"
        const val WORK_NAME = "mv-auto-backup-periodic"
        const val CHANNEL_ID = "mv_backup"
        const val NOTIFICATION_ID = 9101
        val DEFAULT_MODE = AutoBackupMode.Daily
    }
}

class AutoBackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as MusicVerseApp
        if (!app.isFirebaseSignedIn()) return Result.success()
        return when (app.autoBackup.runOnce(app.backupExporter::build, app.cloudBackupGateway)) {
            AutoBackup.RunResult.Done -> Result.success()
            AutoBackup.RunResult.Retry -> if (runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.success()
        }
    }

    private companion object {
        const val MAX_ATTEMPTS = 3
    }
}
