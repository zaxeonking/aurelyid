package id.my.aurely.shared.core.text

import kotlin.math.floor

internal fun jsRound(value: Double): Long = floor(value + 0.5).toLong()
