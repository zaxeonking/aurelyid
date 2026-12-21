package com.musicverse.shared.core.dispatch

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

actual fun systemAppDispatchers(): AppDispatchers = AndroidAppDispatchers

// Getter (bukan nilai awal) agar `Dispatchers.Main` baru disentuh saat dipakai: tes JVM host tidak punya Main.
private object AndroidAppDispatchers : AppDispatchers {
    override val main: CoroutineDispatcher get() = Dispatchers.Main.immediate
    override val io: CoroutineDispatcher get() = Dispatchers.IO
    override val default: CoroutineDispatcher get() = Dispatchers.Default
}
