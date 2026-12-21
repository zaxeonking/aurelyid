package com.musicverse.shared

actual fun currentPlatform(): Platform =
    object : Platform {
        override val name: String = "Android ${android.os.Build.VERSION.SDK_INT}"
    }
