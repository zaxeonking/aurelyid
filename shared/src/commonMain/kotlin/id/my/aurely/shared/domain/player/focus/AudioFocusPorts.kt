package id.my.aurely.shared.domain.player.focus

enum class FocusChange {
    Gain,

    Loss,

    LossTransient,

    LossTransientCanDuck,
}

enum class FocusResult { Granted, Denied }

interface AudioFocusPort {
    var onChange: ((FocusChange) -> Unit)?

    fun request(): FocusResult

    fun abandon()
}

interface AudioActivityProbe {
    fun isQuiet(): Boolean

    fun startWatching(onChange: () -> Unit)

    fun stopWatching()
}
