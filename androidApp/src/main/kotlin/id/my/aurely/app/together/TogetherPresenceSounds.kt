package id.my.aurely.app.together

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import id.my.aurely.app.R
import id.my.aurely.shared.together.TogetherStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal class TogetherPresenceSounds(
    context: Context,
    private val model: TogetherModel,
) {
    private val app = context.applicationContext
    private var pool: SoundPool? = null
    private var joinId = 0
    private var leaveId = 0
    private val ready = HashSet<Int>()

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
                    if (left) play(leave = true) else if (joined) play(leave = false)
                }
                lastCode = status.code
                lastIds = ids
            }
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
