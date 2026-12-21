package com.musicverse.app.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import androidx.work.ForegroundInfo
import com.musicverse.app.MainActivity
import com.musicverse.app.R
import com.musicverse.app.appearance.AppearancePrefs
import com.musicverse.app.notify.LiveUpdate
import com.musicverse.shared.domain.download.NotifyAction
import com.musicverse.shared.domain.download.QueueEffect
import com.musicverse.shared.domain.download.run.DownloadNotifier

/**
 * Notifikasi unduhan (`DownloadService.buildNotification` **[K]**). Dua id: [PROGRESS_ID] = notifikasi foreground milik
 * Worker (berjalan/menunggu syarat), hilang bersama Worker; [SUMMARY_ID] = ringkasan akhir atau "dijeda" yang bisa
 * disapu dan bertahan setelah Worker selesai (legacy memakai satu id dan melepasnya dari foreground).
 * Izin notifikasi ditolak = diam (unduhan tetap jalan).
 */
class AndroidDownloadNotifier(
    context: Context,
) : DownloadNotifier {
    private val app = context.applicationContext
    private val manager = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    @Volatile private var last: QueueEffect.Notify? = null

    override fun show(notification: QueueEffect.Notify) {
        last = notification
        try {
            if (notification.done) {
                manager.cancel(PROGRESS_ID)
                manager.notify(SUMMARY_ID, build(notification))
            } else {
                manager.cancel(SUMMARY_ID)
                manager.notify(PROGRESS_ID, build(notification))
            }
        } catch (e: SecurityException) {
            // Izin notifikasi ditolak.
        }
    }

    /** Untuk `setForeground`: notifikasi terakhir, atau "Mengunduh lagu" bila belum ada. */
    fun foregroundInfo(): ForegroundInfo {
        val current =
            last?.takeIf { !it.done }
                ?: QueueEffect.Notify("Downloads", "Downloading song", null, false, true, false, NotifyAction.Pause)
        val n = build(current)
        return if (Build.VERSION.SDK_INT >= 29) {
            ForegroundInfo(PROGRESS_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(PROGRESS_ID, n)
        }
    }

    /**
     * Dua kanal. [CHANNEL] (IMPORTANCE_LOW, senyap) hanya untuk progres yang terus berubah. [CHANNEL_DONE] (IMPORTANCE_HIGH: bunyi + muncul di atas
     * layar) untuk "Downloads finished". Kanal Android tidak bisa dinaikkan pentingnya setelah dibuat, dan kanal lama sudah terlanjur LOW di
     * perangkat yang sudah memasang app, jadi hasil akhir memakai kanal baru ber-id lain.
     */
    private fun ensureChannels() {
        if (Build.VERSION.SDK_INT < 26) return
        if (manager.getNotificationChannel(CHANNEL) == null) {
            val channel = NotificationChannel(CHANNEL, "Song downloads", NotificationManager.IMPORTANCE_LOW)
            channel.description = "Progress of song downloads for offline playback"
            channel.setShowBadge(false)
            channel.setSound(null, null)
            manager.createNotificationChannel(channel)
        }
        if (manager.getNotificationChannel(CHANNEL_DONE) == null) {
            val channel = NotificationChannel(CHANNEL_DONE, "Downloads finished", NotificationManager.IMPORTANCE_HIGH)
            channel.description = "Alert when your song downloads finish"
            channel.setShowBadge(false)
            manager.createNotificationChannel(channel)
        }
    }

    /** Hasil akhir yang perlu menarik perhatian: antrean selesai ("Downloads finished"); "dijeda" (ada tombol Resume) tetap senyap. */
    private fun isAlert(n: QueueEffect.Notify): Boolean = n.done && n.action == null

    private fun build(n: QueueEffect.Notify): Notification {
        ensureChannels()
        val alert = isAlert(n)
        val builder =
            if (Build.VERSION.SDK_INT >= 26) {
                Notification.Builder(app, if (alert) CHANNEL_DONE else CHANNEL)
            } else {
                @Suppress("DEPRECATION")
                Notification.Builder(app).apply {
                    if (alert) {
                        setPriority(Notification.PRIORITY_HIGH)
                        setDefaults(Notification.DEFAULT_ALL)
                    }
                }
            }
        builder
            .setSmallIcon(R.drawable.ic_stat_musicverse)
            .setContentTitle(n.title)
            .setContentText(n.text)
            // Progres: sekali saja berbunyi/naik; hasil akhir selalu memberi tahu.
            .setOnlyAlertOnce(!alert)
            .setOngoing(!n.done)
            .setAutoCancel(n.done)
        builder.setColor(AppearancePrefs.notificationColor(app))
        n.action?.let { action ->
            val pause = action == NotifyAction.Pause
            val intent =
                Intent(app, DownloadActionReceiver::class.java)
                    .setAction(if (pause) DownloadActionReceiver.ACTION_PAUSE else DownloadActionReceiver.ACTION_RESUME)
            val pi = PendingIntent.getBroadcast(app, if (pause) 1 else 2, intent, FLAGS)
            builder.addAction(R.drawable.ic_stat_musicverse, if (pause) "Pause" else "Resume", pi)
        }
        val percent = n.percent
        when {
            n.done || n.waiting -> builder.setProgress(0, 0, false)
            // Android 16+: Live Update (chip status bar) dengan persen; di bawahnya tetap bar progres biasa.
            LiveUpdate.usable -> LiveUpdate.applyProgress(builder, percent?.coerceIn(0, 100), percent?.let { "$it%" })
            percent == null -> builder.setProgress(0, 0, true)
            else -> builder.setProgress(100, percent.coerceIn(0, 100), false)
        }
        // Ketukan membuka layar Unduhan (tautan dalam musicverse://downloads, diproses MainActivity), bukan sekadar membuka app
        // di layar terakhir/Beranda. singleTask + CLEAR_TOP: app yang sudah jalan menerima lewat onNewIntent.
        val open =
            Intent(app, MainActivity::class.java)
                .setAction(Intent.ACTION_VIEW)
                .setData(Uri.parse(DEEP_LINK))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        builder.setContentIntent(PendingIntent.getActivity(app, REQUEST_OPEN, open, FLAGS))
        return builder.build()
    }

    companion object {
        const val CHANNEL = "musicverse_downloads"
        const val CHANNEL_DONE = "musicverse_downloads_done"
        const val PROGRESS_ID = 4242
        const val SUMMARY_ID = 4243
        const val DEEP_LINK = "musicverse://downloads"
        private const val REQUEST_OPEN = 4244
        private const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    }
}
