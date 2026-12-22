package id.my.aurely.shared.domain.player

enum class PlaybackStatus {
    Idle,

    Resolving,

    Loading,

    Playing,

    Buffering,

    Paused,

    Ended,

    Error,
    ;

    val isActive: Boolean
        get() = this == Playing || this == Buffering || this == Loading
}

enum class RepeatMode(
    val storedName: String,
) {
    Off("off"),
    Once("once"),
    One("one"),
    ;

    fun next(): RepeatMode =
        when (this) {
            Off -> Once
            Once -> One
            One -> Off
        }

    companion object {
        fun fromStoredName(name: String?): RepeatMode =
            when (name) {
                Once.storedName -> Once
                One.storedName -> One
                else -> Off
            }
    }
}

enum class QueueAddResult {
    Started,
    Added,
    Moved,
    Duplicate,
    Current,
    Blocked,
    WrongKind,
}

data class PlaybackTime(
    val currentTime: Double = 0.0,
    val duration: Double? = null,
    val seekable: Boolean = false,
)
