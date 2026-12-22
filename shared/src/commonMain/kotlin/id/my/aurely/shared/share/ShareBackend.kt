package id.my.aurely.shared.share

import id.my.aurely.shared.core.error.MvError
import id.my.aurely.shared.core.result.AppResult

object ShareErrors {
    const val RATE_LIMITED = "rate_limited"
    const val NOT_FOUND = "not_found"
    const val FORBIDDEN = "forbidden"
    const val TOO_LARGE = "too_large"
    const val INVALID = "invalid"
    const val BUSY = "busy"

    fun codeOf(error: MvError): String? = (error as? MvError.BadResponse)?.detail?.takeIf { it in ALL }

    private val ALL = setOf(RATE_LIMITED, NOT_FOUND, FORBIDDEN, TOO_LARGE, INVALID, BUSY)

    fun httpStatusOf(error: MvError): Int? {
        val detail = (error as? MvError.BadResponse)?.detail ?: return null
        if (!detail.startsWith("http_")) return null
        return detail.removePrefix("http_").toIntOrNull()
    }
}

enum class ShareFailure {
    Offline,

    Timeout,

    ServerNotReady,

    KeyRejected,

    ServerDown,

    BadReply,

    Unknown,
}

fun MvError.toShareFailure(): ShareFailure =
    when (this) {
        is MvError.Network -> if (timedOut) ShareFailure.Timeout else ShareFailure.Offline
        is MvError.BadResponse -> {
            val status = ShareErrors.httpStatusOf(this)
            when {
                status == 404 -> ShareFailure.ServerNotReady
                status == 401 || status == 403 -> ShareFailure.KeyRejected
                status != null && status >= 500 -> ShareFailure.ServerDown
                status != null -> ShareFailure.Unknown
                else -> ShareFailure.BadReply
            }
        }
        else -> ShareFailure.Unknown
    }

data class ShareReceipt(
    val code: String,
    val manageToken: String,
)

const val OWNED_LIST_LIMIT: Int = 300

interface ShareBackend {
    val mode: ShareMode

    suspend fun create(
        playlist: SharedPlaylist,
        playlistId: String = "",
    ): AppResult<ShareReceipt>

    suspend fun fetch(code: String): AppResult<SharedPlaylist>

    suspend fun update(
        code: String,
        manageToken: String,
        playlist: SharedPlaylist,
    ): AppResult<Unit>

    suspend fun revoke(
        code: String,
        manageToken: String,
    ): AppResult<Unit>

    suspend fun listOwned(): AppResult<List<ShareRecord>> = id.my.aurely.shared.core.result.Outcome.Ok(emptyList())
}
