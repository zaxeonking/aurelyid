package id.my.aurely.app.push

import android.app.ActivityManager
import android.app.NotificationManager
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import id.my.aurely.app.AurelyApp
import id.my.aurely.app.firebase.AurelyFirebase
import id.my.aurely.shared.push.PushPayloadParser
import id.my.aurely.shared.push.PushType

/**
 * Penerima FCM. Server HANYA mengirim pesan data-only (tanpa blok `notification`) supaya `onMessageReceived` selalu
 * jalan, juga saat app di latar belakang, dan tampilannya (kanal, ikon, rute) dikendalikan app.
 */
class MvMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        (application as? AurelyApp)?.pushRegistrar?.onNewToken(token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        if (message.data["type"] == "friend_retract") return retract(message.data)
        val payload = PushPayloadParser.parse(message.data) ?: return
        // Push khusus akun: buang bila akun yang masuk di perangkat ini berbeda (mis. token lama sisa akun sebelumnya).
        if (payload.uid != null) {
            val signedIn = runCatching { AurelyFirebase.auth.currentUser?.uid }.getOrNull()
            if (signedIn != payload.uid) return
        }
        val friend = payload.route?.takeIf { it.startsWith(PushPayloadParser.FRIEND_ROUTE) }?.removePrefix(PushPayloadParser.FRIEND_ROUTE)
        if (friend != null && (payload.type == PushType.FriendMessage || payload.room != null)) {
            id.my.aurely.app.friends.Friends.markDelivered(friend)
        }
        // Chat room dan publik tidak memunculkan notifikasi (juga bila server lama masih mengirimnya).
        if (payload.type == PushType.TogetherChat) return
        // Chat teman yang sedang terbuka di layar tidak perlu notifikasi.
        val openFriend = id.my.aurely.app.friends.Friends.screen.value
        if (payload.type == PushType.FriendMessage && isAppInForeground() && payload.route == PushPayloadParser.FRIEND_ROUTE + openFriend) return
        // Teman yang di-mute: pesan dan ajakannya tidak memunculkan notifikasi.
        val chatPush = payload.type == PushType.FriendMessage || payload.type == PushType.TogetherInvite
        if (chatPush && friend != null && id.my.aurely.app.friends.Friends.isMuted(applicationContext, friend)) return
        PushNotifier.show(applicationContext, payload, message.messageId)
    }

    /** Cabut notifikasi pesan yang dihapus pengirim. Tidak menampilkan apa pun. */
    private fun retract(data: Map<String, String>) {
        val signedIn = runCatching { AurelyFirebase.auth.currentUser?.uid }.getOrNull()
        if (data["uid"] != null && data["uid"] != signedIn) return
        val route = data["route"]?.takeIf { PushPayloadParser.isSafeRoute(it) && it.startsWith(PushPayloadParser.FRIEND_ROUTE) } ?: return
        val mid = data["mid"]?.takeIf { it.isNotEmpty() } ?: return
        // Ajakan Dengar Bareng punya notifikasi sendiri (lihat PushNotifier.show).
        if (data["invite"] == "1") {
            getSystemService(NotificationManager::class.java)?.cancel(PushType.TogetherInvite.wire, route.hashCode())
        }
        ChatNotification.retract(applicationContext, route.removePrefix(PushPayloadParser.FRIEND_ROUTE), mid)
    }

    private fun isAppInForeground(): Boolean {
        val info = ActivityManager.RunningAppProcessInfo()
        ActivityManager.getMyMemoryState(info)
        return info.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
    }
}
