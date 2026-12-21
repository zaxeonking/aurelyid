package com.musicverse.app.push

import android.app.ActivityManager
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.musicverse.app.MusicVerseApp
import com.musicverse.app.firebase.MusicVerseFirebase
import com.musicverse.shared.push.PushPayloadParser
import com.musicverse.shared.push.PushType

/**
 * Penerima FCM. Server HANYA mengirim pesan data-only (tanpa blok `notification`) supaya `onMessageReceived` selalu
 * jalan, juga saat app di latar belakang, dan tampilannya (kanal, ikon, rute) dikendalikan app.
 */
class MvMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        (application as? MusicVerseApp)?.pushRegistrar?.onNewToken(token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val payload = PushPayloadParser.parse(message.data) ?: return
        // Push khusus akun: buang bila akun yang masuk di perangkat ini berbeda (mis. token lama sisa akun sebelumnya).
        if (payload.uid != null) {
            val signedIn = runCatching { MusicVerseFirebase.auth.currentUser?.uid }.getOrNull()
            if (signedIn != payload.uid) return
        }
        // Chat room: server tidak tahu siapa yang sedang melihat layar, jadi app yang menahannya saat tampil di depan.
        // (Memutar musik lewat layanan latar = importance 125, BUKAN foreground 100, jadi tetap diberi tahu.)
        if (payload.type == PushType.TogetherChat && isAppInForeground()) return
        PushNotifier.show(applicationContext, payload, message.messageId)
    }

    private fun isAppInForeground(): Boolean {
        val info = ActivityManager.RunningAppProcessInfo()
        ActivityManager.getMyMemoryState(info)
        return info.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
    }
}
