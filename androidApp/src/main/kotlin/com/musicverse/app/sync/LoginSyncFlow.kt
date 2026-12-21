package com.musicverse.app.sync

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import androidx.annotation.StringRes
import com.musicverse.app.MainActivity
import com.musicverse.app.MusicVerseApp
import com.musicverse.app.R
import com.musicverse.app.appearance.AppearancePrefs
import com.musicverse.app.ui.settings.CloudDownloadResult
import com.musicverse.app.ui.settings.CloudUploadResult
import com.musicverse.shared.account.sync.SyncProgress
import com.musicverse.shared.account.sync.SyncStep
import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.data.storage.BackupOnly
import com.musicverse.shared.data.storage.BackupRelation
import com.musicverse.shared.data.storage.LegacyExport
import com.musicverse.shared.data.storage.compareBackups
import com.musicverse.shared.data.storage.parseBackupFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class LoginSyncPhase { Idle, Syncing, CheckingBackup, AskRestore, Restoring, Done, Failed }

/** Teks ringkas "apa yang cuma ada di cadangan" untuk dialog + notifikasi pulihkan. */
data class RestoreAsk(val parts: String, val mixed: Boolean)

data class LoginSyncUi(
    val phase: LoginSyncPhase = LoginSyncPhase.Idle,
    /** 0..1 untuk seluruh alur (sync 0-0,8; cadangan 0,8-1). */
    val fraction: Float = 0f,
    @StringRes val stepRes: Int = R.string.login_sync_step_read,
    /** true = pengguna menyembunyikan kartu; yang tampil hanya bar progres tipis di paling atas layar. */
    val minimized: Boolean = false,
    val ask: RestoreAsk? = null,
    @StringRes val doneRes: Int = R.string.login_sync_done_ok,
    val failDetail: String = "",
) {
    val running: Boolean get() = phase == LoginSyncPhase.Syncing || phase == LoginSyncPhase.CheckingBackup || phase == LoginSyncPhase.Restoring
}

/**
 * Alur sesudah login: (1) sync ke database (Firestore) dengan progres, (2) periksa cadangan cloud:
 * - belum ada = dibuat otomatis;
 * - sama = lolos;
 * - HP lebih banyak = data HP ditambahkan ke cadangan otomatis;
 * - cadangan lebih banyak (atau campuran) = minta persetujuan "pulihkan?" (kartu di aplikasi + notifikasi Android),
 *   setuju = gabung ke HP lalu sisa data HP ditambahkan ke cadangan.
 * Alur penuh hanya jalan untuk akun yang BELUM selesai diperiksa di HP ini (login baru); start aplikasi biasa tetap
 * memakai sync latar lama. Gagal = tidak ditandai selesai, jadi diulang saat aplikasi dibuka lagi.
 */
