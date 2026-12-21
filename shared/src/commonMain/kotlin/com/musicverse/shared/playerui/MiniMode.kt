package com.musicverse.shared.playerui

import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.data.dto.asObjectOrNull
import com.musicverse.shared.data.dto.parseJsonText
import com.musicverse.shared.data.dto.stringOrNull
import com.musicverse.shared.data.storage.KeyValueStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Kunci SAMA dengan legacy `useMiniPlayerMode.ts` supaya hasil impor terbaca (teks JSON `{collapsed, side}`). */
const val MINI_MODE_KEY: String = "musicverse:miniPlayerMode"

/**
 * Disc sementara karena gulir: begitu halaman digulir menjauh dari atas, kartu jadi disc dan TETAP disc (tidak kembali
 * saat gulir berhenti) sampai halaman hampir sampai atas (jarak <= [SCROLL_NEAR_TOP_DP]). Pengguna yang mengetuk disc
 * (kartu dibuka sendiri) dibiarkan; gulir berikutnya mengubahnya jadi disc lagi.
 */
const val SCROLL_NEAR_TOP_DP: Float = 160f

/**
 * Perkiraan jarak gulir dari atas (px) dari aliran nested-scroll. [consumedY] negatif = isi bergerak maju (menjauh dari
 * atas). [availableY] > 0 sesudah anak = tarikan ke atas mentok, jadi pasti di atas (0; koreksi bila perkiraan melenceng).
 */
fun nextPageOffset(
    offsetPx: Float,
    consumedY: Float,
    availableY: Float,
): Float = if (availableY > 0f) 0f else (offsetPx - consumedY).coerceAtLeast(0f)

/** Keputusan disc-gulir: dekat atas = kartu; di bawah itu, setiap gerakan gulir = disc; diam = tetap seperti sekarang. */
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

/** Mode mini player: kartu penuh atau gelembung ("piringan hitam"), dan sisi tempat gelembung menempel. */
data class MiniMode(
    val collapsed: Boolean = false,
    val side: MiniSide = MiniSide.Right,
)

/** `load()` legacy: hanya `collapsed === true` yang menggulung; sisi selain `'left'` = kanan; rusak = bawaan. */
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

/**
 * Mode mini player global: dimuat sekali, ditulis tiap berubah. Gagal menulis tidak fatal (pilihan tetap berlaku
 * selama sesi), seperti legacy.
 */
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

/**
 * Gelembung sementara karena papan ketik terbuka (PAR-MINI-04): tidak disimpan, jadi saat papan ketik hilang kartu
 * kembali bila itulah pilihan pengguna.
 */
fun showMiniBubble(
    mode: MiniMode,
    keyboardOpen: Boolean,
): Boolean = mode.collapsed || keyboardOpen
