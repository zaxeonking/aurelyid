package com.musicverse.app.playback

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.os.Handler
import com.musicverse.app.MainActivity
import com.musicverse.app.R
import com.musicverse.app.appearance.AppearancePrefs
import com.musicverse.app.notify.LiveUpdate
import com.musicverse.shared.domain.player.service.NowPlaying

/**
 * Live Update "Memuat lagu…" (Android 16+): notifikasi terpisah dari notifikasi media (yang bergaya MediaStyle dan tidak
 * bisa dipromosikan), dipasang hanya saat lagu sedang dimuat dan dicabut begitu mulai bunyi. Muncul setelah
 * [SHOW_DELAY_MS] supaya pemuatan singkat tidak membuat chip berkedip. Di bawah API 36: tidak berbuat apa-apa.
 */
internal class LoadingLiveUpdate(
    private val context: Context,
    private val handler: Handler,
) {
    private val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
    private var shownKey: String? = null
    private var pending: Runnable? = null
    private var latest: NowPlaying? = null

    fun update(now: NowPlaying) {
        if (!LiveUpdate.usable) return
        if (!now.hasMedia || !now.loading) {
            clear()
            return
        }
        latest = now
        if (shownKey != null) {
            if (shownKey != now.trackKey) post(now) // pindah lagu saat masih memuat: judul ikut berganti
            return
        }
        if (pending != null) return
        val r =
            Runnable {
                pending = null
                latest?.let(::post)
            }
        pending = r
        handler.postDelayed(r, SHOW_DELAY_MS)
    }

    fun clear() {
        pending?.let(handler::removeCallbacks)
        pending = null
        latest = null
        if (shownKey != null) {
            manager?.cancel(NOTIFICATION_ID)
            shownKey = null
        }
    }

    private fun ensureChannel() {
        val nm = manager ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(CHANNEL_ID, context.getString(R.string.loading_live_channel), NotificationManager.IMPORTANCE_LOW)
        channel.setShowBadge(false)
        channel.setSound(null, null)
        nm.createNotificationChannel(channel)
    }

    private fun post(now: NowPlaying) {
        // Dipanggil dari Handler utama dan dari kolektor status pemutar: pengecualian apa pun di sini membuat aplikasi
        // berhenti (mis. ROM Android 16 yang menolak ProgressStyle/promosi). Chip "Memuat" hanya pemanis: gagal = matikan.
        try {
            postUnsafe(now)
        } catch (e: Throwable) {
            LiveUpdate.markBroken()
            pending = null
            android.util.Log.w("LoadingLiveUpdate", "Live Update notification failed; disabled", e)
        }
    }

    private fun postUnsafe(now: NowPlaying) {
        val nm = manager ?: return
        ensureChannel()
        val builder =
            Notification.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_musicverse)
                .setContentTitle(now.title.ifEmpty { context.getString(R.string.playback_loading) })
                .setContentText(if (now.artist.isEmpty()) context.getString(R.string.playback_loading) else context.getString(R.string.playback_loading_with_artist, now.artist))
                .setCategory(Notification.CATEGORY_PROGRESS)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
        builder.setColor(AppearancePrefs.notificationColor(context))
        context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
            it.putExtra(MainActivity.EXTRA_OPEN_PLAYER, true)
            builder.setContentIntent(PendingIntent.getActivity(context, 7, it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
        }
        LiveUpdate.applyProgress(builder, percent = null, chip = context.getString(R.string.loading_live_chip))
        nm.notify(NOTIFICATION_ID, builder.build())
        shownKey = now.trackKey
    }

    companion object {
        const val CHANNEL_ID = "musicverse_loading"
        const val NOTIFICATION_ID = 4712
        const val SHOW_DELAY_MS = 600L
    }
}
