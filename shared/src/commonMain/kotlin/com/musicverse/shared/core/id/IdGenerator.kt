package com.musicverse.shared.core.id

import com.musicverse.shared.core.time.Clock
import kotlin.random.Random

/** Pembangkit ID unik (kontrak `05` §6). ID playlist/lagu pengguna memakainya (O1: skema ID legacy dipertahankan). */
interface IdGenerator {
    fun newId(): String
}

/**
 * Padanan `uid()` legacy (`myPlaylistStorage.ts`): waktu (basis 36) + penghitung (basis 36) + 4 karakter acak
 * (basis 36). Penghitung tidak dijaga lintas-thread; keunikan tetap terjaga oleh waktu dan bagian acak.
 */
class TimeBasedIdGenerator(
    private val clock: Clock,
    private val random: Random = Random.Default,
) : IdGenerator {
    private var counter = 0L

    override fun newId(): String {
        counter = (counter + 1) % COUNTER_MODULO
        val noise = random.nextLong(0L, NOISE_RANGE).toString(RADIX).padStart(NOISE_LENGTH, '0')
        return clock.nowMs().toString(RADIX) + counter.toString(RADIX) + noise
    }

    private companion object {
        const val RADIX = 36
        const val COUNTER_MODULO = 1_000_000L
        const val NOISE_LENGTH = 4
        const val NOISE_RANGE = 1_679_616L // 36^4
    }
}
