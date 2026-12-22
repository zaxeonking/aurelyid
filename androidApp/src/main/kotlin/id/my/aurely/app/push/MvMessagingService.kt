package id.my.aurely.app.push

import android.app.ActivityManager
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
        // Chat room: server tidak tahu siapa yang sedang melihat layar, jadi app yang menahannya saat tampil di depan.
        // (Memutar musik lewat layanan latar = importance 125, BUKAN foreground 100, jadi tetap diberi tahu.)
        if (payload.type == PushType.TogetherChat && isAppInForeground()) return
        // Chat teman yang sedang terbuka di layar tidak perlu notifikasi.
        val openFriend = id.my.aurely.app.friends.Friends.screen.value
        if (payload.type == PushType.FriendMessage && isAppInForeground() && payload.route == PushPayloadParser.FRIEND_ROUTE + openFriend) return
        // Teman yang di-mute: pesan dan ajakannya tidak memunculkan notifikasi.
        val chatPush = payload.type == PushType.FriendMessage || payload.type == PushType.TogetherInvite
        if (chatPush && friend != null && id.my.aurely.app.friends.Friends.isMuted(applicationContext, friend)) return
        PushNotifier.show(applicationContext, payload, message.messageId)
    }

    private fun isAppInForeground(): Boolean {
        val info = ActivityManager.RunningAppProcessInfo()
        ActivityManager.getMyMemoryState(info)
        return info.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
    }
}
