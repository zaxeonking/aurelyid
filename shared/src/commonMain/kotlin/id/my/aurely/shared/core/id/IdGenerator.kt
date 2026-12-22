package id.my.aurely.shared.core.id

import id.my.aurely.shared.core.time.Clock
import kotlin.random.Random

interface IdGenerator {
    fun newId(): String
}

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
        const val NOISE_RANGE = 1_679_616L
    }
}
