package com.musicverse.app.designsystem

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.spring

/** Nilai gerak disalin dari Mochy Music (`MochyMotion`, `RevealOnAppear`). */
object MochyMotion {
    fun <T> sheet(visibilityThreshold: T? = null) = spring(0.92f, 340f, visibilityThreshold)
    fun <T> fade() = spring<T>(1f, 480f)
    fun <T> snappy() = spring<T>(0.82f, 460f)
    fun <T> header() = spring<T>(0.9f, 360f)
    val Reveal = CubicBezierEasing(0.2f, 0f, 0f, 1f)
}
