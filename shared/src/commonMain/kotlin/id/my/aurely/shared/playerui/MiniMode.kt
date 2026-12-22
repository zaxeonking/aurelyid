package id.my.aurely.shared.playerui

import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.data.dto.asObjectOrNull
import id.my.aurely.shared.data.dto.parseJsonText
import id.my.aurely.shared.data.dto.stringOrNull
import id.my.aurely.shared.data.storage.KeyValueStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

const val MINI_MODE_KEY: String = "aurely:miniPlayerMode"

const val SCROLL_NEAR_TOP_DP: Float = 160f

fun nextPageOffset(
    offsetPx: Float,
    consumedY: Float,
    availableY: Float,
): Float = if (availableY > 0f) 0f else (offsetPx - consumedY).coerceAtLeast(0f)

fun scrollDiscNext(
    current: Boolean,
    offsetPx: Float,
    nearTopPx: Float,
    moved: Boolean,
): Boolean =
    when {
        offsetPx <= nearTopPx -> false
        moved -> true
        else -> current
    }

data class MiniMode(
    val collapsed: Boolean = false,
    val side: MiniSide = MiniSide.Right,
)

fun parseMiniMode(raw: String?): MiniMode {
    if (raw == null) return MiniMode()
    val obj = (parseJsonText(raw) as? Outcome.Ok)?.value.asObjectOrNull() ?: return MiniMode()
    val collapsed = obj["collapsed"] as? JsonPrimitive
    return MiniMode(
        collapsed = collapsed != null && !collapsed.isString && collapsed.booleanOrNull == true,
        side = if (obj["side"].stringOrNull() == "left") MiniSide.Left else MiniSide.Right,
    )
}

fun encodeMiniMode(mode: MiniMode): String =
    buildJsonObject {
        put("collapsed", mode.collapsed)
        put("side", if (mode.side == MiniSide.Left) "left" else "right")
    }.toString()

class MiniModeController(
    private val store: KeyValueStore,
) {
    private val mutable = MutableStateFlow(MiniMode())
    val mode: StateFlow<MiniMode> get() = mutable

    suspend fun restore() {
        mutable.value = parseMiniMode(store.get(MINI_MODE_KEY))
    }

    suspend fun setCollapsed(collapsed: Boolean) = update(mutable.value.copy(collapsed = collapsed))

    suspend fun setSide(side: MiniSide) = update(mutable.value.copy(side = side))

    private suspend fun update(next: MiniMode) {
        if (next == mutable.value) return
        mutable.value = next
        store.set(MINI_MODE_KEY, encodeMiniMode(next))
    }
}

fun showMiniBubble(
    mode: MiniMode,
    keyboardOpen: Boolean,
): Boolean = mode.collapsed || keyboardOpen
