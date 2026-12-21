package com.musicverse.app.playback

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Icon
import android.media.session.MediaSession
import android.os.Build
import com.musicverse.app.MainActivity
import com.musicverse.app.R
import com.musicverse.app.appearance.AppearancePrefs
import com.musicverse.shared.domain.player.service.NotificationButton
import com.musicverse.shared.domain.player.service.NotificationExtra
import com.musicverse.shared.domain.player.service.NowPlaying
import com.musicverse.shared.domain.player.service.notificationLayoutOf

/** Aksi yang dikirim tombol notifikasi ke [PlaybackService] (padanan `ACTION_*` legacy). */
internal object PlaybackActions {
    const val PLAY = "com.musicverse.app.action.PLAY"
    const val PAUSE = "com.musicverse.app.action.PAUSE"
    const val NEXT = "com.musicverse.app.action.NEXT"
    const val PREVIOUS = "com.musicverse.app.action.PREVIOUS"

    /** Tombol "Tutup": hentikan pemutar sepenuhnya. */
    const val DISMISS = "com.musicverse.app.action.DISMISS"

    /** Tombol tambahan: ganti mode ulang (mati -> 1x -> selamanya) dan suka / batal suka. */
    const val REPEAT = "com.musicverse.app.action.REPEAT"
    const val LIKE = "com.musicverse.app.action.LIKE"
    const val SHUFFLE = "com.musicverse.app.action.SHUFFLE"

    /**
     * Notifikasi disingkirkan sistem / digeser (`deleteIntent`). Beda dengan [DISMISS]: saat terhenti karena
     * gangguan, notifikasi dipasang lagi alih-alih menutup pemutar (lihat `shouldKeepAfterSwipe`).
     */
    const val SWIPED = "com.musicverse.app.action.SWIPED"
}

/**
 * Pembangun notifikasi media (Fase 12, irisan 12.5; D12-3: `Notification.MediaStyle` platform, seperti legacy).
 * Susunan tombol dari `notificationLayoutOf` (murni, dites); di sini hanya pemetaan ke API Android.
 */
