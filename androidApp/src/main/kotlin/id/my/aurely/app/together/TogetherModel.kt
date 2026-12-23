package id.my.aurely.app.together

import android.os.SystemClock
import id.my.aurely.app.playback.PlaybackHost
import id.my.aurely.shared.data.storage.KeyValueStore
import id.my.aurely.shared.domain.player.PlayerEvent
import id.my.aurely.shared.domain.player.PlaybackStatus
import id.my.aurely.shared.domain.player.PlayerSnapshot
import id.my.aurely.shared.domain.player.UserAction
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.together.PublicChatPhase
import id.my.aurely.shared.together.PublicChatState
import id.my.aurely.shared.together.TogetherChatMessage
import id.my.aurely.shared.together.TogetherPublicChat
import id.my.aurely.shared.together.MonotonicClock
import id.my.aurely.shared.together.TogetherAccountInfo
import id.my.aurely.shared.together.TogetherController
import id.my.aurely.shared.together.TogetherIdentity
import id.my.aurely.shared.together.TogetherIdentityStore
import id.my.aurely.shared.together.TogetherPlayer
import id.my.aurely.shared.together.TogetherQueueView
import id.my.aurely.shared.together.TogetherRole
import id.my.aurely.shared.together.TogetherStatus
import id.my.aurely.shared.together.locksGuestControls
import id.my.aurely.shared.together.TogetherSuggestResult
import id.my.aurely.shared.together.TogetherSuggestion
import id.my.aurely.shared.together.withAccount
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class TogetherStartMode { Create, Join }

sealed interface RoomShareResult {
    data object Sent : RoomShareResult

    data object NeedAccount : RoomShareResult

    data class Cooldown(val minutes: Int) : RoomShareResult

    data object Failed : RoomShareResult
}

const val ROOM_RECHECK_MS = 60_000L

