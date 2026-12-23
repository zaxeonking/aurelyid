package id.my.aurely.app.push

import id.my.aurely.app.appearance.AppearancePrefs
import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import id.my.aurely.app.R
import id.my.aurely.shared.push.PushPayload
import id.my.aurely.shared.push.PushPayloadParser
import id.my.aurely.shared.push.PushType

object PushNotifier {
    const val CH_ANNOUNCE = "mv_push_announcements"
    const val CH_TOGETHER = "mv_push_together"
    const val CH_CHAT = "mv_push_together_chat"
    const val CH_SHARE = "mv_push_share"
    const val CH_ARTIST = "mv_push_artist"
    const val CH_FRIENDS = "mv_push_friends"
    const val EXTRA_FRIEND = "id.my.aurely.app.extra.FRIEND"

    const val ACTION_OPEN_OFFICIAL = "id.my.aurely.app.OPEN_OFFICIAL"

    const val EXTRA_JOIN_ROOM = "id.my.aurely.app.extra.JOIN_ROOM"
    const val EXTRA_JOIN_TOKEN = "id.my.aurely.app.extra.JOIN_TOKEN"

    /** Rahasia lokal: MainActivity exported, jadi gabung otomatis hanya untuk intent dari notifikasi Aurely sendiri. */
    fun joinToken(context: android.content.Context): String {
        val prefs = context.getSharedPreferences("mv_join_guard", android.content.Context.MODE_PRIVATE)
        return prefs.getString("token", null) ?: java.util.UUID.randomUUID().toString().also { prefs.edit().putString("token", it).apply() }
    }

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
        make(CH_FRIENDS, R.string.friends_title, NotificationManager.IMPORTANCE_HIGH)
    }

    private fun channelOf(type: PushType): String =
        when (type) {
            PushType.Announcement -> CH_ANNOUNCE
            PushType.TogetherInvite -> CH_TOGETHER
            PushType.TogetherChat -> CH_CHAT
            PushType.ShareUpdated -> CH_SHARE
            PushType.ArtistRelease -> CH_ARTIST
            PushType.FriendRequest, PushType.FriendAccept, PushType.FriendReject, PushType.FriendMessage -> CH_FRIENDS
        }

    fun show(context: Context, payload: PushPayload, messageId: String?) {
        val friendFid = payload.route?.takeIf { it.startsWith(PushPayloadParser.FRIEND_ROUTE) }?.removePrefix(PushPayloadParser.FRIEND_ROUTE)
        val inboxKey = if (payload.type == PushType.TogetherChat || friendFid != null) payload.route ?: payload.type.wire else messageId ?: System.nanoTime().toString()
        id.my.aurely.app.notify.NotificationInbox.add(context, inboxKey, payload.title, payload.body, payload.route, payload.uid)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        ensureChannels(context)
        if (friendFid != null && payload.type == PushType.FriendMessage) {
            ChatNotification.incoming(context, friendFid, payload.title, payload.body)
            return
        }
        val notificationId = inboxKey.hashCode()
        val tap =
            if (payload.route == PushPayloadParser.OFFICIAL_ROUTE) {
                Intent(context, id.my.aurely.app.MainActivity::class.java)
                    .setAction(ACTION_OPEN_OFFICIAL)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            } else if (friendFid != null) {
                Intent(context, id.my.aurely.app.MainActivity::class.java)
                    .setAction("id.my.aurely.app.OPEN_FRIEND")
                    .putExtra(EXTRA_FRIEND, friendFid)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            } else {
                id.my.aurely.app.notify.NotificationInbox.detailIntent(context, inboxKey)
            }
        val pending = PendingIntent.getActivity(context, notificationId, tap, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val join =
            payload.room?.let { code ->
                val intent =
                    Intent(context, id.my.aurely.app.MainActivity::class.java)
                        .setAction("id.my.aurely.app.JOIN_ROOM")
                        .putExtra(EXTRA_JOIN_ROOM, code)
                        .putExtra(EXTRA_JOIN_TOKEN, joinToken(context))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                PendingIntent.getActivity(context, notificationId, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            }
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
                        PushType.TogetherChat, PushType.FriendMessage -> NotificationCompat.CATEGORY_MESSAGE
                        PushType.FriendRequest, PushType.FriendAccept, PushType.FriendReject -> NotificationCompat.CATEGORY_SOCIAL
                        else -> NotificationCompat.CATEGORY_RECOMMENDATION
                    },
                )
                .apply { if (join != null) addAction(0, context.getString(R.string.friends_join), join) }
                .build()
        context.getSystemService(NotificationManager::class.java)?.notify(payload.type.wire, notificationId, n)
    }
}