internal class PlaybackNotifications(
    private val context: Context,
) {
    private val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
    private var defaultCoverBitmap: Bitmap? = null

    fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = manager ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        val channel =
            NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.playback_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            )
        channel.description = context.getString(R.string.playback_channel_description)
        channel.setShowBadge(false)
        channel.setSound(null, null)
        nm.createNotificationChannel(channel)
    }

    /** Sampul bawaan (vektor dirender ke bitmap sekali). */
    fun defaultCover(): Bitmap {
        defaultCoverBitmap?.let { return it }
        val bitmap = Bitmap.createBitmap(COVER_PX, COVER_PX, Bitmap.Config.ARGB_8888)
        context.getDrawable(R.drawable.notif_default_cover)?.let { drawable ->
            drawable.setBounds(0, 0, COVER_PX, COVER_PX)
            drawable.draw(Canvas(bitmap))
        }
        defaultCoverBitmap = bitmap
        return bitmap
    }

    fun artistLine(now: NowPlaying): String =
        when {
            !now.loading -> now.artist
            now.artist.isEmpty() -> context.getString(R.string.playback_loading)
            else -> context.getString(R.string.playback_loading_with_artist, now.artist)
        }

    fun notify(notification: Notification) {
        manager?.notify(NOTIFICATION_ID, notification)
    }

    fun cancel() {
        manager?.cancel(NOTIFICATION_ID)
    }

    fun build(
        now: NowPlaying,
        cover: Bitmap?,
        token: MediaSession.Token?,
        extras: List<NotificationExtra> = emptyList(),
    ): Notification {
        val builder =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Notification.Builder(context, CHANNEL_ID)
            } else {
                @Suppress("DEPRECATION")
                Notification.Builder(context)
            }

        val layout = notificationLayoutOf(now, extras)
        layout.buttons.forEach { builder.addAction(action(it, now)) }
        val style = Notification.MediaStyle().setShowActionsInCompactView(*layout.compact.toIntArray())
        if (token != null) style.setMediaSession(token)

        builder
            .setSmallIcon(R.drawable.ic_stat_musicverse)
            .setContentTitle(now.title.ifEmpty { context.getString(R.string.playback_default_title) })
            .setContentText(artistLine(now))
            .setSubText(now.album.ifEmpty { null })
            .setLargeIcon(cover ?: defaultCover())
            .setContentIntent(contentIntent())
            .setDeleteIntent(servicePendingIntent(PlaybackActions.SWIPED, REQUEST_SWIPED))
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setOngoing(true)
            .setStyle(style)
        // Aksen tema (ikut tema seperti ikon peluncur); tanpa nilai tersimpan, warna bawaan sistem.
        builder.setColor(AppearancePrefs.notificationColor(context))
        if (now.loading) {
            // Jeda antar lagu: bilah berjalan terus menggantikan bilah posisi.
            builder.setProgress(0, 0, true)
        } else if (now.durationMs > 0L) {
            builder.setProgress(now.durationMs.clampToInt(), now.positionMs.clampToInt(), false)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        }
        return builder.build()
    }

    private fun action(
        button: NotificationButton,
        now: NowPlaying,
    ): Notification.Action {
        val (icon, label, name, code) =
            when (button) {
                NotificationButton.Previous ->
                    ActionSpec(R.drawable.ic_media_previous, R.string.action_previous, PlaybackActions.PREVIOUS, 1)
                NotificationButton.Pause ->
                    ActionSpec(R.drawable.ic_media_pause, R.string.action_pause, PlaybackActions.PAUSE, 2)
                NotificationButton.Play ->
                    ActionSpec(R.drawable.ic_media_play, R.string.action_play, PlaybackActions.PLAY, 3)
                NotificationButton.Next ->
                    ActionSpec(R.drawable.ic_media_next, R.string.action_next, PlaybackActions.NEXT, 4)
                NotificationButton.Repeat -> {
                    val e = extraSpec(NotificationExtra.Repeat, now)
                    ActionSpec(e.icon, e.label, PlaybackActions.REPEAT, 7)
                }
                NotificationButton.Like -> {
                    val e = extraSpec(NotificationExtra.Like, now)
                    ActionSpec(e.icon, e.label, PlaybackActions.LIKE, 8)
                }
                NotificationButton.Shuffle -> {
                    val e = extraSpec(NotificationExtra.Shuffle, now)
                    ActionSpec(e.icon, e.label, PlaybackActions.SHUFFLE, 9)
                }
                NotificationButton.Close ->
                    ActionSpec(R.drawable.ic_media_close, R.string.action_close, PlaybackActions.DISMISS, 6)
            }
        return Notification.Action
            .Builder(Icon.createWithResource(context, icon), context.getString(label), servicePendingIntent(name, code))
            .build()
    }

    private data class ActionSpec(
        val icon: Int,
        val label: Int,
        val name: String,
        val requestCode: Int,
    )

    /** Tombol memakai `getService`: layanan sedang foreground, jadi aman dari batasan latar belakang **[K]**. */
    private fun servicePendingIntent(
        name: String,
        requestCode: Int,
    ): PendingIntent {
        val intent = Intent(context, PlaybackService::class.java).setAction(name)
        return PendingIntent.getService(context, requestCode, intent, PendingIntent.FLAG_UPDATE_CURRENT or IMMUTABLE)
    }

    private fun contentIntent(): PendingIntent? {
        val open = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return null
        open.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        // Fase 20: ketukan notifikasi membuka pemutar penuh (diproses `AppRoot` lewat `MainActivity.onNewIntent`).
        open.putExtra(MainActivity.EXTRA_OPEN_PLAYER, true)
        return PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_UPDATE_CURRENT or IMMUTABLE)
    }

    private fun Long.clampToInt(): Int = coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()

    companion object {
        const val CHANNEL_ID = "musicverse_playback"
        const val NOTIFICATION_ID = 4711

        private const val IMMUTABLE = PendingIntent.FLAG_IMMUTABLE
        private const val REQUEST_SWIPED = 5
        private const val COVER_PX = 512
    }
}
