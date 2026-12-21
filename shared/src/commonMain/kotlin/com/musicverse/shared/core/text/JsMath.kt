package com.musicverse.shared.core.text

import kotlin.math.floor

/**
 * Padanan `Math.round` JavaScript: setengah dibulatkan KE ATAS (`2.5 -> 3`, `-2.5 -> -2`), beda dari `roundToLong`
 * Kotlin (setengah ke genap). Dipakai di tempat legacy menampilkan angka bulat dari `Math.round`.
 */
internal fun jsRound(value: Double): Long = floor(value + 0.5).toLong()