class LoginSyncFlow(
    private val app: MusicVerseApp,
    private val scope: CoroutineScope,
) {
    private val state = MutableStateFlow(LoginSyncUi())
    val ui: StateFlow<LoginSyncUi> = state

    private val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val notifier = LoginSyncNotifier(app)
    private var job: Job? = null
    private var decision: CompletableDeferred<Boolean>? = null
    private var lastPercent = -1

    /** Pengguna sudah menjawab tawaran pulihkan di onboarding (pulihkan / nanti): jangan ditanya lagi sesudahnya. */
    fun markRestoreAnswered(uid: String) {
        prefs.edit().putString(KEY_ANSWERED_UID, uid).apply()
    }

    /** true = alur dimulai (pemanggil tidak perlu meminta sync biasa lagi). */
    fun startIfNeeded(uid: String): Boolean {
        if (prefs.getString(KEY_DONE_UID, null) == uid) return false
        if (job?.isActive == true) return true
        start(uid, autoAccept = false)
        return true
    }

    fun retry() {
        val uid = com.musicverse.app.firebase.MusicVerseFirebase.auth.currentUser?.uid ?: return
        if (job?.isActive == true) return
        start(uid, autoAccept = false)
    }

    fun minimize() {
        state.update { if (it.running) it.copy(minimized = true) else it }
    }

    /** Tutup kartu (Selesai/Gagal/"Nanti"). Permintaan pulihkan yang masih menunggu dijawab "nanti". */
    fun dismiss() {
        decision?.complete(false)
        if (state.value.phase != LoginSyncPhase.AskRestore) {
            state.update { if (it.running) it else LoginSyncUi() }
        }
    }

    /** Jawaban kartu/notifikasi "pulihkan?". Proses sempat mati (tidak ada yang menunggu) + setuju = alur diulang dan langsung memulihkan. */
    fun answerRestore(accept: Boolean) {
        val d = decision
        if (d != null && d.isActive) {
            d.complete(accept)
            return
        }
        if (accept) {
            val uid = com.musicverse.app.firebase.MusicVerseFirebase.auth.currentUser?.uid ?: return
            if (job?.isActive != true) start(uid, autoAccept = true)
        } else {
            notifier.cancelAsk()
        }
    }

    /** Keluar akun: hentikan alur dan lupakan tanda selesai (login berikutnya diperiksa penuh lagi). */
    fun cancel() {
        job?.cancel()
        decision?.complete(false)
        prefs.edit().remove(KEY_DONE_UID).remove(KEY_ANSWERED_UID).apply()
        state.value = LoginSyncUi()
        notifier.cancelAll()
    }

    private fun start(
        uid: String,
        autoAccept: Boolean,
    ) {
        lastPercent = -1
        state.value = LoginSyncUi(phase = LoginSyncPhase.Syncing, stepRes = R.string.login_sync_step_read)
        notifier.progress(0, R.string.login_sync_step_read)
        job =
            scope.launch(Dispatchers.Default) {
                try {
                    runFlow(uid, autoAccept)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    fail("${e.javaClass.simpleName}:${e.message?.take(100)}")
                }
            }
    }

    private suspend fun runFlow(
        uid: String,
        autoAccept: Boolean,
    ) {
        // 1) Sync ke database.
        when (val r = app.accountCloudSync.syncOnce(::onSync)) {
            is Outcome.Err -> return fail(errorText(r.error))
            is Outcome.Ok -> Unit
        }

        // 2) Cadangan.
        val gateway = app.cloudBackupGateway
        if (!gateway.configured) return complete(uid, R.string.login_sync_done_ok)
        setProgress(0.85f, R.string.login_sync_step_backup, LoginSyncPhase.CheckingBackup)
        val localText =
            when (val b = app.backupExporter.build()) {
                is Outcome.Ok -> b.value
                is Outcome.Err -> return fail(errorText(b.error))
            }
        val local = (parseBackupFile(localText) as? Outcome.Ok)?.value ?: return fail("backup_local_invalid")

        val remote =
            when (val d = gateway.download()) {
                is CloudDownloadResult.Ok -> d
                CloudDownloadResult.None -> {
                    // Belum ada cadangan = dibuat otomatis.
                    setProgress(0.93f, R.string.login_sync_step_backup_upload)
                    return uploadThenComplete(uid, localText, R.string.login_sync_done_created)
                }
                CloudDownloadResult.NeedLogin -> return fail("backup_need_login")
                is CloudDownloadResult.Failed -> return fail("backup_download:" + d.detail.take(100))
            }
        // Cadangan cloud ada tetapi tidak terbaca: JANGAN ditimpa diam-diam.
        val cloud = (parseBackupFile(remote.text) as? Outcome.Ok)?.value ?: return fail("backup_cloud_invalid")

        val cmp = compareBackups(local, cloud)
        when (cmp.relation) {
            BackupRelation.Same -> complete(uid, R.string.login_sync_done_ok)
            BackupRelation.LocalHasMore -> {
                setProgress(0.93f, R.string.login_sync_step_backup_upload)
                uploadThenComplete(uid, localText, R.string.login_sync_done_added)
            }
            BackupRelation.CloudHasMore, BackupRelation.Mixed -> askAndRestore(uid, remote.text, cloud, cmp.cloudOnly, cmp.relation == BackupRelation.Mixed, autoAccept)
        }
    }

    private suspend fun askAndRestore(
        uid: String,
        remoteText: String,
        cloud: LegacyExport,
        cloudOnly: BackupOnly,
        mixed: Boolean,
        autoAccept: Boolean,
    ) {
        // Sudah dijawab di onboarding. Cadangan cloud tidak ditimpa, sama seperti memilih "Nanti".
        if (!autoAccept && prefs.getString(KEY_ANSWERED_UID, null) == uid) {
            return complete(uid, R.string.login_sync_done_skipped)
        }
        val accept =
            if (autoAccept) {
                true
            } else {
                val ask = RestoreAsk(describe(cloudOnly), mixed)
                val d = CompletableDeferred<Boolean>()
                decision = d
                state.update { it.copy(phase = LoginSyncPhase.AskRestore, fraction = 0.9f, ask = ask, minimized = false) }
                notifier.cancelProgress()
                notifier.ask(ask)
                try {
                    d.await()
                } finally {
                    decision = null
                    notifier.cancelAsk()
                }
            }
        if (!accept) return complete(uid, R.string.login_sync_done_skipped)

        setProgress(0.92f, R.string.login_sync_step_restore, LoginSyncPhase.Restoring)
        when (val r = app.restoreBackup(remoteText)) {
            is Outcome.Err -> return fail(errorText(r.error))
            is Outcome.Ok -> Unit
        }
        // Isi HP sekarang = gabungan. Bila masih ada yang belum ada di cadangan (data HP sendiri), tambahkan.
        val mergedText = (app.backupExporter.build() as? Outcome.Ok)?.value ?: return complete(uid, R.string.login_sync_done_restored)
        val merged = (parseBackupFile(mergedText) as? Outcome.Ok)?.value
        val rel = merged?.let { compareBackups(it, cloud).relation }
        if (rel == BackupRelation.LocalHasMore || rel == BackupRelation.Mixed) {
            setProgress(0.96f, R.string.login_sync_step_backup_upload)
            uploadThenComplete(uid, mergedText, R.string.login_sync_done_restored)
        } else {
            complete(uid, R.string.login_sync_done_restored)
        }
    }

    private suspend fun uploadThenComplete(
        uid: String,
        text: String,
        @StringRes doneRes: Int,
    ) {
        when (val r = app.cloudBackupGateway.upload(text)) {
            is CloudUploadResult.Ok -> {
                app.autoBackup.recordUploaded(text)
                complete(uid, doneRes)
            }
            CloudUploadResult.NeedLogin -> fail("backup_need_login")
            CloudUploadResult.TooLarge -> fail("backup_too_large")
            is CloudUploadResult.Failed -> fail("backup_upload:" + r.detail.take(100))
        }
    }

    private fun onSync(p: SyncProgress) {
        val label =
            when (p.step) {
                SyncStep.ReadCloud -> R.string.login_sync_step_read
                SyncStep.Merge -> R.string.login_sync_step_merge
                SyncStep.UploadPlaylists -> R.string.login_sync_step_upload
                SyncStep.UploadOthers, SyncStep.Finish -> R.string.login_sync_step_other
            }
        setProgress(p.fraction * 0.8f, label)
    }

    private fun setProgress(
        fraction: Float,
        @StringRes label: Int,
        phase: LoginSyncPhase? = null,
    ) {
        val f = fraction.coerceIn(0f, 1f)
        state.update { it.copy(phase = phase ?: it.phase, fraction = f, stepRes = label) }
        val pct = (f * 100).toInt()
        if (pct != lastPercent) {
            lastPercent = pct
            notifier.progress(pct, label)
        }
    }

    private suspend fun complete(
        uid: String,
        @StringRes doneRes: Int,
    ) {
        prefs.edit().putString(KEY_DONE_UID, uid).apply()
        state.update { it.copy(phase = LoginSyncPhase.Done, fraction = 1f, doneRes = doneRes, ask = null) }
        notifier.done(doneRes)
        delay(DONE_VISIBLE_MS)
        state.update { if (it.phase == LoginSyncPhase.Done) LoginSyncUi() else it }
    }

    private fun fail(detail: String) {
        app.logger.warn("Login sync failed")
        state.update { it.copy(phase = LoginSyncPhase.Failed, failDetail = detail.take(120), minimized = false, ask = null) }
        notifier.failed(detail)
    }

    private fun errorText(e: MvError): String =
        when (e) {
            is MvError.BadResponse -> e.detail
            else -> e.toString()
        }.take(140)

    private fun describe(o: BackupOnly): String {
        val parts = ArrayList<String>()
        if (o.playlists > 0) parts += app.getString(R.string.login_sync_part_playlists, o.playlists)
        if (o.tracks > 0) parts += app.getString(R.string.login_sync_part_tracks, o.tracks)
        if (o.saved > 0) parts += app.getString(R.string.login_sync_part_saved, o.saved)
        if (o.plays > 0) parts += app.getString(R.string.login_sync_part_plays, o.plays)
        if (o.settings > 0 && parts.isEmpty()) parts += app.getString(R.string.login_sync_part_settings)
        return parts.joinToString(", ")
    }

    private companion object {
        const val PREFS = "mv_login_sync"
        const val KEY_DONE_UID = "done_uid"
        const val KEY_ANSWERED_UID = "restore_answered_uid"
        const val DONE_VISIBLE_MS = 3_000L
    }
}

