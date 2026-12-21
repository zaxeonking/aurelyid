package com.musicverse.app.together

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.Uri
import com.musicverse.app.MainActivity
import com.musicverse.app.MusicVerseApp
import com.musicverse.app.R
import com.musicverse.app.appearance.AppearancePrefs
import com.musicverse.shared.together.TogetherRole
import com.musicverse.shared.together.TogetherStatus
import com.musicverse.shared.together.TogetherSuggestion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Notifikasi sistem untuk host: (1) orang yang minta masuk room, (2) saran lagu dari tamu. Tiap permintaan = satu
 * notifikasi dengan tombol Terima/Tolak (gabung) atau Tambah/Tolak (saran) yang langsung menjawab tanpa membuka app.
 * Notifikasi dibuang otomatis begitu permintaan terjawab (di app, lewat notifikasi, atau room berakhir).
 * Izin notifikasi ditolak = diam. Ketukan badan notifikasi membuka halaman room (`musicverse://together`).
 */
internal class TogetherRequestNotifier(
    context: Context,
    private val model: TogetherModel,
) {
    private val app = context.applicationContext
    private val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    /** key permintaan ("j:<id>" / "s:<sid>") -> id notifikasi. Hanya diakses dari satu coroutine (thread utama). */
    private val shown = HashMap<String, Int>()
    private var nextId = ID_BASE

    fun start(scope: CoroutineScope) {
        scope.launch {
            combine(model.status, model.suggestions) { status, suggestions -> status to suggestions }
                .collect { (status, suggestions) -> sync(status, suggestions) }
        }
    }

    private fun sync(
        status: TogetherStatus,
        suggestions: List<TogetherSuggestion>,
    ) {
        val hostRoom = (status as? TogetherStatus.InRoom)?.takeIf { it.role == TogetherRole.Host }
        val wanted = LinkedHashMap<String, () -> Unit>()
        if (hostRoom != null) {
            hostRoom.requests.forEach { r -> wanted["j:${r.id}"] = { postJoin(r.id, r.name) } }
            suggestions.forEach { sg -> wanted["s:${sg.sid}"] = { postSuggestion(sg) } }
        }
        // Yang sudah terjawab / room berakhir: buang notifikasinya.
        val gone = shown.keys.filter { it !in wanted }
        gone.forEach { key -> shown.remove(key)?.let { nm.cancel(it) } }
        // Yang baru: kirim sekali.
        wanted.forEach { (key, post) ->
            if (key !in shown) {
                val id = nextId++
                if (nextId > ID_BASE + ID_SPAN) nextId = ID_BASE
                shown[key] = id
                post()
            }
        }
    }

    private fun idOf(key: String): Int = shown[key] ?: -1

    private fun postJoin(
        id: String,
        name: String,
    ) = notifyRequest(
        key = "j:$id",
        title = app.getString(R.string.together_notif_join_title, name),
        text = app.getString(R.string.together_notif_join_text),
        acceptLabel = R.string.together_accept,
        kind = TogetherRequestActionReceiver.KIND_JOIN,
        targetId = id,
    )

    private fun postSuggestion(sg: TogetherSuggestion) {
        val many = sg.tracks.size > 1
        val title =
            if (many) {
                app.getString(R.string.together_notif_suggest_many_title, sg.fromName, sg.tracks.size)
            } else {
                app.getString(R.string.together_notif_suggest_title, sg.fromName)
            }
        val text =
            if (many) {
                sg.label ?: sg.track.title
            } else {
                listOf(sg.track.title, sg.track.artist.ifBlank { null }).filterNotNull().joinToString(" - ")
            }
        notifyRequest(
            key = "s:${sg.sid}",
            title = title,
            text = text,
            acceptLabel = R.string.together_add,
            kind = TogetherRequestActionReceiver.KIND_SUGGEST,
            targetId = sg.sid,
        )
    }

    private fun notifyRequest(
        key: String,
        title: String,
        text: String,
        acceptLabel: Int,
        kind: String,
        targetId: String,
    ) {
        if (!nm.areNotificationsEnabled()) return
        val nid = idOf(key)
        if (nid < 0) return
        ensureChannel()
        val open =
            PendingIntent.getActivity(
                app,
                nid * 4,
                Intent(app, MainActivity::class.java)
                    .setAction(Intent.ACTION_VIEW)
                    .setData(Uri.parse(DEEP_LINK))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

        fun action(
            slot: Int,
            allow: Boolean,
            label: Int,
        ) = Notification.Action.Builder(
            Icon.createWithResource(app, R.drawable.ic_stat_musicverse),
            app.getString(label),
            PendingIntent.getBroadcast(
                app,
                nid * 4 + slot,
                Intent(app, TogetherRequestActionReceiver::class.java)
                    .setAction(TogetherRequestActionReceiver.ACTION)
                    .putExtra(TogetherRequestActionReceiver.EXTRA_KIND, kind)
                    .putExtra(TogetherRequestActionReceiver.EXTRA_ID, targetId)
                    .putExtra(TogetherRequestActionReceiver.EXTRA_ALLOW, allow)
                    .putExtra(TogetherRequestActionReceiver.EXTRA_NOTIFICATION, nid),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            ),
        ).build()

        val builder =
            Notification
                .Builder(app, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_musicverse)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(Notification.BigTextStyle().bigText(text))
                .setContentIntent(open)
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .setCategory(Notification.CATEGORY_SOCIAL)
                .addAction(action(1, true, acceptLabel))
                .addAction(action(2, false, R.string.together_deny))
        builder.setColor(AppearancePrefs.notificationColor(app))
        try {
            nm.notify(nid, builder.build())
        } catch (_: SecurityException) {
        }
    }

    private fun ensureChannel() {
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(CHANNEL_ID, app.getString(R.string.together_notif_channel), NotificationManager.IMPORTANCE_HIGH)
        channel.description = app.getString(R.string.together_notif_channel_desc)
        nm.createNotificationChannel(channel)
    }

    private companion object {
        const val CHANNEL_ID = "mv_together_requests"
        const val DEEP_LINK = "musicverse://together"
        const val ID_BASE = 9400
        const val ID_SPAN = 400
    }
}

/** Tombol Terima/Tambah/Tolak di notifikasi permintaan Listen Together: menjawab langsung lewat model, lalu menutup notifikasinya. */
class TogetherRequestActionReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        if (intent.action != ACTION) return
        val app = context.applicationContext as? MusicVerseApp ?: return
        val id = intent.getStringExtra(EXTRA_ID) ?: return
        val allow = intent.getBooleanExtra(EXTRA_ALLOW, false)
        // onReceive berjalan di thread utama, sama dengan thread model Together.
        when (intent.getStringExtra(EXTRA_KIND)) {
            KIND_JOIN -> app.togetherModel.decide(id, allow)
            KIND_SUGGEST -> app.togetherModel.answerSuggestion(id, allow)
            else -> return
        }
        val nid = intent.getIntExtra(EXTRA_NOTIFICATION, -1)
        if (nid >= 0) (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(nid)
    }

    companion object {
        const val ACTION = "com.musicverse.app.together.REQUEST_ANSWER"
        const val EXTRA_KIND = "kind"
        const val EXTRA_ID = "id"
        const val EXTRA_ALLOW = "allow"
        const val EXTRA_NOTIFICATION = "nid"
        const val KIND_JOIN = "join"
        const val KIND_SUGGEST = "suggest"
    }
}
