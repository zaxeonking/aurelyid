package com.musicverse.app.together

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.musicverse.app.R
import com.musicverse.shared.together.TogetherStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Bunyi singkat saat ada anggota yang MASUK (dua nada naik) atau KELUAR (dua nada turun) room, mirip Discord.
 * Dipicu dari perbedaan daftar anggota di [TogetherStatus.InRoom]; diri sendiri tidak dibunyikan, dan state pertama
 * saat kita baru masuk (daftar yang sudah ada) juga tidak. Memakai [SoundPool] dengan usage MEDIA: TIDAK meminta
 * fokus audio, jadi musik tidak terpotong/mengecil, dan mengikuti volume MEDIA (sama dengan musik). Usage sonifikasi
 * sebelumnya mengikuti volume "sistem" yang sering 0 / senyap, sehingga tidak terdengar.
 * Thread utama.
 */
internal class TogetherPresenceSounds(
    context: Context,
    private val model: TogetherModel,
) {
    private val app = context.applicationContext
    private var pool: SoundPool? = null
    private var joinId = 0
    private var leaveId = 0
    private val ready = HashSet<Int>()

    /** Kode room + id anggota pada state terakhir; null = belum di room (state berikutnya dianggap awal, tanpa bunyi). */
    private var lastCode: String? = null
    private var lastIds: Set<String>? = null

    fun start(scope: CoroutineScope) {
        scope.launch { model.status.collect { onStatus(it) } }
    }

    private fun onStatus(status: TogetherStatus) {
        when (status) {
            is TogetherStatus.InRoom -> {
                val ids = status.members.map { it.id }.filter { it != status.you }.toSet()
                val previous = lastIds
                if (previous != null && lastCode == status.code) {
                    val joined = ids.any { it !in previous }
                    val left = previous.any { it !in ids }
                    // Dua-duanya sekaligus (jarang): bunyi "keluar" saja supaya tidak bertumpuk.
                    if (left) play(leave = true) else if (joined) play(leave = false)
                }
                lastCode = status.code
                lastIds = ids
            }
            // Menyambung ulang: daftar anggota dipertahankan; setelah tersambung, selisihnya yang dibunyikan.
            is TogetherStatus.Reconnecting -> Unit
            else -> {
                lastCode = null
                lastIds = null
            }
        }
    }

    private fun play(leave: Boolean) {
        val sp = ensurePool()
        val id = if (leave) leaveId else joinId
        if (id in ready) sp.play(id, VOLUME, VOLUME, 1, 0, 1f) else android.util.Log.w("TogetherSounds", "belum siap, bunyi dilewati leave=$leave")
    }

    private fun ensurePool(): SoundPool {
        pool?.let { return it }
        val sp =
            SoundPool
                .Builder()
                .setMaxStreams(2)
                .setAudioAttributes(
                    AudioAttributes
                        .Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                ).build()
        sp.setOnLoadCompleteListener { _, sampleId, status ->
            if (status == 0) ready += sampleId else android.util.Log.w("TogetherSounds", "load gagal id=$sampleId status=$status")
        }
        joinId = sp.load(app, R.raw.together_join, 1)
        leaveId = sp.load(app, R.raw.together_leave, 1)
        pool = sp
        return sp
    }

    private companion object {
        const val VOLUME = 0.7f
    }
}