class TogetherModel(
    private val host: PlaybackHost,
    settings: KeyValueStore,
    baseUrl: String,
    val account: StateFlow<TogetherAccountInfo?> = MutableStateFlow(null),
    private val idToken: suspend (forceRefresh: Boolean) -> String? = { null },
    private val systemVolume: () -> Int? = { null },
    private val setSystemVolume: (Int) -> Unit = {},
    private val profileSource: suspend (displayName: String) -> id.my.aurely.shared.together.PublicProfileSummary? = { null },
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val identityStore = TogetherIdentityStore(settings)
    private val togetherTransport = OkHttpTogetherTransport(baseUrl)
    private val publicRoomsFlow = MutableStateFlow<List<PublicTogetherRoom>>(emptyList())

    private val blockedChatFlow = MutableStateFlow<Set<String>>(emptySet())
    val publicRooms: StateFlow<List<PublicTogetherRoom>> get() = publicRoomsFlow

    private val publicRoomsLoadedFlow = MutableStateFlow(false)
    val publicRoomsLoaded: StateFlow<Boolean> get() = publicRoomsLoadedFlow

    private val goneRoomsFlow = MutableStateFlow<Set<String>>(emptySet())
    val goneRooms: StateFlow<Set<String>> get() = goneRoomsFlow
    private val roomCheckedAt = HashMap<String, Long>()

    /** Dipanggil kartu room di chat. Room yang sudah hilang tidak dicek ulang. */
    fun checkRoom(code: String) {
        val key = code.lowercase()
        if (key in goneRoomsFlow.value) return
        val now = SystemClock.elapsedRealtime()
        roomCheckedAt[key]?.let { if (now - it < ROOM_RECHECK_MS / 2) return }
        roomCheckedAt[key] = now
        scope.launch {
            when (togetherTransport.isRoomGone(code)) {
                true -> goneRoomsFlow.value = goneRoomsFlow.value + key
                false -> Unit
                null -> roomCheckedAt.remove(key)
            }
        }
    }

    fun refreshPublicRooms() {
        scope.launch {
            val latest = togetherTransport.fetchPublicRooms()
            if (latest != null) publicRoomsFlow.value = latest
            publicRoomsLoadedFlow.value = true
        }
    }

    private val player =
        object : TogetherPlayer {
            override val snapshot: StateFlow<PlayerSnapshot> get() = host.snapshot

            override fun positionMs(): Long = (host.livePositionSeconds() * 1000.0).toLong()

            override fun dispatch(event: PlayerEvent) = host.dispatchSystem(event)

            override fun nudgeSpeed(factor: Float) = host.nudgeSpeed(factor)

            override fun castActive(): Boolean = host.castActive()

            override fun systemVolumePercent(): Int? = systemVolume()

            override fun setSystemVolumePercent(percent: Int) = setSystemVolume(percent)
        }

    private val controller =
        TogetherController(
            scope = scope,
            transport = togetherTransport,
            player = player,
            clock = MonotonicClock { SystemClock.elapsedRealtime() },
            identity = this::currentIdentity,
            idToken = idToken,
        )

    private val publicChat =
        TogetherPublicChat(
            scope = scope,
            transport = togetherTransport,
            identity = this::currentIdentity,
            idToken = idToken,
        )

    init {
        scope.launch {
            publicChat.state
                .map { it.phase == PublicChatPhase.Connected && it.canWrite }
                .distinctUntilChanged()
                .filter { it }
                .collect {
                    val name = account.value?.displayName ?: currentIdentity().displayName
                    val summary =
                        try {
                            profileSource(name)
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            null
                        }
                    if (summary != null) publicChat.uploadProfile(summary)
                }
        }
    }

    val publicProfiles: StateFlow<Map<String, id.my.aurely.shared.together.PublicProfileEntry>> get() = publicChat.profiles

    fun requestPublicProfile(
        id: String,
        refresh: Boolean = false,
    ) = publicChat.requestProfile(id, refresh)

    private suspend fun currentIdentity(): TogetherIdentity {
        val guest = identityStore.current()
        val useAccount = settingsStore.get(KEY_USE_ACCOUNT) != "0"
        return if (useAccount) guest.withAccount(account.value) else guest
    }

    private val useAccountFlow = MutableStateFlow(true)

    val useAccount: StateFlow<Boolean> get() = useAccountFlow

    fun setUseAccount(enabled: Boolean) {
        useAccountFlow.value = enabled
        scope.launch { settingsStore.set(KEY_USE_ACCOUNT, if (enabled) "1" else "0") }
    }

    val status: StateFlow<TogetherStatus> get() = controller.status
    val outOfSync: StateFlow<Boolean> get() = controller.outOfSync

    val queueView: StateFlow<TogetherQueueView?> get() = controller.queueView

    val guestLocked: StateFlow<Boolean> =
        controller.status
            .map { it.locksGuestControls() && !(it is TogetherStatus.InRoom && it.guestControl) }
            .distinctUntilChanged()
            .stateIn(scope, SharingStarted.Eagerly, false)

    val nowPlaying: StateFlow<Track?> =
        host.snapshot
            .map { it.state.currentTrack }
            .distinctUntilChanged()
            .stateIn(scope, SharingStarted.Eagerly, null)

    val nowPlayingActive: StateFlow<Boolean> =
        host.snapshot
            .map { it.state.status == PlaybackStatus.Playing }
            .distinctUntilChanged()
            .stateIn(scope, SharingStarted.Eagerly, false)

    val nowPlayingLoading: StateFlow<Boolean> =
        host.snapshot
            .map {
                when (it.state.status) {
                    PlaybackStatus.Resolving, PlaybackStatus.Loading, PlaybackStatus.Buffering -> true
                    else -> false
                }
            }
            .distinctUntilChanged()
            .stateIn(scope, SharingStarted.Eagerly, false)

    fun positionSeconds(): Double = host.livePositionSeconds()

    fun togglePlayPause() = host.dispatch(UserAction.TogglePlayPause)

    fun skipNext() = host.dispatch(UserAction.Next)

    val guestMuted: StateFlow<Boolean> get() = host.guestMuted

    fun toggleGuestMute() = host.toggleGuestMute()

    init {
        scope.launch { controller.status.map { it.locksGuestControls() }.distinctUntilChanged().collect { host.setTransportLocked(it) } }
        scope.launch { guestLocked.collect { if (!it && host.guestMuted.value) host.toggleGuestMute() } }
        host.setGuestControlSink { event ->
            when (event) {
                UserAction.Pause -> controller.sendGuestControl("pause")
                UserAction.Resume -> controller.sendGuestControl("resume")
                UserAction.TogglePlayPause -> controller.sendGuestControl("toggle")
                UserAction.Next -> controller.sendGuestControl("next")
                UserAction.Previous -> controller.sendGuestControl("prev")
                is UserAction.Seek -> controller.sendGuestControl("seek", (event.seconds * 1000.0).toLong().coerceAtLeast(0L))
                else -> Unit
            }
        }
        controller.guestControlHandler = { act, posMs ->
            when (act) {
                "pause" -> host.dispatch(UserAction.Pause)
                "resume" -> host.dispatch(UserAction.Resume)
                "toggle" -> host.dispatch(UserAction.TogglePlayPause)
                "next" -> host.dispatch(UserAction.Next)
                "prev" -> host.dispatch(UserAction.Previous)
                "seek" -> if (posMs != null) host.dispatch(UserAction.Seek(posMs / 1000.0))
            }
        }
    }

    val guestRequestsAllowed: StateFlow<Boolean> =
        controller.status
            .map { (it as? TogetherStatus.InRoom)?.guestRequests ?: true }
            .distinctUntilChanged()
            .stateIn(scope, SharingStarted.Eagerly, true)

    private val settingsStore = settings
    private val autoApproveJoinFlow = MutableStateFlow(true)

    val autoApproveJoin: StateFlow<Boolean> get() = autoApproveJoinFlow

    val autoApproveSuggestions: StateFlow<Boolean> get() = controller.autoApproveSuggestions

    private var approvalAppliedFor: String? = null

    init {
        scope.launch {
            useAccountFlow.value = settingsStore.get(KEY_USE_ACCOUNT) != "0"
            autoApproveJoinFlow.value = settingsStore.get(KEY_AUTO_JOIN) != "0"
            controller.setAutoApproveSuggestions(settingsStore.get(KEY_AUTO_SUGGEST) == "1")
            controller.setShareVolume(settingsStore.get(KEY_SHARE_VOLUME) == "1")
            controller.setFollowVolume(settingsStore.get(KEY_FOLLOW_VOLUME) == "1")
            blockedChatFlow.value = settingsStore.get(KEY_PCHAT_BLOCKED)?.split(',')?.filter { it.isNotBlank() }?.toSet() ?: emptySet()
        }
        scope.launch {
            controller.status.collect { st ->
                if (st is TogetherStatus.InRoom && st.role == TogetherRole.Host) {
                    if (approvalAppliedFor != st.code) {
                        approvalAppliedFor = st.code
                        val wantApproval = !autoApproveJoinFlow.value
                        if (st.approval != wantApproval) controller.setApproval(wantApproval)
                    }
                } else if (st !is TogetherStatus.Reconnecting) {
                    approvalAppliedFor = null
                }
            }
        }
    }

    fun setAutoApproveJoin(enabled: Boolean) {
        autoApproveJoinFlow.value = enabled
        controller.setApproval(!enabled)
        scope.launch { settingsStore.set(KEY_AUTO_JOIN, if (enabled) "1" else "0") }
    }

    fun setAutoApproveSuggestions(enabled: Boolean) {
        controller.setAutoApproveSuggestions(enabled)
        scope.launch { settingsStore.set(KEY_AUTO_SUGGEST, if (enabled) "1" else "0") }
    }

    val shareVolume: StateFlow<Boolean> get() = controller.shareVolume

    val followVolume: StateFlow<Boolean> get() = controller.followVolume

    fun setShareVolume(enabled: Boolean) {
        controller.setShareVolume(enabled)
        scope.launch { settingsStore.set(KEY_SHARE_VOLUME, if (enabled) "1" else "0") }
    }

    fun setFollowVolume(enabled: Boolean) {
        controller.setFollowVolume(enabled)
        scope.launch { settingsStore.set(KEY_FOLLOW_VOLUME, if (enabled) "1" else "0") }
    }

    fun debugReport(header: String): String = header.trim() + "\n" + controller.debugReport()

    val trackUnavailable: StateFlow<Boolean> get() = controller.trackUnavailable

    val suggestions: StateFlow<List<TogetherSuggestion>> get() = controller.suggestions

    val songRequests: StateFlow<List<id.my.aurely.shared.together.TogetherSongRequest>> get() = controller.songRequests

    val suggestResults: SharedFlow<TogetherSuggestResult> get() = controller.suggestResults

    val inSession: Boolean get() = controller.inSession

    private var offeredCode: String? = null

    fun offerCode(code: String) {
        offeredCode = if (inSession) null else code
    }

    fun consumeOfferedCode(): String? = offeredCode.also { offeredCode = null }

    private var startMode: TogetherStartMode = TogetherStartMode.Create

    fun offerMode(mode: TogetherStartMode) {
        startMode = mode
    }

    fun currentStartMode(): TogetherStartMode = startMode

    fun createRoom(isPublic: Boolean = true) = controller.createRoom(isPublic)

    fun joinRoom(code: String) = controller.joinRoom(code)

    fun createRoom(
        name: String,
        face: String?,
        isPublic: Boolean = true,
        roomTitle: String = "",
        roomDescription: String = "",
        coverBase64: String = "",
        guestControl: Boolean = false,
        guestRequests: Boolean = true,
    ) {
        scope.launch {
            identityStore.setProfile(name, face)
            controller.createRoom(isPublic, roomTitle, roomDescription, coverBase64, guestControl, guestRequests)
        }
    }

    fun joinRoom(
        code: String,
        name: String,
        face: String?,
    ) {
        scope.launch {
            identityStore.setProfile(name, face)
            controller.joinRoom(code)
        }
    }

    fun loadProfile(onLoaded: (name: String, face: String?) -> Unit) {
        scope.launch {
            val id = identityStore.current()
            onLoaded(id.displayName, id.face)
        }
    }

    fun leave() = controller.leave()

    fun resync() = controller.resync()

    fun dismiss() = controller.dismiss()

    fun setApproval(enabled: Boolean) = controller.setApproval(enabled)

    val chat: StateFlow<List<TogetherChatMessage>> get() = controller.chat

    val chatUnread: StateFlow<Int> get() = controller.chatUnread

    val chatIncoming: SharedFlow<TogetherChatMessage> get() = controller.chatIncoming

    val isChatOpen: Boolean get() = controller.isChatOpen

    fun sendChat(
        text: String,
        replyTo: String? = null,
    ): Boolean = controller.sendChat(text, replyTo)

    fun sendReaction(
        mid: String,
        emoji: String,
    ): Boolean = controller.sendReaction(mid, emoji)

    fun setMuted(
        id: String,
        muted: Boolean,
    ) = controller.setMuted(id, muted)

    fun setChatOpen(open: Boolean) = controller.setChatOpen(open)

    val publicChatState: StateFlow<PublicChatState> get() = publicChat.state

    val publicChatLines: StateFlow<List<TogetherChatMessage>> get() = publicChat.lines

    val publicChatUnread: StateFlow<Int> get() = publicChat.unread

    val publicChatNotices: SharedFlow<String> get() = publicChat.notices

    fun startPublicChat() = publicChat.start()

    fun stopPublicChat() = publicChat.stop()

    fun retryPublicChat() = publicChat.retry()

    fun setPublicChatOpen(open: Boolean) {
        publicChatViewing = open
        publicChat.setOpen(open)
    }

    fun sendPublicChat(
        text: String,
        replyTo: String? = null,
    ): Boolean = publicChat.send(text, replyTo)

    private val roomShareAt = HashMap<String, Long>()
    private var publicChatViewing = false

    suspend fun shareRoomToPublicChat(
        code: String,
        text: String,
    ): RoomShareResult {
        val key = code.lowercase()
        roomShareAt[key]?.let { last ->
            val left = ROOM_SHARE_COOLDOWN_MS - (SystemClock.elapsedRealtime() - last)
            if (left > 0) return RoomShareResult.Cooldown(((left + 59_999L) / 60_000L).toInt())
        }
        val startedHere = publicChat.state.value.phase == PublicChatPhase.Idle
        if (startedHere) publicChat.start()
        try {
            val ready =
                withTimeoutOrNull(SHARE_CONNECT_TIMEOUT_MS) {
                    publicChat.state.first { it.phase == PublicChatPhase.Connected || it.phase == PublicChatPhase.Failed }
                } ?: return RoomShareResult.Failed
            if (ready.phase != PublicChatPhase.Connected) return RoomShareResult.Failed
            if (!ready.canWrite) return RoomShareResult.NeedAccount
            val you = ready.you
            fun mine(lines: List<TogetherChatMessage>) =
                lines.count { it.fromId == you && (it.attachment?.url ?: it.text).contains(key, ignoreCase = true) }
            val before = mine(publicChat.lines.value)
            return coroutineScope {
                val outcome =
                    async(start = CoroutineStart.UNDISPATCHED) {
                        merge(
                            publicChat.notices.filter { it == "room_rate" || it == "rate" || it == "need_account" },
                            publicChat.lines.filter { mine(it) > before }.map { "ok" },
                        ).first()
                    }
                if (!publicChat.send(text)) {
                    outcome.cancel()
                    return@coroutineScope RoomShareResult.Failed
                }
                when (withTimeoutOrNull(SHARE_ACK_TIMEOUT_MS) { outcome.await() }) {
                    "ok" -> {
                        roomShareAt[key] = SystemClock.elapsedRealtime()
                        RoomShareResult.Sent
                    }
                    "room_rate" -> {
                        roomShareAt[key] = SystemClock.elapsedRealtime()
                        RoomShareResult.Cooldown((ROOM_SHARE_COOLDOWN_MS / 60_000L).toInt())
                    }
                    "need_account" -> RoomShareResult.NeedAccount
                    else -> {
                        outcome.cancel()
                        RoomShareResult.Failed
                    }
                }
            }
        } finally {
            if (startedHere && !publicChatViewing) publicChat.stop()
        }
    }

    val blockedChatIds: StateFlow<Set<String>> get() = blockedChatFlow

    fun blockChatUser(id: String) {
        if (id.isBlank() || id in blockedChatFlow.value) return
        blockedChatFlow.value = blockedChatFlow.value + id
        persistBlockedChat()
    }

    fun unblockAllChatUsers() {
        if (blockedChatFlow.value.isEmpty()) return
        blockedChatFlow.value = emptySet()
        persistBlockedChat()
    }

    private fun persistBlockedChat() {
        val value = blockedChatFlow.value.take(MAX_BLOCKED_CHAT).joinToString(",")
        scope.launch {
            if (value.isEmpty()) settingsStore.remove(KEY_PCHAT_BLOCKED) else settingsStore.set(KEY_PCHAT_BLOCKED, value)
        }
    }

    fun reportPublicChat(mid: String): Boolean = publicChat.report(mid)

    fun setChatEnabled(enabled: Boolean) = controller.setChatEnabled(enabled)

    fun addToRoomQueue(tracks: List<Track>): Int = controller.addToQueueAsHost(tracks)

    fun setAccountsOnly(enabled: Boolean) = controller.setAccountsOnly(enabled)

    fun setRoomTitle(title: String) = controller.setRoomTitle(title)

    fun setRoomPublic(enabled: Boolean) = controller.setRoomPublic(enabled)

    fun setGuestControl(enabled: Boolean) = controller.setGuestControl(enabled)

    fun setGuestRequests(enabled: Boolean) = controller.setGuestRequests(enabled)

    fun requestNewCode() = controller.requestNewCode()

    fun decide(
        id: String,
        allow: Boolean,
    ) = controller.decide(id, allow)

    fun kick(id: String) = controller.kick(id)

    fun transfer(id: String) = controller.transfer(id)

    fun answerSuggestion(
        sid: String,
        accept: Boolean,
    ) = controller.answerSuggestion(sid, accept)

    fun suggest(track: Track): Boolean = controller.suggest(track)

    fun suggestMany(
        tracks: List<Track>,
        label: String?,
    ): Int = controller.suggestMany(tracks, label)

    fun setDisplayName(
        name: String,
        onSaved: (String) -> Unit = {},
    ) {
        scope.launch { onSaved(identityStore.setName(name)) }
    }

    fun loadDisplayName(onLoaded: (String) -> Unit) {
        scope.launch { onLoaded(identityStore.current().displayName) }
    }

    private companion object {
        const val KEY_USE_ACCOUNT = "mv2:together:useAccount:v1"
        const val KEY_AUTO_JOIN = "mv2:together:autoApproveJoin:v1"
        const val KEY_AUTO_SUGGEST = "mv2:together:autoApproveSuggest:v1"
        const val KEY_SHARE_VOLUME = "mv2:together:shareVolume:v1"
        const val KEY_FOLLOW_VOLUME = "mv2:together:followVolume:v1"
        const val KEY_PCHAT_BLOCKED = "mv2:together:pchatBlocked:v1"
        const val MAX_BLOCKED_CHAT = 200
        const val ROOM_SHARE_COOLDOWN_MS = 120_000L
        const val SHARE_CONNECT_TIMEOUT_MS = 10_000L
        const val SHARE_ACK_TIMEOUT_MS = 5_000L
    }
}
