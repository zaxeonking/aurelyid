package id.my.aurely.app.push

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Shader
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.graphics.drawable.IconCompat
import id.my.aurely.app.MainActivity
import id.my.aurely.app.R
import id.my.aurely.app.appearance.AppearancePrefs
import id.my.aurely.app.friends.Friends
import id.my.aurely.app.notify.NotificationInbox
import id.my.aurely.shared.push.PushPayloadParser
import id.my.aurely.shared.push.PushType
import java.net.URL
import kotlin.concurrent.thread
import org.json.JSONArray
import org.json.JSONObject

/** Notifikasi chat teman ala WhatsApp: satu notifikasi per teman, pesan menumpuk, bisa dibalas langsung. */
object ChatNotification {
    private const val STORE = "mv_chat_notif"
    private const val MAX_LINES = 8
    private val tag = PushType.FriendMessage.wire

    private fun idOf(fid: String) = (PushPayloadParser.FRIEND_ROUTE + fid).hashCode()

    private fun store(context: Context) = context.getSharedPreferences(STORE, Context.MODE_PRIVATE)

    private fun load(context: Context, fid: String): MutableList<JSONObject> =
        runCatching {
            val a = JSONArray(store(context).getString(fid, null) ?: "[]")
            MutableList(a.length()) { a.getJSONObject(it) }
        }.getOrDefault(mutableListOf())

    private fun save(context: Context, fid: String, lines: List<JSONObject>) {
        store(context).edit().putString(fid, JSONArray(lines.takeLast(MAX_LINES)).toString()).apply()
    }

    private fun line(key: String, mine: Boolean, text: String, at: Long) =
        JSONObject().put("key", key).put("me", mine).put("text", text).put("at", at)

    /** Memblokir (jaringan): dipanggil dari penerima push. */
    @Synchronized
    fun incoming(context: Context, fid: String, fallbackName: String, fallbackText: String) {
        val lines = load(context, fid)
        val known = lines.map { it.optString("key") }.toHashSet()
        val fresh = Friends.unreadFrom(fid)
        if (fresh.isEmpty()) {
            val now = System.currentTimeMillis()
            lines.add(line("push$now", false, fallbackText, now))
        } else {
            fresh.filter { it.first !in known }.forEach { lines.add(line(it.first, false, it.second, it.third)) }
        }
        save(context, fid, lines)
        val (name, photo) = Friends.senderInfo(fid)
        val prefs = store(context)
        prefs.edit().putString("name_$fid", name ?: fallbackName).putString("photo_$fid", photo).apply()
        post(context, fid, alert = true)
    }

    @Synchronized
    fun replied(context: Context, fid: String, text: String, sent: Boolean) {
        val lines = load(context, fid)
        val shown = if (sent) text else text + "\n" + context.getString(R.string.friends_reply_failed)
        val now = System.currentTimeMillis()
        lines.add(line("me$now", true, shown, now))
        save(context, fid, lines)
        post(context, fid, alert = false)
    }

    /**
     * Pesan [mid] dihapus pengirimnya: buang barisnya dari notifikasi (dan halaman Notifikasi). Memblokir (jaringan).
     * Baris cadangan "push..." tidak punya ID pesan, jadi ikut dibuang lalu diisi ulang dari pesan yang masih ada.
     */
    @Synchronized
    fun retract(context: Context, fid: String, mid: String) {
        val before = load(context, fid)
        val (removed, lines) = before.partition { it.optString("key") == mid || it.optString("key").startsWith("push") }
        val kept = lines.toMutableList()
        if (removed.isNotEmpty()) {
            val known = kept.map { it.optString("key") }.toHashSet()
            Friends.unreadFrom(fid)
                .filter { it.first != mid && it.first !in known }
                .forEach { kept.add(line(it.first, false, it.second, it.third)) }
            kept.sortBy { it.optLong("at") }
        }
        val last = kept.lastOrNull { !it.optBoolean("me") }
        NotificationInbox.retract(
            context,
            PushPayloadParser.FRIEND_ROUTE + fid,
            last?.optString("text"),
            removed.map { it.optString("text") }.toSet(),
        )
        if (removed.isEmpty()) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val showing = nm.activeNotifications.any { it.tag == tag && it.id == idOf(fid) }
        if (last == null) {
            dismiss(context, fid)
        } else {
            save(context, fid, kept)
            // Hanya perbarui yang masih tampil; jangan memunculkan lagi notifikasi yang sudah ditutup.
            if (showing) post(context, fid, alert = false)
        }
    }

    fun dismiss(context: Context, fid: String) {
        forget(context, fid)
        context.getSystemService(NotificationManager::class.java)?.cancel(tag, idOf(fid))
    }

    fun forget(context: Context, fid: String) {
        store(context).edit().remove(fid).apply()
    }

