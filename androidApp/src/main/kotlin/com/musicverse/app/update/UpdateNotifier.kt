package com.musicverse.app.update

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.musicverse.app.MainActivity
import com.musicverse.app.R
import com.musicverse.app.appearance.AppearancePrefs
import com.musicverse.shared.update.ReleaseInfo
import com.musicverse.shared.update.UpdateNotifyPolicy
import com.musicverse.shared.update.releaseHighlight

/**
 * Notifikasi sistem "ada pembaruan" (dikirim [UpdateCheckWorker] walau aplikasi tertutup). Satu notifikasi tetap
 * (id [NOTIFICATION_ID]) yang diganti bila ada rilis lebih baru lagi. Ketukan membuka Pengaturan > Pembaruan lewat
 * tautan dalam `musicverse://settings/update`; unduh/pasang tetap dilakukan pengguna di layar itu.
 * Versi yang terakhir diberitahukan disimpan supaya rilis yang sama tidak dikirim berulang tiap 6 jam.
 * Izin notifikasi ditolak = diam, dan versinya TIDAK dicatat (diberitahukan nanti bila izin sudah ada).
 */
internal class UpdateNotifier(
    context: Context,
) {
    private val app = context.applicationContext
    private val manager = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private val prefs get() = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun lastNotified(): String? = prefs.getString(KEY_VERSION, null)

    /** True bila notifikasi benar-benar dikirim (dan versinya dicatat). */
    fun post(
        installed: String,
        release: ReleaseInfo,
    ): Boolean {
        if (!manager.areNotificationsEnabled()) return false
        ensureChannel()
        val open =
            PendingIntent.getActivity(
                app,
                REQUEST_CODE,
                Intent(app, MainActivity::class.java)
                    .setAction(Intent.ACTION_VIEW)
                    .setData(Uri.parse(DEEP_LINK))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        val summary = app.getString(R.string.update_notif_text, release.version, installed)
        val highlight = releaseHighlight(release.notes)
        val builder =
            Notification
                .Builder(app, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_musicverse)
                .setContentTitle(app.getString(R.string.update_notif_title))
                .setContentText(summary)
                .setStyle(Notification.BigTextStyle().bigText(if (highlight == null) summary else "$summary\n$highlight"))
                .setContentIntent(open)
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
        builder.setColor(AppearancePrefs.notificationColor(app))
        return try {
            manager.notify(NOTIFICATION_ID, builder.build())
            prefs.edit().putString(KEY_VERSION, release.version).apply()
            true
        } catch (e: SecurityException) {
            false
        }
    }

    /** Hapus notifikasi lama bila versi terpasang sudah menyamai/melampaui yang diberitahukan. Murah: tanpa jaringan. */
    fun clearIfInstalled(installed: String?) {
        if (UpdateNotifyPolicy.isObsolete(installed, lastNotified())) manager.cancel(NOTIFICATION_ID)
    }

    private fun ensureChannel() {
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(CHANNEL_ID, app.getString(R.string.update_channel_name), NotificationManager.IMPORTANCE_DEFAULT)
        channel.description = app.getString(R.string.update_channel_description)
        manager.createNotificationChannel(channel)
    }

    private companion object {
        const val PREFS = "musicverse_update_notify"
        const val KEY_VERSION = "notified_version"
        const val CHANNEL_ID = "mv_app_update"
        const val NOTIFICATION_ID = 9101
        const val REQUEST_CODE = 9101
        const val DEEP_LINK = "musicverse://settings/update"
    }
}
