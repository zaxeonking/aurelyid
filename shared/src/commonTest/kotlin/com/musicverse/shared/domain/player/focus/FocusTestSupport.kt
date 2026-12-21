package com.musicverse.shared.domain.player.focus

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent

/** Pergi ke waktu virtual [ms] (absolut) dan jalankan semua yang jatuh tempo pada saat itu. */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun TestScope.at(ms: Long) {
    val delta = ms - testScheduler.currentTime
    if (delta > 0) advanceTimeBy(delta)
    runCurrent()
}

internal class FakeActivityProbe : AudioActivityProbe {
    var quiet = true
    var watching = false
        private set
    var startCount = 0
        private set
    private var listener: (() -> Unit)? = null

    override fun isQuiet(): Boolean = quiet

    override fun startWatching(onChange: () -> Unit) {
        watching = true
        startCount++
        listener = onChange
    }

    override fun stopWatching() {
        watching = false
        listener = null
    }

    /** Menyimulasikan app lain mulai/berhenti memutar. */
    fun fire() {
        listener?.invoke()
    }
}

internal class FakeFocusPort : AudioFocusPort {
    override var onChange: ((FocusChange) -> Unit)? = null
    var nextResult = FocusResult.Granted
    var requests = 0
        private set
    var abandons = 0
        private set

    override fun request(): FocusResult {
        requests++
        return nextResult
    }

    override fun abandon() {
        abandons++
    }

    fun fire(change: FocusChange) {
        onChange?.invoke(change)
    }
}
