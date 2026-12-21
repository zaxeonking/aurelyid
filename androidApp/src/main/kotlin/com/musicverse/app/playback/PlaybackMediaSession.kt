package com.musicverse.app.playback

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.Bundle
import android.os.SystemClock
import com.musicverse.shared.domain.player.service.NotificationButton
import com.musicverse.shared.domain.player.service.NotificationExtra
import com.musicverse.shared.domain.player.service.NowPlaying
import com.musicverse.shared.domain.player.service.SessionAction
import com.musicverse.shared.domain.player.service.SessionPlaybackKind
import com.musicverse.shared.domain.player.service.notificationLayoutOf
import com.musicverse.shared.domain.player.service.sessionActionsOf
import com.musicverse.shared.domain.player.service.sessionKindOf
import com.musicverse.shared.domain.player.service.sessionSpeedOf

/**
 * `android.media.session.MediaSession` biasa (D12-3). Dimiliki layanan: dibuat saat layanan hidup, dilepas saat
 * berhenti. (Legacy memegangnya di `MediaSessionHolder` agar Android Auto bisa menyambung sebelum ada pemutaran;
 * itu urusan Fase 25.) Callback berjalan di thread utama = dispatcher coordinator (D12-5).
 */
internal class PlaybackMediaSession(
    context: Context,
    private val controls: Controls,
) {
    /** Perintah dari layar kunci / tombol media / headset / Bluetooth. */
    interface Controls {
        fun play()

        fun pause()

        fun stop()

        fun next()

        fun previous()

        fun seekTo(positionMs: Long)

        /** Ganti mode ulang (tombol tambahan). */
        fun repeat()

        /** Suka / batal suka lagu aktif (tombol tambahan). */
        fun like()

        /** Acak hidup / mati (tombol tambahan). */
        fun shuffle()
    }

    private val appContext = context.applicationContext
    private val session = MediaSession(appContext, SESSION_TAG)

    val token: MediaSession.Token get() = session.sessionToken

    /** Metadata terakhir yang dipasang; dipasang ulang hanya bila berubah (set ulang terus membuat bilah mental). */
    private var metaKey = ""
    private var metaArt: Bitmap? = null

    init {
        session.setCallback(
            object : MediaSession.Callback() {
                override fun onPlay() = controls.play()

                override fun onPause() = controls.pause()

                override fun onStop() = controls.stop()

                override fun onSkipToNext() = controls.next()

                override fun onSkipToPrevious() = controls.previous()

                override fun onSeekTo(pos: Long) = controls.seekTo(pos)

                override fun onCustomAction(
                    action: String,
                    extras: Bundle?,
                ) {
                    when (action) {
                        CUSTOM_REPEAT -> controls.repeat()
                        CUSTOM_LIKE -> controls.like()
                        CUSTOM_SHUFFLE -> controls.shuffle()
                    }
                }
            },
            Handler(Looper.getMainLooper()),
        )
        session.isActive = true
    }

    fun update(
        now: NowPlaying,
        artistLine: String,
        art: Bitmap,
        extras: List<NotificationExtra> = emptyList(),
    ) {
        val key = "${now.trackKey}\u0001${now.title}\u0001$artistLine\u0001${now.album}\u0001${now.durationMs}"
        if (key != metaKey || art !== metaArt) {
            val meta =
                MediaMetadata
                    .Builder()
                    .putString(MediaMetadata.METADATA_KEY_TITLE, now.title)
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, artistLine)
                    .putString(MediaMetadata.METADATA_KEY_ALBUM, now.album)
                    .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, art)
                    .putBitmap(MediaMetadata.METADATA_KEY_ART, art)
                    // Ikon tampilan = bitmap yang sama (tanpa alokasi baru); dipakai beberapa System UI untuk latar/thumbnail.
                    .putBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON, art)
            if (now.durationMs > 0L) meta.putLong(MediaMetadata.METADATA_KEY_DURATION, now.durationMs)
            session.setMetadata(meta.build())
            metaKey = key
            metaArt = art
        }
        pushState(now, extras)
    }

    private fun pushState(
        now: NowPlaying,
        extras: List<NotificationExtra>,
    ) {
        val builder = PlaybackState.Builder().setActions(actionMask(sessionActionsOf(now)))
        // Durasi diketahui: tandai terbuffer penuh (beberapa ROM menggambar bilah dari nilai ini) **[K]**.
        if (now.durationMs > 0L) builder.setBufferedPosition(now.durationMs)
        // Android 13+ menggambar tombol layar kunci / panel media dari aksi kustom sesi, bukan dari aksi notifikasi.
        // `playing = true`: tombol Tutup tidak ada di sesi, jadi jangan sampai menyita tempat Acak saat dijeda.
        notificationLayoutOf(now.copy(playing = true), extras).buttons.forEach { button ->
            val extra =
                when (button) {
                    NotificationButton.Repeat -> NotificationExtra.Repeat
                    NotificationButton.Like -> NotificationExtra.Like
                    NotificationButton.Shuffle -> NotificationExtra.Shuffle
                    else -> null
                } ?: return@forEach
            val spec = extraSpec(extra, now)
            val name =
                when (extra) {
                    NotificationExtra.Repeat -> CUSTOM_REPEAT
                    NotificationExtra.Like -> CUSTOM_LIKE
                    NotificationExtra.Shuffle -> CUSTOM_SHUFFLE
                }
            builder.addCustomAction(PlaybackState.CustomAction.Builder(name, appContext.getString(spec.label), spec.icon).build())
        }
        builder.setState(
            when (sessionKindOf(now)) {
                SessionPlaybackKind.None -> PlaybackState.STATE_NONE
                SessionPlaybackKind.Paused -> PlaybackState.STATE_PAUSED
                SessionPlaybackKind.Buffering -> PlaybackState.STATE_BUFFERING
                SessionPlaybackKind.Playing -> PlaybackState.STATE_PLAYING
            },
            now.positionMs,
            sessionSpeedOf(now),
            SystemClock.elapsedRealtime(),
        )
        session.setPlaybackState(builder.build())
    }

    fun release() {
        session.setCallback(null)
        session.isActive = false
        session.release()
    }

    private fun actionMask(actions: Set<SessionAction>): Long =
        actions.fold(0L) { mask, action ->
            mask or
                when (action) {
                    SessionAction.Play -> PlaybackState.ACTION_PLAY
                    SessionAction.Pause -> PlaybackState.ACTION_PAUSE
                    SessionAction.PlayPause -> PlaybackState.ACTION_PLAY_PAUSE
                    SessionAction.Stop -> PlaybackState.ACTION_STOP
                    SessionAction.SeekTo -> PlaybackState.ACTION_SEEK_TO
                    SessionAction.SkipToNext -> PlaybackState.ACTION_SKIP_TO_NEXT
                    SessionAction.SkipToPrevious -> PlaybackState.ACTION_SKIP_TO_PREVIOUS
                }
        }

    private companion object {
        const val SESSION_TAG = "MusicVerse"
        const val CUSTOM_REPEAT = "com.musicverse.app.session.REPEAT"
        const val CUSTOM_LIKE = "com.musicverse.app.session.LIKE"
        const val CUSTOM_SHUFFLE = "com.musicverse.app.session.SHUFFLE"
    }
}
