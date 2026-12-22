package id.my.aurely.app.push

import android.app.ActivityManager
import android.app.NotificationManager
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import id.my.aurely.app.AurelyApp
import id.my.aurely.app.firebase.AurelyFirebase
import id.my.aurely.shared.push.PushPayloadParser
import id.my.aurely.shared.push.PushType

class MvMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        (application as? AurelyApp)?.pushRegistrar?.onNewToken(token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        if (message.data["type"] == "friend_retract") return retract(message.data)
        val payload = PushPayloadParser.parse(message.data) ?: return
        if (payload.uid != null) {
            val signedIn = runCatching { AurelyFirebase.auth.currentUser?.uid }.getOrNull()
            if (signedIn != payload.uid) return
        }
        val friend = payload.route?.takeIf { it.startsWith(PushPayloadParser.FRIEND_ROUTE) }?.removePrefix(PushPayloadParser.FRIEND_ROUTE)
        if (friend != null && (payload.type == PushType.FriendMessage || payload.room != null)) {
            id.my.aurely.app.friends.Friends.markDelivered(friend)
        }
        if (payload.type == PushType.TogetherChat) return
        val openFriend = id.my.aurely.app.friends.Friends.screen.value
        if (payload.type == PushType.FriendMessage && isAppInForeground() && payload.route == PushPayloadParser.FRIEND_ROUTE + openFriend) return
        val chatPush = payload.type == PushType.FriendMessage || payload.type == PushType.TogetherInvite
        if (chatPush && friend != null && id.my.aurely.app.friends.Friends.isMuted(applicationContext, friend)) return
        PushNotifier.show(applicationContext, payload, message.messageId)
    }

    private fun retract(data: Map<String, String>) {
        val signedIn = runCatching { AurelyFirebase.auth.currentUser?.uid }.getOrNull()
        if (data["uid"] != null && data["uid"] != signedIn) return
        val route = data["route"]?.takeIf { PushPayloadParser.isSafeRoute(it) && it.startsWith(PushPayloadParser.FRIEND_ROUTE) } ?: return
        val mid = data["mid"]?.takeIf { it.isNotEmpty() } ?: return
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
