package id.my.aurely.shared.domain.player

import id.my.aurely.shared.data.storage.KeyValueStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.roundToInt

val SPEED_OPTIONS: List<Float> = listOf(0.75f, 0.9f, 1f, 1.1f, 1.25f, 1.5f, 2f)

const val SPEED_MIN: Float = 0.5f
const val SPEED_MAX: Float = 2f
const val SPEED_NORMAL: Float = 1f

const val SPEED_KEY: String = "mv2:speed:v1"

fun clampSpeed(value: Float): Float = if (value.isFinite()) value.coerceIn(SPEED_MIN, SPEED_MAX) else SPEED_NORMAL

fun speedLabel(value: Float): String {
    val hundredths = (value * 100f).roundToInt()
    val whole = hundredths / 100
    val frac = hundredths % 100
    val text =
        when {
            frac == 0 -> "$whole"
            frac % 10 == 0 -> "$whole.${frac / 10}"
            else -> "$whole.${frac.toString().padStart(2, '0')}"
        }
    return "${text}x"
}

class PlaybackSpeedController(
    private val store: KeyValueStore,
    private val apply: (Float) -> Unit,
) {
    private val mutableSpeed = MutableStateFlow(SPEED_NORMAL)
    val speed: StateFlow<Float> get() = mutableSpeed

    suspend fun restore() {
        val saved = store.get(SPEED_KEY)?.toFloatOrNull()
        val value = if (saved == null) SPEED_NORMAL else clampSpeed(saved)
        mutableSpeed.value = value
        apply(value)
    }

    suspend fun set(value: Float) {
        val next = clampSpeed(value)
        if (next == mutableSpeed.value) return
        mutableSpeed.value = next
        apply(next)
        store.set(SPEED_KEY, next.toString())
    }
}
