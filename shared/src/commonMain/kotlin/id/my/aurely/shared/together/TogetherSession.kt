package id.my.aurely.shared.together

data class TogetherIdentity(
    val memberId: String,
    val displayName: String,
    val avatarUrl: String? = null,
    val isAccount: Boolean = false,
    val face: String? = null,
)

data class TogetherAccountInfo(
    val displayName: String,
    val photoUrl: String? = null,
)

fun TogetherIdentity.withAccount(account: TogetherAccountInfo?): TogetherIdentity {
    if (account == null) return this
    return copy(
        displayName = firstNameOf(account.displayName) ?: displayName,
        avatarUrl = account.photoUrl?.takeIf { it.startsWith("https://") },
        isAccount = true,
        face = null,
    )
}

sealed interface TogetherStatus {
    data object Idle : TogetherStatus

    data class Connecting(
        val code: String?,
    ) : TogetherStatus

    data class Waiting(
        val code: String,
    ) : TogetherStatus

    data class InRoom(
        val code: String,
        val you: String,
        val role: TogetherRole,
        val members: List<TogetherMember>,
        val syncing: Boolean = true,
        val weakConnection: Boolean = false,
        val approval: Boolean = false,
        val requests: List<TogetherJoinRequest> = emptyList(),
        val accountsOnly: Boolean = false,
        val chatEnabled: Boolean = true,
        val guestControl: Boolean = false,
        val guestRequests: Boolean = true,
        val title: String = "",
        val isPublic: Boolean = true,
    ) : TogetherStatus

    data class Reconnecting(
        val code: String,
        val role: TogetherRole,
    ) : TogetherStatus

    data class Ended(
        val reason: String,
    ) : TogetherStatus

    data class Failed(
        val code: String,
    ) : TogetherStatus
}

fun reduceTogetherStatus(
    current: TogetherStatus,
    message: ServerMessage,
    roomCode: String?,
): TogetherStatus =
    when (message) {
        is ServerMessage.Welcome -> {
            val code =
                roomCode
                    ?: (current as? TogetherStatus.Connecting)?.code
                    ?: (current as? TogetherStatus.Reconnecting)?.code
                    ?: (current as? TogetherStatus.Waiting)?.code
            if (code == null) {
                current
            } else {
                TogetherStatus.InRoom(
                    code = code,
                    you = message.you,
                    role = message.role,
                    members = message.members,
                    approval = message.approval,
                    requests = if (message.role == TogetherRole.Host) message.requests else emptyList(),
                    accountsOnly = message.accountsOnly,
                    chatEnabled = message.chat,
                    guestControl = message.guestControl,
                    guestRequests = message.guestRequests,
                    title = message.title,
                    isPublic = message.isPublic,
                )
            }
        }
        ServerMessage.Pending -> {
            val code = roomCode ?: (current as? TogetherStatus.Connecting)?.code ?: (current as? TogetherStatus.Waiting)?.code
            if (code == null) current else TogetherStatus.Waiting(code)
        }
        is ServerMessage.Requests ->
            if (current is TogetherStatus.InRoom && current.role == TogetherRole.Host) current.copy(requests = message.list) else current
        is ServerMessage.Settings ->
            if (current is TogetherStatus.InRoom) {
                current.copy(
                    approval = message.approval,
                    accountsOnly = message.accountsOnly,
                    chatEnabled = message.chat,
                    title = message.title ?: current.title,
                    isPublic = message.isPublic ?: current.isPublic,
                    guestControl = message.guestControl ?: current.guestControl,
                    guestRequests = message.guestRequests ?: current.guestRequests,
                )
            } else {
                current
            }
        is ServerMessage.CodeChanged -> if (current is TogetherStatus.InRoom) current.copy(code = message.code) else current
        is ServerMessage.RoleChanged ->
            if (current is TogetherStatus.InRoom) {
                current.copy(
                    role = message.role,
                    requests = if (message.role == TogetherRole.Host) current.requests else emptyList(),
                    syncing = message.role == TogetherRole.Guest,
                    members = current.members.map { if (it.id == current.you) it.copy(role = message.role) else it },
                )
            } else {
                current
            }
        is ServerMessage.Members ->
            if (current is TogetherStatus.InRoom) current.copy(members = message.members) else current
        is ServerMessage.Closed -> TogetherStatus.Ended(message.reason)
        is ServerMessage.Error -> TogetherStatus.Failed(message.code)
        is ServerMessage.SyncReply, is ServerMessage.StateBroadcast, is ServerMessage.Suggestion, is ServerMessage.SuggestResult, is ServerMessage.Chat, is ServerMessage.Reaction, is ServerMessage.Ready, is ServerMessage.Restarting, is ServerMessage.Control -> current
    }

data class TogetherChatMessage(
    val n: Long,
    val fromId: String,
    val name: String,
    val text: String,
    val tsMs: Long,
    val mid: String = "",
    val attachment: TogetherChatAttachment? = null,
    val reply: TogetherChatQuote? = null,
    val reactions: Map<String, List<String>> = emptyMap(),
    val avatar: String? = null,
    val face: String? = null,
    val fid: String? = null,
)

enum class TogetherAttachmentKind { Image, Link }

data class TogetherChatAttachment(
    val kind: TogetherAttachmentKind,
    val url: String,
)

data class TogetherChatQuote(
    val mid: String,
    val name: String,
    val text: String,
    val kind: TogetherAttachmentKind? = null,
)

fun togetherLinkHost(url: String): String =
    url.removePrefix("https://").substringBefore('/').substringBefore('?').substringBefore('#').substringBefore(':').removePrefix("www.")

fun splitChatLink(input: String): Pair<String, String?> {
    val match = CHAT_URL.find(input) ?: return input.trim() to null
    val url = "https://" + match.value.substring(8).trimEnd('.', ',', ';', ':', '!', '?', ')', ']')
    if (url.length > TOGETHER_MAX_URL) return input.trim() to null
    val rest = (input.substring(0, match.range.first) + input.substring(match.range.first + (url.length))).replace(Regex("\\s+"), " ").trim()
    return rest to url
}

private val CHAT_URL = Regex("https://[^\\s]+", RegexOption.IGNORE_CASE)

data class TogetherSuggestion(
    val sid: String,
    val fromId: String,
    val fromName: String,
    val track: TogetherTrack,
    val more: List<TogetherTrack> = emptyList(),
    val label: String? = null,
) {
    val tracks: List<TogetherTrack> get() = listOf(track) + more
}

enum class TogetherRequestStatus { Pending, Accepted, Denied }

data class TogetherSongRequest(
    val suggestion: TogetherSuggestion,
    val status: TogetherRequestStatus,
)

data class TogetherSuggestResult(
    val title: String,
    val accepted: Boolean,
)

data class TogetherQueueView(
    val nowPlaying: TogetherTrack?,
    val upcoming: List<TogetherTrack>,
)

internal fun TogetherState.toQueueView(): TogetherQueueView? {
    val q = queue ?: return null
    val i = index
    return TogetherQueueView(
        nowPlaying = track,
        upcoming = if (i != null && i in q.indices) q.subList(i + 1, q.size) else emptyList(),
    )
}
