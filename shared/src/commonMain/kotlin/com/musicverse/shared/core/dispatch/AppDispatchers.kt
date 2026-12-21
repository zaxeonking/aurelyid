package com.musicverse.shared.core.dispatch

import kotlinx.coroutines.CoroutineDispatcher

/**
 * Abstraksi dispatcher agar kode bisnis tidak menyebut `Dispatchers.*` langsung dan bisa diuji dengan
 * dispatcher tes. Hanya tiga peran yang dipakai di legacy: UI, I/O (jaringan/berkas), dan CPU.
 */
interface AppDispatchers {
    val main: CoroutineDispatcher
    val io: CoroutineDispatcher
    val default: CoroutineDispatcher
}

/** Semua peran memakai satu dispatcher. Dipakai di tes (mis. `StandardTestDispatcher`). */
class FixedAppDispatchers(
    private val dispatcher: CoroutineDispatcher,
) : AppDispatchers {
    override val main: CoroutineDispatcher get() = dispatcher
    override val io: CoroutineDispatcher get() = dispatcher
    override val default: CoroutineDispatcher get() = dispatcher
}

/** Dispatcher sungguhan per platform (pola yang sama dengan `systemClock()`). */
expect fun systemAppDispatchers(): AppDispatchers
