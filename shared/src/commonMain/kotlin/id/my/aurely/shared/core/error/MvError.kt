package id.my.aurely.shared.core.error

sealed interface MvError {
    data class Network(
        val timedOut: Boolean,
    ) : MvError

    data class BadResponse(
        val detail: String,
    ) : MvError

    data object Cancelled : MvError

    data class Playback(
        val code: PlayerErrorCode,
    ) : MvError

    data class Storage(
        val error: StorageError,
    ) : MvError

    data object PermissionDenied : MvError

    data object Unsupported : MvError

    data class Unexpected(
        val kind: String,
    ) : MvError
}

enum class PlayerErrorCode {
    ResolveFailed,
    NoAudio,
    ClipOnly,
    Blocked,
    Network,
    Unsupported,
    Decode,
    Timeout,
    Unknown,
}

enum class StorageError {
    Limit,
    Invalid,
    Duplicate,
    DuplicateName,
    Missing,
    Protected,
}

enum class StorageHealth {
    Ok,
    Recovered,
    Unavailable,
}