/** Notifikasi sistem untuk alur login: progres berjalan, hasil, dan permintaan pulihkan (dengan tombol Pulihkan/Nanti). */
internal class LoginSyncNotifier(context: Context) {
    private val app = context.applicationContext
    private val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private fun open(): PendingIntent =
        PendingIntent.getActivity(
            app,
            REQ_OPEN,
            Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun channel(
        id: String,
        @StringRes name: Int,
        importance: Int,
    ) {
        if (nm.getNotificationChannel(id) == null) nm.createNotificationChannel(NotificationChannel(id, app.getString(name), importance))
    }

    private fun base(channelId: String): Notification.Builder {
        val b =
            Notification.Builder(app, channelId)
                .setSmallIcon(R.drawable.ic_stat_musicverse)
                .setContentIntent(open())
        b.setColor(AppearancePrefs.notificationColor(app))
        return b
    }

    private inline fun safely(block: () -> Unit) {
        if (!nm.areNotificationsEnabled()) return
        try {
            block()
        } catch (_: SecurityException) {
        }
    }

    fun progress(
        percent: Int,
        @StringRes label: Int,
    ) = safely {
        channel(CH_PROGRESS, R.string.login_sync_channel_progress, NotificationManager.IMPORTANCE_LOW)
        nm.notify(
            ID_PROGRESS,
            base(CH_PROGRESS)
                .setContentTitle(app.getString(R.string.login_sync_title))
                .setContentText(app.getString(label))
                .setProgress(100, percent.coerceIn(0, 100), false)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .build(),
        )
    }

    fun done(@StringRes message: Int) =
        safely {
            channel(CH_PROGRESS, R.string.login_sync_channel_progress, NotificationManager.IMPORTANCE_LOW)
            nm.notify(
                ID_PROGRESS,
                base(CH_PROGRESS)
                    .setContentTitle(app.getString(R.string.login_sync_title_done))
                    .setContentText(app.getString(message))
                    .setAutoCancel(true)
                    .setTimeoutAfter(8_000L)
                    .build(),
            )
        }

    fun failed(detail: String) =
        safely {
            channel(CH_PROGRESS, R.string.login_sync_channel_progress, NotificationManager.IMPORTANCE_LOW)
            val text = app.getString(R.string.login_sync_failed_body, detail.take(80))
            nm.notify(
                ID_PROGRESS,
                base(CH_PROGRESS)
                    .setContentTitle(app.getString(R.string.login_sync_failed_title))
                    .setContentText(text)
                    .setStyle(Notification.BigTextStyle().bigText(text))
                    .setAutoCancel(true)
                    .build(),
            )
        }

    fun ask(ask: RestoreAsk) =
        safely {
            channel(CH_ASK, R.string.login_sync_channel_ask, NotificationManager.IMPORTANCE_DEFAULT)
            val body =
                app.getString(R.string.login_sync_ask_body, ask.parts) +
                    if (ask.mixed) " " + app.getString(R.string.login_sync_ask_body_mixed) else ""
            fun action(
                code: Int,
                act: String,
                @StringRes label: Int,
            ) = Notification.Action.Builder(
                Icon.createWithResource(app, R.drawable.ic_stat_musicverse),
                app.getString(label),
                PendingIntent.getBroadcast(
                    app,
                    code,
                    Intent(app, LoginSyncActionReceiver::class.java).setAction(act),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                ),
            ).build()
            nm.notify(
                ID_ASK,
                base(CH_ASK)
                    .setContentTitle(app.getString(R.string.login_sync_ask_title))
                    .setContentText(body)
                    .setStyle(Notification.BigTextStyle().bigText(body))
                    .addAction(action(REQ_LATER, LoginSyncActionReceiver.ACTION_LATER, R.string.login_sync_ask_later))
                    .addAction(action(REQ_RESTORE, LoginSyncActionReceiver.ACTION_RESTORE, R.string.login_sync_ask_restore))
                    .setOnlyAlertOnce(true)
                    .build(),
            )
        }

    fun cancelProgress() = nm.cancel(ID_PROGRESS)

    fun cancelAsk() = nm.cancel(ID_ASK)

    fun cancelAll() {
        nm.cancel(ID_PROGRESS)
        nm.cancel(ID_ASK)
    }

    private companion object {
        const val CH_PROGRESS = "mv_login_sync"
        const val CH_ASK = "mv_login_sync_ask"
        const val ID_PROGRESS = 9201
        const val ID_ASK = 9202
        const val REQ_OPEN = 9201
        const val REQ_RESTORE = 9203
        const val REQ_LATER = 9204
    }
}

/** Tombol "Pulihkan" / "Nanti" di notifikasi permintaan pulihkan. */
class LoginSyncActionReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val app = context.applicationContext as? MusicVerseApp ?: return
        app.loginSyncFlow.answerRestore(intent.action == ACTION_RESTORE)
        (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(9202)
    }

    companion object {
        const val ACTION_RESTORE = "com.musicverse.app.sync.LOGIN_SYNC_RESTORE"
        const val ACTION_LATER = "com.musicverse.app.sync.LOGIN_SYNC_LATER"
    }
}
