package id.my.aurely.app.push

import id.my.aurely.app.appearance.AppearancePrefs
import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import id.my.aurely.app.MainActivity
import id.my.aurely.app.R
import id.my.aurely.shared.push.PushPayload
import id.my.aurely.shared.push.PushType

/**
 * Menampilkan push FCM sebagai notifikasi sistem. Satu kanal per jenis supaya pengguna bisa mematikan jenis tertentu
 * lewat pengaturan Android (Pengaturan > Notifikasi > Aurely) tanpa layar pengaturan baru.
 * Izin POST_NOTIFICATIONS (Android 13+) sudah diminta saat peluncuran; ditolak = diam.
 */
object PushNotifier {
    const val CH_ANNOUNCE = "mv_push_announcements"
    const val CH_TOGETHER = "mv_push_together"
    const val CH_CHAT = "mv_push_together_chat"
    const val CH_SHARE = "mv_push_share"
    const val CH_ARTIST = "mv_push_artist"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        fun make(id: String, name: Int, importance: Int) {
            if (nm.getNotificationChannel(id) == null) {
                nm.createNotificationChannel(NotificationChannel(id, context.getString(name), importance))
            }
        }
        make(CH_ANNOUNCE, R.string.push_channel_announcements, NotificationManager.IMPORTANCE_DEFAULT)
        make(CH_TOGETHER, R.string.push_channel_together, NotificationManager.IMPORTANCE_HIGH)
        make(CH_CHAT, R.string.push_channel_together_chat, NotificationManager.IMPORTANCE_DEFAULT)
        make(CH_SHARE, R.string.push_channel_share, NotificationManager.IMPORTANCE_DEFAULT)
        make(CH_ARTIST, R.string.push_channel_artist, NotificationManager.IMPORTANCE_DEFAULT)
    }

    private fun channelOf(type: PushType): String =
        when (type) {
            PushType.Announcement -> CH_ANNOUNCE
            PushType.TogetherInvite -> CH_TOGETHER
            PushType.TogetherChat -> CH_CHAT
            PushType.ShareUpdated -> CH_SHARE
            PushType.ArtistRelease -> CH_ARTIST
        }

    fun show(context: Context, payload: PushPayload, messageId: String?) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        ensureChannels(context)
        val open =
            Intent(context, MainActivity::class.java).apply {
                // Rute sudah divalidasi PushPayloadParser; MainActivity.linkFrom menerjemahkannya (singleTask -> onNewIntent).
                payload.route?.let {
                    action = Intent.ACTION_VIEW
                    data = Uri.parse(it)
                }
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
        // Chat: satu notifikasi per room (kunci = rute), pesan baru menggantikan yang lama supaya bilah notifikasi tidak penuh.
        val key = if (payload.type == PushType.TogetherChat) payload.route ?: payload.type.wire else messageId ?: System.nanoTime().toString()
        val id = key.hashCode()
        val pending = PendingIntent.getActivity(context, id, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n =
            NotificationCompat.Builder(context, channelOf(payload.type))
                .setSmallIcon(R.drawable.ic_stat_aurely)
                .setColor(AppearancePrefs.notificationColor(context))
                .setContentTitle(payload.title)
                .setContentText(payload.body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(payload.body))
                .setContentIntent(pending)
                .setAutoCancel(true)
                .setOnlyAlertOnce(payload.type == PushType.TogetherChat)
                .setPriority(if (payload.type == PushType.TogetherInvite) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
                .setCategory(
                    when (payload.type) {
                        PushType.TogetherInvite -> NotificationCompat.CATEGORY_SOCIAL
                        PushType.TogetherChat -> NotificationCompat.CATEGORY_MESSAGE
                        else -> NotificationCompat.CATEGORY_RECOMMENDATION
                    },
                )
                .build()
        context.getSystemService(NotificationManager::class.java)?.notify(payload.type.wire, id, n)
    }
}
