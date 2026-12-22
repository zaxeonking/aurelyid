package id.my.aurely.app.update

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import id.my.aurely.app.MainActivity
import id.my.aurely.app.R
import id.my.aurely.app.appearance.AppearancePrefs
import id.my.aurely.shared.update.ReleaseInfo
import id.my.aurely.shared.update.UpdateNotifyPolicy
import id.my.aurely.shared.update.releaseHighlight

/**
 * Notifikasi sistem "ada pembaruan" (dikirim [UpdateCheckWorker] walau aplikasi tertutup). Satu notifikasi tetap
 * (id [NOTIFICATION_ID]) yang diganti bila ada rilis lebih baru lagi. Ketukan membuka Pengaturan > Pembaruan lewat
 * tautan dalam `aurely://settings/update`; unduh/pasang tetap dilakukan pengguna di layar itu.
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
                id.my.aurely.app.notify.NotificationInbox.detailIntent(app, "update:${release.version}"),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        val summary = app.getString(R.string.update_notif_text, release.version, installed)
        val highlight = releaseHighlight(release.notes)
        id.my.aurely.app.notify.NotificationInbox.add(
            app, "update:${release.version}", app.getString(R.string.update_notif_title), summary, DEEP_LINK,
        )
        val builder =
            Notification
                .Builder(app, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_aurely)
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
        const val PREFS = "aurely_update_notify"
        const val KEY_VERSION = "notified_version"
        const val CHANNEL_ID = "mv_app_update"
        const val NOTIFICATION_ID = 9101
        const val REQUEST_CODE = 9101
        const val DEEP_LINK = "aurely://settings/update"
    }
}
