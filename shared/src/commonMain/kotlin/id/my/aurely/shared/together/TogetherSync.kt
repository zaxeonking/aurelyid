package id.my.aurely.shared.together

const val SYNC_IGNORE_DRIFT_MS: Long = 750L

const val SYNC_MIN_CORRECTION_GAP_MS: Long = 10_000L

fun targetPositionMs(
    state: TogetherState,
    serverNowMs: Long,
): Long {
    var pos = state.posMs.coerceAtLeast(0)
    val stamped = stampOf(state)
    if (state.playing && stamped != null) pos += (serverNowMs - stamped).coerceAtLeast(0)
    val durationMs = state.track?.durationSeconds?.let { it * 1_000L }
    if (durationMs != null && durationMs > 0) pos = pos.coerceAtMost(durationMs)
    return pos
}

const val HOST_STAMP_MAX_AGE_MS: Long = 3_000L

fun stampOf(state: TogetherState): Long? {
    val received = state.serverMs ?: return null
    val host = state.hostMs ?: return received
    return if (host <= received && received - host <= HOST_STAMP_MAX_AGE_MS) host else received
}

fun acceptSeq(
    lastSeq: Long?,
    newSeq: Long,
): Boolean = lastSeq == null || newSeq > lastSeq

sealed interface SyncDecision {
    data object InSync : SyncDecision

    data object Wait : SyncDecision

    data class Seek(
        val toMs: Long,
    ) : SyncDecision
}

class DriftCorrector(
    private val ignoreBelowMs: Long = SYNC_IGNORE_DRIFT_MS,
    private val minGapMs: Long = SYNC_MIN_CORRECTION_GAP_MS,
) {
    private var lastCorrectionAt: Long? = null

    fun decide(
        localPosMs: Long,
        targetMs: Long,
        nowMonoMs: Long,
        immediate: Boolean = false,
        thresholdMs: Long? = null,
    ): SyncDecision {
        val drift = localPosMs - targetMs
        val magnitude = if (drift < 0) -drift else drift
        if (magnitude < (thresholdMs ?: ignoreBelowMs)) return SyncDecision.InSync
        val last = lastCorrectionAt
        if (!immediate && last != null && nowMonoMs - last < minGapMs) return SyncDecision.Wait
        lastCorrectionAt = nowMonoMs
        return SyncDecision.Seek(targetMs)
    }

    fun reset() {
        lastCorrectionAt = null
    }
}

enum class GuestStep {
    Stop,

    LoadTrack,
    Pause,
    Resume,

    SeekCheck,

    UpdateQueue,
}

fun guestStepsFor(
    prev: TogetherState?,
    next: TogetherState,
): List<GuestStep> {
    val track = next.track
    if (track == null) return if (prev?.track != null) listOf(GuestStep.Stop) else emptyList()
    val before = prev ?: return listOf(GuestStep.LoadTrack)
    if (before.track?.id != track.id) return listOf(GuestStep.LoadTrack)
    val steps = ArrayList<GuestStep>(3)
    val wasPlaying = before.playing
    when {
        wasPlaying && !next.playing -> {
            steps += GuestStep.Pause
            steps += GuestStep.SeekCheck
        }
        !wasPlaying && next.playing -> {
            steps += GuestStep.SeekCheck
            steps += GuestStep.Resume
        }
        else -> steps += GuestStep.SeekCheck
    }
    val nextQueue = next.queue
    if (nextQueue != null && nextQueue.map { it.id } != before.queue?.map { it.id }) steps += GuestStep.UpdateQueue
    return steps
}

const val SYNC_NUDGE_START_MS: Long = 50L

const val SYNC_NUDGE_STOP_MS: Long = 20L

const val SYNC_NUDGE_MAX: Float = 0.015f

const val SYNC_NUDGE_GAIN_MS: Float = 15_000f

const val SYNC_NUDGE_QUANT: Float = 0.0025f

class DriftNudger(
    private val startMs: Long = SYNC_NUDGE_START_MS,
    private val stopMs: Long = SYNC_NUDGE_STOP_MS,
    private val seekAtMs: Long = SYNC_IGNORE_DRIFT_MS,
) {
    private var active = false

    fun factorFor(driftMs: Long): Float {
        val magnitude = if (driftMs < 0) -driftMs else driftMs
        if (magnitude >= seekAtMs) {
            active = false
            return 1f
        }
        active = if (active) magnitude >= stopMs else magnitude >= startMs
        if (!active) return 1f
        val raw = (magnitude / SYNC_NUDGE_GAIN_MS).coerceAtMost(SYNC_NUDGE_MAX)
        val steps = kotlin.math.round(raw / SYNC_NUDGE_QUANT).coerceAtLeast(1f)
        val delta = (steps * SYNC_NUDGE_QUANT).coerceAtMost(SYNC_NUDGE_MAX)
        return if (driftMs > 0) 1f - delta else 1f + delta
    }

    fun reset() {
        active = false
    }
}

fun autoResyncDelayMs(
    attempts: Int,
    baseMs: Long,
    maxMs: Long = 16_000L,
): Long = (baseMs shl attempts.coerceIn(0, 4)).coerceAtMost(maxMs)
