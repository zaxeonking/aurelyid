package com.musicverse.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build

/**
 * Notifikasi "aplikasi berhenti" yang dikirim langsung dari penangan crash (sebelum proses mati). Notifikasi bertahan
 * walau proses mati. Tombol "Salin error" dan ketukan pada notifikasi sama-sama menghidupkan proses lagi, lalu
 * [MusicVerseApp] menyalin laporan ke papan klip. Berlaku di semua perangkat; tidak bergantung pada merek/ROM.
 */
internal object CrashNotifier {
    private const val CHANNEL_ID = "mv_crash"
    private const val NOTIFICATION_ID = 9001

    fun post(context: Context) {
        try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL_ID, context.getString(R.string.crash_channel), NotificationManager.IMPORTANCE_HIGH),
                )
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            val open =
                PendingIntent.getActivity(
                    context,
                    0,
                    Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                    flags,
                )
            val copy = PendingIntent.getBroadcast(context, 1, Intent(context, CrashCopyReceiver::class.java), flags)
            val builder =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Notification.Builder(context, CHANNEL_ID) else Notification.Builder(context)
            builder
                .setSmallIcon(R.drawable.ic_stat_musicverse)
                .setColor(com.musicverse.app.appearance.AppearancePrefs.notificationColor(context))
                .setContentTitle(context.getString(R.string.crash_notif_title))
                .setContentText(context.getString(R.string.crash_notif_text))
                .setContentIntent(open)
                .setAutoCancel(true)
                .addAction(Notification.Action.Builder(null, context.getString(R.string.crash_notif_copy), copy).build())
            nm.notify(NOTIFICATION_ID, builder.build())
        } catch (ignored: Throwable) {
            // Sedang crash: jangan melempar lagi.
        }
    }

    fun cancel(context: Context) {
        runCatching { (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(NOTIFICATION_ID) }
    }
}
