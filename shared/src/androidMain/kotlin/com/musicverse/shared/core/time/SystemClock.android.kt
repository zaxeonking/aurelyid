package com.musicverse.shared.core.time

actual fun systemClock(): Clock =
    object : Clock {
        override fun nowMs(): Long = System.currentTimeMillis()
    }
