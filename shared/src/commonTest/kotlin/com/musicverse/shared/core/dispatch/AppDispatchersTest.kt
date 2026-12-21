package com.musicverse.shared.core.dispatch

import kotlin.test.Test
import kotlin.test.assertSame
import kotlinx.coroutines.test.StandardTestDispatcher

class AppDispatchersTest {
    @Test
    fun fixedDispatchersUseOneDispatcherForEveryRole() {
        val dispatcher = StandardTestDispatcher()
        val dispatchers = FixedAppDispatchers(dispatcher)
        assertSame(dispatcher, dispatchers.main)
        assertSame(dispatcher, dispatchers.io)
        assertSame(dispatcher, dispatchers.default)
    }
}
