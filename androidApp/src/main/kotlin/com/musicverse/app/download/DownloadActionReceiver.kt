package com.musicverse.app.download

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.musicverse.app.MusicVerseApp
import com.musicverse.shared.domain.download.QueueAction
import kotlinx.coroutines.launch

/**
 * Tombol Jeda/Lanjutkan di notifikasi. Proses mungkin baru dihidupkan (notifikasi ringkasan bertahan setelah proses
 * mati): `start()` memulihkan antrean dulu (idempoten), baru aksinya dikirim.
 */
class DownloadActionReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val action =
            when (intent.action) {
                ACTION_PAUSE -> QueueAction.Pause
                ACTION_RESUME -> QueueAction.Resume
                else -> return
            }
        val app = context.applicationContext as MusicVerseApp
        val pending = goAsync()
        app.downloadScope.launch {
            try {
                app.downloadController.start()
                app.downloadController.dispatch(action)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_PAUSE = "com.musicverse.app.download.PAUSE"
        const val ACTION_RESUME = "com.musicverse.app.download.RESUME"
    }
}
