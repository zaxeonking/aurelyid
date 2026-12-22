package id.my.aurely.shared.core.dispatch

import kotlinx.coroutines.CoroutineDispatcher

interface AppDispatchers {
    val main: CoroutineDispatcher
    val io: CoroutineDispatcher
    val default: CoroutineDispatcher
}

class FixedAppDispatchers(
    private val dispatcher: CoroutineDispatcher,
) : AppDispatchers {
    override val main: CoroutineDispatcher get() = dispatcher
    override val io: CoroutineDispatcher get() = dispatcher
    override val default: CoroutineDispatcher get() = dispatcher
}

expect fun systemAppDispatchers(): AppDispatchers
