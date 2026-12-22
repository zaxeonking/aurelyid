// Portions ported from Mochy Music (GPL-3.0).
package id.my.aurely.app.designsystem

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.spring

object MochyMotion {
    fun <T> sheet(visibilityThreshold: T? = null) = spring(0.92f, 340f, visibilityThreshold)
    fun <T> fade() = spring<T>(1f, 480f)
    fun <T> snappy() = spring<T>(0.82f, 460f)
    fun <T> header() = spring<T>(0.9f, 360f)
    val Reveal = CubicBezierEasing(0.2f, 0f, 0f, 1f)
}
