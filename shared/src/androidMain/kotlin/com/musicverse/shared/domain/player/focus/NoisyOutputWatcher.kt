package com.musicverse.shared.domain.player.focus

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager

/**
 * Pengawas "output audio menjadi berisik" (headset dicabut, Bluetooth putus), Fase 12, 12.4. Menggantikan
 * `setHandleAudioBecomingNoisy(true)` ExoPlayer legacy (mesin sekarang `false`, D12-2). [onNoisy] harus mengirim
 * `SystemEvent.BecameNoisy`: mesin Fase 11 menjeda dan TIDAK lanjut otomatis **[K]**.
 *
 * Dipasang saat layanan hidup ([start]) dan dilepas saat berhenti ([stop]); mesin mengabaikan `BecameNoisy`
 * bila tidak sedang memutar, jadi tidak perlu dipasang-lepas mengikuti status. Receiver terdaftar lewat konteks
 * aplikasi; broadcast ini dilindungi sistem sehingga flag ekspor tidak dipakai **[I]** (belum diuji di Android 14+).
 * Receiver dipanggil di thread utama = dispatcher pemilik coordinator (D12-5).
 */
class NoisyOutputWatcher(
    context: Context,
    private val onNoisy: () -> Unit,
) {
    private val appContext: Context = context.applicationContext
    private var receiver: BroadcastReceiver? = null

    val isStarted: Boolean get() = receiver != null

    fun start() {
        if (receiver != null) return
        val r =
            object : BroadcastReceiver() {
                override fun onReceive(
                    context: Context?,
                    intent: Intent?,
                ) {
                    if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) onNoisy()
                }
            }
        appContext.registerReceiver(r, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
        receiver = r
    }

    fun stop() {
        val r = receiver ?: return
        receiver = null
        try {
            appContext.unregisterReceiver(r)
        } catch (e: IllegalArgumentException) {
            // sudah terlepas
        }
    }
}