    private fun post(context: Context, fid: String, alert: Boolean) {
        val prefs = store(context)
        val name = prefs.getString("name_$fid", null)?.takeIf { it.isNotBlank() } ?: fid
        val face = prefs.getString("photo_$fid", null)?.let(::avatar)
        val friend = Person.Builder().setName(name).setKey(fid).apply { face?.let { setIcon(IconCompat.createWithBitmap(it)) } }.build()
        val me = Person.Builder().setName(context.getString(R.string.friends_me)).build()
        val style = NotificationCompat.MessagingStyle(me)
        load(context, fid).forEach {
            // Pengirim null = pesan milik sendiri.
            val from: Person? = if (it.optBoolean("me")) null else friend
            style.addMessage(it.optString("text"), it.optLong("at"), from)
        }
        val open =
            Intent(context, MainActivity::class.java)
                .setAction("id.my.aurely.app.OPEN_FRIEND")
                .putExtra(PushNotifier.EXTRA_FRIEND, fid)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        // RemoteInput butuh PendingIntent yang boleh diisi sistem.
        val mutable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        val input = RemoteInput.Builder(ChatNotificationReceiver.KEY_TEXT).setLabel(context.getString(R.string.friends_reply_action)).build()
        val reply =
            NotificationCompat.Action.Builder(0, context.getString(R.string.friends_reply_action), broadcast(context, fid, ChatNotificationReceiver.REPLY, mutable))
                .addRemoteInput(input)
                .setAllowGeneratedReplies(false)
                .build()
        val n =
            NotificationCompat.Builder(context, PushNotifier.CH_FRIENDS)
                .setSmallIcon(R.drawable.ic_stat_aurely)
                .setColor(AppearancePrefs.notificationColor(context))
                .setStyle(style)
                .setLargeIcon(face)
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .setContentIntent(PendingIntent.getActivity(context, idOf(fid), open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
                .setDeleteIntent(broadcast(context, fid, ChatNotificationReceiver.SWIPED, PendingIntent.FLAG_IMMUTABLE))
                .setAutoCancel(true)
                .setOnlyAlertOnce(!alert)
                .addAction(reply)
                .addAction(0, context.getString(R.string.friends_mark_read), broadcast(context, fid, ChatNotificationReceiver.READ, PendingIntent.FLAG_IMMUTABLE))
                .addAction(0, context.getString(R.string.friends_mute_action), broadcast(context, fid, ChatNotificationReceiver.MUTE, PendingIntent.FLAG_IMMUTABLE))
                .build()
        context.getSystemService(NotificationManager::class.java)?.notify(tag, idOf(fid), n)
    }

    private fun broadcast(context: Context, fid: String, action: String, flag: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            idOf(fid),
            Intent(context, ChatNotificationReceiver::class.java).setAction(action).putExtra(ChatNotificationReceiver.EXTRA_FID, fid),
            PendingIntent.FLAG_UPDATE_CURRENT or flag,
        )

    /** Foto bulat; null bila gagal diunduh. */
    private fun avatar(url: String): Bitmap? =
        runCatching {
            val connection = URL(url).openConnection().apply {
                connectTimeout = 3_000
                readTimeout = 3_000
            }
            val raw = connection.getInputStream().use(BitmapFactory::decodeStream) ?: return null
            val side = minOf(raw.width, raw.height)
            val square = Bitmap.createBitmap(raw, (raw.width - side) / 2, (raw.height - side) / 2, side, side)
            val out = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = BitmapShader(square, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
            Canvas(out).drawCircle(side / 2f, side / 2f, side / 2f, paint)
            Bitmap.createScaledBitmap(out, 128, 128, true)
        }.getOrNull()
}

/** Tombol di notifikasi chat: Balas, Tandai dibaca, Senyapkan, dan notifikasi yang digeser. */
class ChatNotificationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val fid = intent.getStringExtra(EXTRA_FID) ?: return
        val action = intent.action
        if (action == SWIPED) return ChatNotification.forget(context, fid)
        val text = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(KEY_TEXT)?.toString()?.trim().orEmpty()
        if (action == REPLY && text.isEmpty()) return
        val app = context.applicationContext
        val result = goAsync()
        thread {
            try {
                when (action) {
                    REPLY -> {
                        val sent = Friends.replyFromNotification(fid, text)
                        ChatNotification.replied(app, fid, text, sent)
                        // Beri waktu permintaan notifikasi ke teman berangkat.
                        if (sent) Thread.sleep(1_500L)
                    }
                    READ -> {
                        ChatNotification.dismiss(app, fid)
                        Friends.markReadFromNotification(fid)
                    }
                    MUTE -> {
                        Friends.muteFromNotification(app, fid)
                        ChatNotification.dismiss(app, fid)
                    }
                }
            } finally {
                result.finish()
            }
        }
    }

    companion object {
        const val REPLY = "id.my.aurely.app.CHAT_REPLY"
        const val READ = "id.my.aurely.app.CHAT_READ"
        const val MUTE = "id.my.aurely.app.CHAT_MUTE"
        const val SWIPED = "id.my.aurely.app.CHAT_SWIPED"
        const val KEY_TEXT = "reply"
        const val EXTRA_FID = "fid"
    }
}
