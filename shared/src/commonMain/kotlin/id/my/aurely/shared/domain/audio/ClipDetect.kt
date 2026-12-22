package id.my.aurely.shared.domain.audio

import id.my.aurely.shared.core.text.jsRound
import kotlin.math.abs
import kotlin.math.max

const val CLIP_MAX_S: Double = 35.0

const val CLIP_MIN_GAP_S: Double = 20.0

const val CLIP_MAX_RATIO: Double = 0.6
const val CLIP_FAR_GAP_S: Double = 45.0

const val STRICT_DIFF_S: Double = 1.5

const val STRICT_DIFF_RATIO: Double = 0.0

const val STRICT_MIN_UNKNOWN_S: Double = 60.0

private const val FIT_HALF_S = 5.0

private fun usable(value: Double): Boolean = value.isFinite() && value > 0.0

fun isLikelyClip(
    actual: Double?,
    expected: Double?,
): Boolean {
    if (actual == null || expected == null) return false
    if (!actual.isFinite() || actual <= 0.0) return false
    val gap = expected - actual
    if (actual <= CLIP_MAX_S && gap >= CLIP_MIN_GAP_S) return true
    if (actual < expected * CLIP_MAX_RATIO && gap >= CLIP_FAR_GAP_S) return true
    return strictDurationProblem(actual, expected) != null
}

fun durationFit(
    actual: Double?,
    expected: Double?,
): Double? {
    if (actual == null || expected == null || !usable(actual) || !usable(expected)) return null
    val diff = abs(actual - expected)
    return when {
        diff <= STRICT_DIFF_S -> 1.0
        diff <= FIT_HALF_S -> 0.5
        else -> 0.0
    }
}

fun strictDurationProblem(
    actual: Double?,
    expected: Double?,
): String? {
    if (actual == null || !actual.isFinite() || actual <= 0.0) return "The file duration cannot be read."
    if (expected == null || !expected.isFinite() || expected <= 0.0) {
        if (actual > STRICT_MIN_UNKNOWN_S) return null
        return "The file is only ${jsRound(actual)} s long, likely a preview clip."
    }
    val diff = abs(actual - expected)
    val tolerance = max(STRICT_DIFF_S, expected * STRICT_DIFF_RATIO)
    if (diff <= tolerance) return null
    return "Audio length (${jsRound(actual)} s) differs by ${jsRound(diff)} s from the playlist song " +
        "(${jsRound(expected)} s)."
}

const val PODCAST_DRIFT_FRACTION: Double = 0.05
const val PODCAST_DRIFT_MIN_S: Double = 5.0

fun podcastDurationTolerance(expected: Double): Double = max(PODCAST_DRIFT_MIN_S, expected * PODCAST_DRIFT_FRACTION)

fun isLikelyPodcastClip(
    actual: Double?,
    expected: Double?,
): Boolean {
    if (actual == null || expected == null) return false
    if (!actual.isFinite() || actual <= 0.0 || !expected.isFinite() || expected <= 0.0) return false
    val gap = expected - actual
    if (actual <= CLIP_MAX_S && gap >= CLIP_MIN_GAP_S) return true
    return actual < expected * CLIP_MAX_RATIO && gap >= CLIP_FAR_GAP_S
}

fun podcastDurationFit(
    actual: Double?,
    expected: Double?,
): Double? {
    if (actual == null || expected == null || !usable(actual) || !usable(expected)) return null
    val diff = abs(actual - expected)
    val tol = podcastDurationTolerance(expected)
    return when {
        diff <= tol -> 1.0
        diff <= tol * 2.0 -> 0.5
        else -> 0.0
    }
}

fun podcastDurationProblem(
    actual: Double?,
    expected: Double?,
): String? {
    if (actual == null || !actual.isFinite() || actual <= 0.0) return "The file duration cannot be read."
    if (expected == null || !expected.isFinite() || expected <= 0.0) {
        return if (actual > STRICT_MIN_UNKNOWN_S) null else "The file is only ${jsRound(actual)} s long, likely a preview clip."
    }
    if (isLikelyPodcastClip(actual, expected)) {
        return "Audio length (${jsRound(actual)} s) is far shorter than the episode (${jsRound(expected)} s)."
    }
    return null
}
