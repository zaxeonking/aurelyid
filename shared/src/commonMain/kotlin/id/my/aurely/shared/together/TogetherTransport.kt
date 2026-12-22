package id.my.aurely.shared.together

import id.my.aurely.shared.domain.player.PlayerEvent
import id.my.aurely.shared.domain.player.PlayerSnapshot
import kotlinx.coroutines.flow.StateFlow

interface TogetherSocketListener {
    fun onOpen()

    fun onMessage(text: String)

    fun onClosed(
        code: Int,
        reason: String,
    )

    fun onFailure(
        message: String?,
        httpStatus: Int?,
    )
}

interface TogetherSocket {
    fun send(text: String): Boolean

    fun close(
        code: Int = 1000,
        reason: String = "bye",
    )
}

data class CreatedRoom(
    val code: String,
    val hostToken: String,
)

sealed interface CreateRoomResult {
    data class Ok(
        val room: CreatedRoom,
    ) : CreateRoomResult

    data class Failed(
        val code: String,
    ) : CreateRoomResult
}

interface TogetherTransport {
    val isConfigured: Boolean

    suspend fun createRoom(isPublic: Boolean = true, title: String = "", description: String = "", coverBase64: String = "", guestControl: Boolean = false, guestRequests: Boolean = true): CreateRoomResult

    fun open(
        code: String,
        listener: TogetherSocketListener,
    ): TogetherSocket

    fun openPublicChat(listener: TogetherSocketListener): TogetherSocket? = null
}

interface TogetherPlayer {
    val snapshot: StateFlow<PlayerSnapshot>

    fun positionMs(): Long

    fun dispatch(event: PlayerEvent)

    fun nudgeSpeed(factor: Float) = Unit

    fun systemVolumePercent(): Int? = null

    fun setSystemVolumePercent(percent: Int) = Unit

    fun castActive(): Boolean
}
