package id.my.aurely.shared.together

import id.my.aurely.shared.domain.player.PlaybackState
import id.my.aurely.shared.domain.player.PlaybackStatus
import id.my.aurely.shared.domain.player.PlayerEvent
import id.my.aurely.shared.domain.player.PlayerSnapshot
import id.my.aurely.shared.domain.player.QueuePosition
import id.my.aurely.shared.domain.player.UserAction
import id.my.aurely.shared.domain.track.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

data class TogetherConfig(
    val backoffMs: List<Long> = listOf(1_000L, 2_000L, 4_000L, 8_000L, 15_000L),
    val maxInitialAttempts: Int = 3,
    val initialSyncGapMs: Long = 300L,
    val resyncIntervalMs: Long = TogetherClock.RESYNC_INTERVAL_MS,
    val tickMs: Long = 1_000L,
    val hostCorrectionMs: Long = 25_000L,
    val hostSeekJumpMs: Long = 2_000L,
    val guestDriftCheckMs: Long = 5_000L,
    val guestLocalSeekJumpMs: Long = 2_500L,
    val remoteGraceMs: Long = 1_500L,
    val nearEndMs: Long = 4_000L,
    val tokenTimeoutMs: Long = 6_000L,
    val autoResyncMs: Long = 2_000L,
    val loadGraceMs: Long = 10_000L,
    val autoResyncResetMs: Long = 30_000L,
    val barrierTimeoutMs: Long = 15_000L,
    val barrierReassertMs: Long = 1_500L,
    val pausedSeekThresholdMs: Long = 150L,
    val restartRetryMs: Long = 5_000L,
    val maxRestartStreak: Int = 10,
    val debugLogLines: Int = 300,
)

class TogetherController(
    private val scope: CoroutineScope,
    private val transport: TogetherTransport,
    private val player: TogetherPlayer,
    private val clock: MonotonicClock,
    private val identity: suspend () -> TogetherIdentity,
    private val idToken: suspend (forceRefresh: Boolean) -> String? = { null },
    private val config: TogetherConfig = TogetherConfig(),
) {
    private val statusFlow = MutableStateFlow<TogetherStatus>(TogetherStatus.Idle)
    private val outOfSyncFlow = MutableStateFlow(false)
    private val unavailableFlow = MutableStateFlow(false)

    val status: StateFlow<TogetherStatus> get() = statusFlow

    val outOfSync: StateFlow<Boolean> get() = outOfSyncFlow

    val trackUnavailable: StateFlow<Boolean> get() = unavailableFlow

    private val suggestionsFlow = MutableStateFlow<List<TogetherSuggestion>>(emptyList())
    private val songRequestsFlow = MutableStateFlow<List<TogetherSongRequest>>(emptyList())

    val songRequests: StateFlow<List<TogetherSongRequest>> get() = songRequestsFlow
    private val suggestResultsFlow = MutableSharedFlow<TogetherSuggestResult>(extraBufferCapacity = SUGGEST_RESULT_BUFFER)

    val suggestions: StateFlow<List<TogetherSuggestion>> get() = suggestionsFlow

    val suggestResults: SharedFlow<TogetherSuggestResult> get() = suggestResultsFlow

    private val chatFlow = MutableStateFlow<List<TogetherChatMessage>>(emptyList())

    val chat: StateFlow<List<TogetherChatMessage>> get() = chatFlow

    private val chatUnreadFlow = MutableStateFlow(0)

    val chatUnread: StateFlow<Int> get() = chatUnreadFlow
    private var chatOpen = false

    private val chatIncomingFlow = MutableSharedFlow<TogetherChatMessage>(extraBufferCapacity = CHAT_INCOMING_BUFFER)

    val chatIncoming: SharedFlow<TogetherChatMessage> get() = chatIncomingFlow

    val isChatOpen: Boolean get() = chatOpen

    private val queueViewFlow = MutableStateFlow<TogetherQueueView?>(null)

    val queueView: StateFlow<TogetherQueueView?> get() = queueViewFlow

    private val autoApproveSuggestionsFlow = MutableStateFlow(false)

    val autoApproveSuggestions: StateFlow<Boolean> get() = autoApproveSuggestionsFlow

    private var code: String? = null
    private var hostToken: String? = null
    private var role: TogetherRole? = null
    private var me: TogetherIdentity? = null
    private var socket: TogetherSocket? = null

    private var generation = 0L
    private var connected = false
    private var welcomedOnce = false
    private var failedAttempts = 0

    private var authRetried = false
    private var forceFreshToken = false

    private var syncJob: Job? = null
    private var tickJob: Job? = null
    private var reconnectJob: Job? = null
    private var snapshotJob: Job? = null

    private val togetherClock = TogetherClock()

    private var serverCaps: Set<String> = emptySet()

    private var restartRetryMs: Long? = null
    private var restartStreak = 0

    private val shareVolumeFlow = MutableStateFlow(false)
    private val followVolumeFlow = MutableStateFlow(false)

    val shareVolume: StateFlow<Boolean> get() = shareVolumeFlow

    val followVolume: StateFlow<Boolean> get() = followVolumeFlow
    private var lastSentVolume: Int? = null
    private var lastSeenVolume: Int? = null
    private var lastAppliedHostVolume: Int? = null

    private val debugLines = ArrayDeque<String>()
    private val createdAtMs = clock.nowMs()

    private fun dlog(text: String) {
        if (config.debugLogLines <= 0) return
        debugLines.addLast("T+${clock.nowMs() - createdAtMs}ms $text")
        while (debugLines.size > config.debugLogLines) debugLines.removeFirst()
    }

    private var hostSeq = 0L
    private var lastSentSig: HostSig? = null
    private var lastSentAtMs = 0L
    private var lastSentPosMs = 0L
    private var lastSentPlaying = false

    private var lastSeq: Long? = null

    private val sentSuggestions = LinkedHashMap<String, String>()
    private var suggestCounter = 0L

    private var roomState: TogetherState? = null
        set(value) {
            field = value
            queueViewFlow.value = value?.toQueueView()
        }

    private var appliedState: TogetherState? = null

    private var pendingApply = false

    private var loadingTrackId: String? = null
    private val drift = DriftCorrector()
    private val nudger = DriftNudger()
    private var lastNudge = 1f
    private var lastRemoteAtMs = Long.MIN_VALUE / 2
    private var lastTickAtMs: Long? = null
    private var lastTickPosMs: Long? = null
    private var nearEnd = false
    private var lastDriftCheckAtMs = 0L
    private var outOfSyncSinceMs: Long? = null
    private var autoResyncAttempts = 0
    private var lastReadyTrackId: String? = null

    private class HostBarrier(
        val trackId: String,
        val expected: Set<String>,
        val startedAtMs: Long,
        val ready: MutableSet<String> = mutableSetOf(),
    )

    private var barrier: HostBarrier? = null
    private var barrierJob: Job? = null
    private var hostNearEnd = false

    private var hostPublicChoice: Boolean? = null

    private var hostGuestControlChoice: Boolean? = null
    private var hostGuestRequestsChoice: Boolean? = null
    private var lastAutoResyncAtMs = Long.MIN_VALUE / 2

    fun createRoom(
        isPublic: Boolean = true,
        title: String = "",
        description: String = "",
        coverBase64: String = "",
        guestControl: Boolean = false,
        guestRequests: Boolean = true,
    ) {
        if (!readyToStart()) return
        hostPublicChoice = isPublic
        hostGuestControlChoice = guestControl
        hostGuestRequestsChoice = guestRequests
        statusFlow.value = TogetherStatus.Connecting(null)
        scope.launch {
            when (val result = transport.createRoom(isPublic, title, description, coverBase64, guestControl, guestRequests)) {
                is CreateRoomResult.Ok -> {
                    if (statusFlow.value != TogetherStatus.Connecting(null)) return@launch
                    code = result.room.code
                    hostToken = result.room.hostToken
                    statusFlow.value = TogetherStatus.Connecting(result.room.code)
                    start()
                }
                is CreateRoomResult.Failed -> {
                    if (statusFlow.value == TogetherStatus.Connecting(null)) statusFlow.value = TogetherStatus.Failed(result.code)
                }
            }
        }
    }

    fun joinRoom(input: String) {
        if (!readyToStart()) return
        val normalized = normalizeRoomCode(input)
        if (normalized == null) {
            statusFlow.value = TogetherStatus.Failed("bad_code")
            return
        }
        code = normalized
        hostToken = null
        hostPublicChoice = null
        hostGuestControlChoice = null
        hostGuestRequestsChoice = null
        statusFlow.value = TogetherStatus.Connecting(normalized)
        start()
    }

    fun leave() {
        val s = socket
        if (s != null && connected) s.send(ClientMessage.Bye.encode())
        teardown()
        statusFlow.value = TogetherStatus.Idle
    }

    fun resync() {
        if (role != TogetherRole.Guest) return
        dlog("sinkron lagi")
        outOfSyncFlow.value = false
        outOfSyncSinceMs = null
        appliedState = null
        drift.reset()
        lastTickAtMs = null
        lastTickPosMs = null
        roomState?.let { applyToPlayer(it) }
    }

    fun setShareVolume(enabled: Boolean) {
        shareVolumeFlow.value = enabled
        lastSentVolume = null
        lastSeenVolume = null
        sendHostState(force = true)
    }

    fun setFollowVolume(enabled: Boolean) {
        followVolumeFlow.value = enabled
        lastAppliedHostVolume = null
        if (enabled) applyHostVolume(roomState?.volume)
    }

    private fun currentVolume(): Int? = if (shareVolumeFlow.value && CAP_VOLUME in serverCaps) player.systemVolumePercent()?.coerceIn(0, 100) else null

    private fun applyHostVolume(volume: Int?) {
        if (!followVolumeFlow.value || role != TogetherRole.Guest || volume == null || volume == lastAppliedHostVolume) return
        lastAppliedHostVolume = volume
        dlog("volume host -> $volume%")
        player.setSystemVolumePercent(volume)
    }

    fun debugReport(): String =
        buildString {
            appendLine("Aurely Dengar bareng - laporan debug")
            appendLine("protokol v$TOGETHER_PROTOCOL_VERSION; caps klien=${TOGETHER_CLIENT_CAPS.joinToString(",")}; caps server=${serverCaps.sorted().joinToString(",").ifEmpty { "-" }}")
            appendLine("status=${statusFlow.value::class.simpleName}; peran=${role?.name ?: "-"}; tersambung=$connected; pernahWelcome=$welcomedOnce; gagalBeruntun=$failedAttempts; restartBeruntun=$restartStreak")
            appendLine("jam: sinkron=${togetherClock.isSynced}; offset=${togetherClock.offsetMs ?: "-"}ms; rtt=${togetherClock.rttMs ?: "-"}ms")
            val room = statusFlow.value as? TogetherStatus.InRoom
            if (room != null) {
                appendLine("anggota=${room.members.size}: " + room.members.joinToString("; ") { "${it.role.name}[${it.caps.sorted().joinToString(",").ifEmpty { "lama" }}]" })
            }
            if (role == TogetherRole.Guest) {
                appendLine("tamu: tidakSinkron=${outOfSyncFlow.value}; lagu tak tersedia=${unavailableFlow.value}; seq=$lastSeq; syncOtomatis=$autoResyncAttempts; kecepatan=$lastNudge; ikutVolume=${followVolumeFlow.value}")
            } else if (role == TogetherRole.Host) {
                appendLine("host: seq=$hostSeq; barrier=${barrier != null}; bagikanVolume=${shareVolumeFlow.value}")
            }
            appendLine("setelan: barrier=${config.barrierTimeoutMs}ms; koreksiHost=${config.hostCorrectionMs}ms; cekDriftTamu=${config.guestDriftCheckMs}ms")
            appendLine("--- catatan (${debugLines.size} baris) ---")
            debugLines.forEach { appendLine(it) }
        }

    fun setRoomTitle(title: String) {
        if (role == TogetherRole.Host) send(ClientMessage.Settings(title = cleanRoomTitle(title)))
    }

    fun setRoomPublic(enabled: Boolean) {
        if (role != TogetherRole.Host) return
        hostPublicChoice = enabled
        statusFlow.value = withHostChoices(statusFlow.value)
        send(ClientMessage.Settings(isPublic = enabled))
    }

    fun setGuestControl(enabled: Boolean) {
        if (role != TogetherRole.Host) return
        hostGuestControlChoice = enabled
        statusFlow.value = withHostChoices(statusFlow.value)
        send(ClientMessage.Settings(guestControl = enabled))
    }

    fun setGuestRequests(enabled: Boolean) {
        if (role != TogetherRole.Host) return
        hostGuestRequestsChoice = enabled
        statusFlow.value = withHostChoices(statusFlow.value)
        send(ClientMessage.Settings(guestRequests = enabled))
    }

    private fun withHostChoices(status: TogetherStatus): TogetherStatus {
        if (status !is TogetherStatus.InRoom || status.role != TogetherRole.Host) return status
        return status.copy(
            isPublic = hostPublicChoice ?: status.isPublic,
            guestControl = hostGuestControlChoice ?: status.guestControl,
            guestRequests = hostGuestRequestsChoice ?: status.guestRequests,
        )
    }

    fun requestNewCode() {
        if (role == TogetherRole.Host) send(ClientMessage.NewCode)
    }

    fun setApproval(enabled: Boolean) {
        if (role == TogetherRole.Host) send(ClientMessage.Settings(approval = enabled))
    }

    fun setChatEnabled(enabled: Boolean) {
        if (role == TogetherRole.Host) send(ClientMessage.Settings(chat = enabled))
    }

    fun sendChat(
        text: String,
        replyTo: String? = null,
    ): Boolean {
        if (role == null) return false
        val status = statusFlow.value as? TogetherStatus.InRoom ?: return false
        if (!status.chatEnabled) return false
        val me = status.members.firstOrNull { it.id == status.you } ?: return false
        if (!me.acct || me.muted) return false
        val (rest, link) = splitChatLink(text)
        if (rest.isEmpty() && link == null) return false
        return send(ClientMessage.Chat(rest, link = link, reply = replyTo?.takeIf { it.isNotEmpty() }))
    }

    fun sendReaction(
        mid: String,
        emoji: String,
    ): Boolean {
        if (role == null || mid.isEmpty() || emoji !in TOGETHER_REACTIONS) return false
        val status = statusFlow.value as? TogetherStatus.InRoom
        if (status?.chatEnabled == false) return false
        if (status?.members?.firstOrNull { it.id == status.you }?.muted == true) return false
        return send(ClientMessage.React(mid, emoji))
    }

    fun setMuted(
        id: String,
        muted: Boolean,
    ) {
        if (role == TogetherRole.Host) send(ClientMessage.Mute(id, muted))
    }

    fun setChatOpen(open: Boolean) {
        chatOpen = open
        if (open) chatUnreadFlow.value = 0
    }

    private fun onChat(line: TogetherChatMessage) {
        val me = (statusFlow.value as? TogetherStatus.InRoom)?.you
        chatFlow.value = (chatFlow.value + line).takeLast(TOGETHER_MAX_CHAT_LOG)
        if (!chatOpen && line.fromId != me) chatUnreadFlow.value = chatUnreadFlow.value + 1
        if (line.fromId != me) chatIncomingFlow.tryEmit(line)
    }

    private fun onReaction(reaction: ServerMessage.Reaction) {
        val list = chatFlow.value
        val at = list.indexOfFirst { it.mid.isNotEmpty() && it.mid == reaction.mid }
        if (at < 0) return
        val line = list[at]
        val current = line.reactions[reaction.emoji].orEmpty()
        val next =
            if (reaction.on) {
                if (reaction.from in current) current else current + reaction.from
            } else {
                current - reaction.from
            }
        val reactions = if (next.isEmpty()) line.reactions - reaction.emoji else line.reactions + (reaction.emoji to next)
        chatFlow.value = list.toMutableList().also { it[at] = line.copy(reactions = reactions) }
    }

    fun setAccountsOnly(enabled: Boolean) {
        if (role == TogetherRole.Host) send(ClientMessage.Settings(accountsOnly = enabled))
    }

    fun decide(
        id: String,
        allow: Boolean,
    ) {
        if (role == TogetherRole.Host) send(ClientMessage.Decide(id, allow))
    }

    fun setAutoApproveSuggestions(enabled: Boolean) {
        autoApproveSuggestionsFlow.value = enabled
        if (enabled && role == TogetherRole.Host) {
            suggestionsFlow.value.map { it.sid }.forEach { answerSuggestion(it, true) }
        }
    }

    fun kick(id: String) {
        if (role == TogetherRole.Host) send(ClientMessage.Kick(id))
    }

    fun transfer(id: String) {
        if (role == TogetherRole.Host) send(ClientMessage.Transfer(id))
    }

    fun answerSuggestion(
        sid: String,
        accept: Boolean,
    ) {
        if (role != TogetherRole.Host) return
        val item = suggestionsFlow.value.firstOrNull { it.sid == sid } ?: return
        suggestionsFlow.value = suggestionsFlow.value.filterNot { it.sid == sid }
        val done = if (accept) TogetherRequestStatus.Accepted else TogetherRequestStatus.Denied
        songRequestsFlow.value = songRequestsFlow.value.map { if (it.suggestion.sid == sid && it.suggestion.fromId == item.fromId) it.copy(status = done) else it }
        send(ClientMessage.SuggestReply(sid, item.fromId, accept))
        if (accept) {
            item.tracks.forEach { player.dispatch(UserAction.AddToQueue(it.toTrack(), QueuePosition.End, fromSearch = true)) }
        }
    }

    fun addToQueueAsHost(tracks: List<Track>): Int {
        if (role != TogetherRole.Host) return 0
        val fresh =
            tracks
                .filter { it.externalUrl?.startsWith("local:") != true }
                .take(MAX_HOST_ADD)
        fresh.forEach { player.dispatch(UserAction.AddToQueue(it, QueuePosition.End, fromSearch = true)) }
        return fresh.size
    }

    fun suggest(track: Track): Boolean {
        if (role != TogetherRole.Guest || statusFlow.value !is TogetherStatus.InRoom) return false
        val item = track.toTogether()
        if (item.local || item.title.isBlank()) return false
        suggestCounter += 1
        val sid = "s$suggestCounter-${clock.nowMs()}".take(TOGETHER_MAX_SID)
        if (!send(ClientMessage.Suggest(sid, item))) return false
        sentSuggestions[sid] = item.title
        while (sentSuggestions.size > MAX_SENT_SUGGESTIONS) sentSuggestions.remove(sentSuggestions.keys.first())
        return true
    }

    fun suggestMany(
        tracks: List<Track>,
        label: String?,
    ): Int {
        if (role != TogetherRole.Guest || statusFlow.value !is TogetherStatus.InRoom) return 0
        var items =
            tracks
                .map { it.toTogether() }
                .filter { !it.local && it.title.isNotBlank() }
                .distinctBy { it.id }
                .take(TOGETHER_MAX_SUGGEST_TRACKS)
        if (items.isEmpty()) return 0
        suggestCounter += 1
        val sid = "s$suggestCounter-${clock.nowMs()}".take(TOGETHER_MAX_SID)
        val cleanLabel = label?.trim()?.takeIf { it.isNotEmpty() }
        var message = ClientMessage.Suggest(sid, items.first(), items.drop(1), cleanLabel)
        while (items.size > 1 && message.encode().length > TOGETHER_MAX_MESSAGE_CHARS - SUGGEST_ENCODE_MARGIN) {
            items = items.dropLast(1)
            message = ClientMessage.Suggest(sid, items.first(), items.drop(1), cleanLabel)
        }
        if (!send(message)) return 0
        sentSuggestions[sid] = cleanLabel ?: items.first().title
        while (sentSuggestions.size > MAX_SENT_SUGGESTIONS) sentSuggestions.remove(sentSuggestions.keys.first())
        return items.size
    }

    fun dismiss() {
        val s = statusFlow.value
        if (s is TogetherStatus.Ended || s is TogetherStatus.Failed) statusFlow.value = TogetherStatus.Idle
    }

    val inSession: Boolean
        get() =
            when (statusFlow.value) {
                is TogetherStatus.Connecting, is TogetherStatus.Waiting, is TogetherStatus.InRoom, is TogetherStatus.Reconnecting -> true
                else -> false
            }

    private fun readyToStart(): Boolean {
        if (inSession) return false
        if (!transport.isConfigured) {
            statusFlow.value = TogetherStatus.Failed(FAIL_UNCONFIGURED)
            return false
        }
        if (player.castActive()) {
            statusFlow.value = TogetherStatus.Failed(FAIL_CAST)
            return false
        }
        teardown()
        return true
    }

    private fun start() {
        scope.launch {
            me = identity()
            if (!inSession || code == null) return@launch
            snapshotJob = scope.launch { player.snapshot.collect { onSnapshot(it) } }
            connect()
        }
    }

    private fun connect() {
        val roomCode = code ?: return
        socket?.close(1000, "reconnect")
        generation += 1
        connected = false
        val gen = generation
        socket = transport.open(roomCode, listenerFor(gen))
    }

    private fun listenerFor(gen: Long): TogetherSocketListener =
        object : TogetherSocketListener {
            override fun onOpen() {
                scope.launch { if (gen == generation) handleOpen() }
            }

            override fun onMessage(text: String) {
                scope.launch { if (gen == generation) handleText(text) }
            }

            override fun onClosed(
                code: Int,
                reason: String,
            ) {
                scope.launch { if (gen == generation) handleClosed(code, reason) }
            }

            override fun onFailure(
                message: String?,
                httpStatus: Int?,
            ) {
                scope.launch { if (gen == generation) handleFailure(httpStatus) }
            }
        }

    private fun handleOpen() {
        connected = true
        dlog("terbuka")
        val id = me ?: return
        val gen = generation
        scope.launch {
            val token = if (id.isAccount) fetchIdToken(forceFreshToken) else null
            forceFreshToken = false
            if (gen != generation || !connected) return@launch
            send(
                ClientMessage.Hello(
                    name = id.displayName,
                    deviceId = id.memberId,
                    hostToken = hostToken,
                    idToken = token,
                    face = if (id.isAccount) null else id.face,
                ),
            )
            startClockSync()
        }
    }

    private suspend fun fetchIdToken(forceRefresh: Boolean): String? =
        try {
            withTimeoutOrNull(config.tokenTimeoutMs) { idToken(forceRefresh) }?.takeIf { it.isNotBlank() }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }

    private fun onAuthRejected() {
        if (code == null) return
        if (authRetried) {
            fail(FAIL_AUTH)
            return
        }
        authRetried = true
        forceFreshToken = true
        connect()
    }

    private fun handleText(text: String) {
        val message = decodeServerMessage(text) ?: return
        when (message) {
            is ServerMessage.Welcome -> onWelcome(message)
            is ServerMessage.SyncReply -> onSyncReply(message)
            is ServerMessage.StateBroadcast -> if (role == TogetherRole.Guest) onGuestState(message.state, fromWelcome = false)
            is ServerMessage.Members -> {
                statusFlow.value = reduceTogetherStatus(statusFlow.value, message, code)
                checkBarrier()
            }
            is ServerMessage.Ready -> onGuestReady(message)
            is ServerMessage.Restarting -> {
                restartRetryMs = message.retryMs
                dlog("server akan restart (retry ${message.retryMs}ms)")
            }
            is ServerMessage.Closed -> endSession(message.reason)
            is ServerMessage.Error -> onServerError(message.code)
            ServerMessage.Pending -> statusFlow.value = reduceTogetherStatus(statusFlow.value, message, code)
            is ServerMessage.Requests -> statusFlow.value = reduceTogetherStatus(statusFlow.value, message, code)
            is ServerMessage.Settings -> {
                message.isPublic?.let { hostPublicChoice = it }
                message.guestControl?.let { hostGuestControlChoice = it }
                message.guestRequests?.let { hostGuestRequestsChoice = it }
                statusFlow.value = withHostChoices(reduceTogetherStatus(statusFlow.value, message, code))
            }
            is ServerMessage.CodeChanged -> onCodeChanged(message.code)
            is ServerMessage.Suggestion -> onSuggestion(message)
            is ServerMessage.SuggestResult -> onSuggestResult(message)
            is ServerMessage.Control -> if (role == TogetherRole.Host) guestControlHandler?.invoke(message.act, message.posMs)
            is ServerMessage.RoleChanged -> onRoleChanged(message)
            is ServerMessage.Chat -> onChat(message.message)
            is ServerMessage.Reaction -> onReaction(message)
        }
    }

    private fun handleClosed(
        closeCode: Int,
        reason: String,
    ) {
        connected = false
        dlog("ditutup kode=$closeCode alasan=$reason")
        when (reason) {
            REASON_REPLACED -> endSession(REASON_REPLACED)
            "host_left", "expired", "kicked", "denied" -> endSession(reason)
            "auth" -> onAuthRejected()
            "bad_code", "full", "forbidden", "version", "too_big" -> fail(reason)
            "accounts_only", "blocked" -> if (welcomedOnce) endSession(reason) else fail(reason)
            "bye" -> Unit
            else -> if (closeCode == CLOSE_SERVICE_RESTART || closeCode == CLOSE_GOING_AWAY || reason == REASON_RESTART || restartRetryMs != null) scheduleRestartReconnect() else scheduleReconnect()
        }
    }

    private fun scheduleRestartReconnect() {
        if (code == null || reconnectJob?.isActive == true) return
        restartStreak += 1
        if (!welcomedOnce || restartStreak > config.maxRestartStreak) {
            restartRetryMs = null
            scheduleReconnect()
            return
        }
        syncJob?.cancel()
        val wait = (restartRetryMs ?: config.restartRetryMs).coerceIn(1_000L, 60_000L)
        restartRetryMs = null
        val r = role
        val c = code
        if (r != null && c != null) statusFlow.value = TogetherStatus.Reconnecting(c, r)
        dlog("server restart: sambung ulang ${wait}ms (#$restartStreak)")
        reconnectJob =
            scope.launch {
                delay(wait)
                if (code != null) connect()
            }
    }

    private fun handleFailure(httpStatus: Int?) {
        connected = false
        dlog("gagal sambung http=${httpStatus ?: "-"}")
        when (httpStatus) {
            400, 404 -> fail("bad_code")
            426 -> fail(FAIL_NETWORK)
            else -> scheduleReconnect()
        }
    }

    private fun scheduleReconnect() {
        if (code == null || reconnectJob?.isActive == true) return
        syncJob?.cancel()
        failedAttempts += 1
        if (!welcomedOnce && failedAttempts >= config.maxInitialAttempts) {
            fail(FAIL_NETWORK)
            return
        }
        val r = role
        val c = code
        if (welcomedOnce && r != null && c != null) statusFlow.value = TogetherStatus.Reconnecting(c, r)
        val wait = config.backoffMs.getOrElse(failedAttempts - 1) { config.backoffMs.last() }
        dlog("sambung ulang #$failedAttempts dalam ${wait}ms")
        reconnectJob =
            scope.launch {
                delay(wait)
                if (code != null) connect()
            }
    }

    private fun onServerError(errorCode: String) {
        when (errorCode) {
            "rate" -> Unit
            "need_account" -> Unit
            "chat_off" -> Unit
            "muted" -> Unit
            FAIL_AUTH -> onAuthRejected()
            else -> fail(errorCode)
        }
    }

    private fun fail(reason: String) {
        dlog("gagal alasan=$reason")
        teardown()
        statusFlow.value = TogetherStatus.Failed(reason)
    }

    private fun endSession(reason: String) {
        dlog("sesi berakhir alasan=$reason")
        val wasGuest = role == TogetherRole.Guest
        val followed = wasGuest && !outOfSyncFlow.value
        teardown()
        if (followed && reason != REASON_REPLACED) remote(UserAction.Pause)
        statusFlow.value = TogetherStatus.Ended(reason)
    }

    private fun teardown() {
        generation += 1
        socket?.close(1000, "bye")
        socket = null
        connected = false
        syncJob?.cancel()
        tickJob?.cancel()
        reconnectJob?.cancel()
        snapshotJob?.cancel()
        syncJob = null
        tickJob = null
        reconnectJob = null
        snapshotJob = null
        code = null
        hostToken = null
        hostPublicChoice = null
        hostGuestControlChoice = null
        hostGuestRequestsChoice = null
        role = null
        welcomedOnce = false
        failedAttempts = 0
        authRetried = false
        forceFreshToken = false
        togetherClock.reset()
        hostSeq = 0
        lastSentSig = null
        clearBarrier()
        lastReadyTrackId = null
        lastSeq = null
        roomState = null
        hostQueueKey = null
        appliedState = null
        pendingApply = false
        loadingTrackId = null
        drift.reset()
        lastTickAtMs = null
        lastTickPosMs = null
        nearEnd = false
        outOfSyncFlow.value = false
        unavailableFlow.value = false
        suggestionsFlow.value = emptyList()
        songRequestsFlow.value = emptyList()
        sentSuggestions.clear()
        chatFlow.value = emptyList()
        chatUnreadFlow.value = 0
        chatOpen = false
        releaseNudge()
    }

    private fun send(message: ClientMessage): Boolean {
        val s = socket ?: return false
        if (!connected) return false
        return s.send(message.encode())
    }

    private fun startClockSync() {
        syncJob?.cancel()
        syncJob =
            scope.launch {
                repeat(TogetherClock.INITIAL_ROUNDS) {
                    send(ClientMessage.Sync(clock.nowMs()))
                    delay(config.initialSyncGapMs)
                }
                while (isActive) {
                    delay(config.resyncIntervalMs)
                    send(ClientMessage.Sync(clock.nowMs()))
                }
            }
    }

    private fun onSyncReply(reply: ServerMessage.SyncReply) {
        togetherClock.add(ClockSample(c0 = reply.c0, c1 = clock.nowMs(), s = reply.s))
        if (pendingApply && togetherClock.isSynced) {
            pendingApply = false
            roomState?.let { if (!outOfSyncFlow.value) applyToPlayer(it) }
        }
        refreshFlags()
    }

    private fun serverNow(): Long? = togetherClock.serverNow(clock.nowMs())

    private fun onCodeChanged(newCode: String) {
        if (statusFlow.value !is TogetherStatus.InRoom) return
        code = newCode
        statusFlow.value = reduceTogetherStatus(statusFlow.value, ServerMessage.CodeChanged(newCode), newCode)
        dlog("kode room diganti")
    }

    private fun onWelcome(welcome: ServerMessage.Welcome) {
        val firstTime = !welcomedOnce
        welcomedOnce = true
        failedAttempts = 0
        restartStreak = 0
        restartRetryMs = null
        serverCaps = welcome.caps
        lastSentVolume = null
        lastSeenVolume = null
        lastAppliedHostVolume = null
        dlog("welcome peran=${welcome.role.name} anggota=${welcome.members.size} capsServer=${welcome.caps.sorted().joinToString(",").ifEmpty { "-" }}")
        authRetried = false
        reconnectJob?.cancel()
        role = welcome.role
        if (welcome.role == TogetherRole.Guest) hostToken = null
        statusFlow.value = withHostChoices(reduceTogetherStatus(statusFlow.value, welcome, code))
        if (!welcome.chat) {
            chatFlow.value = emptyList()
            chatUnreadFlow.value = 0
        } else if (welcome.chatLog.isNotEmpty()) {
            chatFlow.value = welcome.chatLog.takeLast(TOGETHER_MAX_CHAT_LOG)
        }
        startTicks()
        when (welcome.role) {
            TogetherRole.Host -> {
                hostSeq = maxOf(hostSeq, welcome.state?.seq ?: 0L)
                lastSentSig = null
                refreshHostQueueView()
                sendHostState(force = true)
            }
            TogetherRole.Guest -> {
                if (firstTime) outOfSyncFlow.value = false
                welcome.state?.let { onGuestState(it, fromWelcome = true) }
            }
        }
        refreshFlags()
    }

    private fun startTicks() {
        tickJob?.cancel()
        lastTickAtMs = null
        lastTickPosMs = null
        tickJob =
            scope.launch {
                while (isActive) {
                    delay(config.tickMs)
                    when (role) {
                        TogetherRole.Host -> hostTick()
                        TogetherRole.Guest -> guestTick()
                        null -> Unit
                    }
                }
            }
    }

    private fun onSnapshot(snapshot: PlayerSnapshot) {
        when (role) {
            TogetherRole.Host -> onHostSnapshot(snapshot)
            TogetherRole.Guest -> onGuestSnapshot(snapshot.state)
            null -> Unit
        }
    }

    var guestControlHandler: ((act: String, posMs: Long?) -> Unit)? = null

    fun sendGuestControl(act: String, posMs: Long? = null): Boolean {
        val st = statusFlow.value as? TogetherStatus.InRoom ?: return false
        if (st.role != TogetherRole.Guest || !st.guestControl) return false
        return send(ClientMessage.Control(act, posMs))
    }

    private fun onSuggestion(message: ServerMessage.Suggestion) {
        if (role != TogetherRole.Host) return
        val list = suggestionsFlow.value
        if (list.any { it.sid == message.sid && it.fromId == message.from }) return
        val item = TogetherSuggestion(message.sid, message.from, message.name, message.track, message.more, message.label)
        suggestionsFlow.value = (list + item).takeLast(MAX_SUGGESTIONS)
        songRequestsFlow.value = (songRequestsFlow.value + TogetherSongRequest(item, TogetherRequestStatus.Pending)).takeLast(MAX_SONG_REQUESTS)
        if (autoApproveSuggestionsFlow.value) answerSuggestion(item.sid, true)
    }

    private fun onSuggestResult(message: ServerMessage.SuggestResult) {
        val title = sentSuggestions.remove(message.sid) ?: return
        suggestResultsFlow.tryEmit(TogetherSuggestResult(title, message.accept))
    }

    private fun onRoleChanged(message: ServerMessage.RoleChanged) {
        if (statusFlow.value !is TogetherStatus.InRoom || message.role == role) return
        statusFlow.value = reduceTogetherStatus(statusFlow.value, message, code)
        outOfSyncFlow.value = false
        unavailableFlow.value = false
        roomState = null
        appliedState = null
        pendingApply = false
        loadingTrackId = null
        nearEnd = false
        drift.reset()
        lastTickAtMs = null
        lastTickPosMs = null
        lastSentSig = null
        releaseNudge()
        clearBarrier()
        lastReadyTrackId = null
        suggestionsFlow.value = emptyList()
        songRequestsFlow.value = emptyList()
        when (message.role) {
            TogetherRole.Host -> {
                hostToken = message.hostToken
                role = TogetherRole.Host
                lastSeq = null
                hostSeq = maxOf(hostSeq, message.seq)
                refreshHostQueueView()
                sendHostState(force = true)
            }
            TogetherRole.Guest -> {
                hostToken = null
                role = TogetherRole.Guest
                lastSeq = message.seq
            }
        }
        refreshFlags()
    }

    private data class HostSig(
        val trackId: String?,
        val playing: Boolean,
        val queueIds: List<String>,
        val index: Int?,
        val repeat: String,
        val shuffle: Boolean,
    )

    private fun hostSigOf(snapshot: PlayerSnapshot): HostSig {
        val st = snapshot.state
        return HostSig(
            trackId = st.currentTrack?.id?.value,
            playing = hostPlaying(st.status) && barrier == null,
            queueIds = st.queue.map { it.id.value },
            index = st.currentIndex,
            repeat = snapshot.queueState.repeat.storedName,
            shuffle = snapshot.queueState.shuffle,
        )
    }

    private fun hostPlaying(status: PlaybackStatus): Boolean = status == PlaybackStatus.Playing || status == PlaybackStatus.Buffering

    private fun onHostSnapshot(snapshot: PlayerSnapshot) {
        val st = snapshot.state
        updateBarrier(st)
        val sig = hostSigOf(snapshot)
        updateHostQueueView(snapshot, sig)
        if (sig != lastSentSig) sendHostState(force = false)
    }

    private var hostQueueKey: Triple<String?, List<String>, Int?>? = null

    private fun refreshHostQueueView() {
        val snapshot = player.snapshot.value
        updateHostQueueView(snapshot, hostSigOf(snapshot), force = true)
    }

    private fun updateHostQueueView(
        snapshot: PlayerSnapshot,
        sig: HostSig,
        force: Boolean = false,
    ) {
        val key = Triple(sig.trackId, sig.queueIds, sig.index)
        if (!force && key == hostQueueKey) return
        hostQueueKey = key
        val st = snapshot.state
        val idx = st.currentIndex
        val upcoming =
            if (idx != null && idx in st.queue.indices) {
                st.queue.subList(idx + 1, st.queue.size).take(TOGETHER_MAX_QUEUE).map { it.toTogether() }
            } else {
                emptyList()
            }
        queueViewFlow.value =
            if (st.currentTrack == null && st.queue.isEmpty()) null else TogetherQueueView(st.currentTrack?.toTogether(), upcoming)
    }

    private fun guestIds(): Set<String> {
        val s = statusFlow.value as? TogetherStatus.InRoom ?: return emptySet()
        return s.members.filter { it.role == TogetherRole.Guest && it.id != s.you }.mapTo(mutableSetOf()) { it.id }
    }

    private fun barrierGuestIds(): Set<String> {
        if (CAP_READY !in serverCaps) return emptySet()
        val s = statusFlow.value as? TogetherStatus.InRoom ?: return emptySet()
        return s.members.filter { it.role == TogetherRole.Guest && it.id != s.you && CAP_READY in it.caps }.mapTo(mutableSetOf()) { it.id }
    }

    private fun updateBarrier(st: PlaybackState) {
        if (role != TogetherRole.Host) return
        val track = st.currentTrack
        if (track == null) {
            clearBarrier()
            return
        }
        val id = track.id.value
        val current = barrier
        if (current != null) {
            if (current.trackId == id) {
                if (hostPlaying(st.status)) {
                    if (clock.nowMs() - current.startedAtMs < config.barrierReassertMs) player.dispatch(UserAction.Pause) else clearBarrier()
                }
                return
            }
            clearBarrier()
        }
        beginBarrierIfNeeded(st, track.toTogether())
    }

    private fun beginBarrierIfNeeded(
        st: PlaybackState,
        track: TogetherTrack,
    ) {
        if (!connected || track.local || hostNearEnd) return
        val sent = lastSentSig ?: return
        if (sent.trackId == track.id) return
        if (!(st.status.isActive || st.status == PlaybackStatus.Resolving)) return
        val guests = barrierGuestIds()
        if (guests.isEmpty()) return
        val b = HostBarrier(track.id, guests, clock.nowMs())
        barrier = b
        dlog("barrier mulai menunggu ${guests.size} tamu")
        player.dispatch(UserAction.Pause)
        barrierJob?.cancel()
        barrierJob =
            scope.launch {
                delay(config.barrierTimeoutMs)
                if (barrier === b) {
                    dlog("barrier habis waktu: siap ${b.ready.size}/${b.expected.size}")
                    releaseBarrier()
                }
            }
    }

    private fun clearBarrier() {
        barrier = null
        barrierJob?.cancel()
        barrierJob = null
    }

    private fun releaseBarrier() {
        val b = barrier ?: return
        clearBarrier()
        dlog("barrier lepas: siap ${b.ready.size}/${b.expected.size}")
        if (role == TogetherRole.Host && player.snapshot.value.state.currentTrack?.id?.value == b.trackId) {
            player.dispatch(UserAction.Resume)
        }
    }

    private fun checkBarrier() {
        val b = barrier ?: return
        val present = guestIds()
        if (b.expected.all { it !in present || it in b.ready }) releaseBarrier()
    }

    private fun onGuestReady(message: ServerMessage.Ready) {
        val b = barrier ?: return
        if (role != TogetherRole.Host || message.tid != b.trackId) return
        b.ready.add(message.from)
        checkBarrier()
    }

    private fun hostTick() {
        if (!connected) return
        val st = player.snapshot.value.state
        val durMs = st.currentTrack?.durationSeconds?.let { it * 1_000L }
        hostNearEnd = durMs != null && durMs - player.positionMs() < config.nearEndMs
        val volume = currentVolume()
        if (volume != lastSentVolume && volume == lastSeenVolume) sendHostState(force = true)
        lastSeenVolume = volume
        if (st.currentTrack == null) return
        val now = clock.nowMs()
        val expected = lastSentPosMs + if (lastSentPlaying) now - lastSentAtMs else 0L
        val actual = player.positionMs()
        val jumped = kotlin.math.abs(actual - expected) > config.hostSeekJumpMs
        val due = lastSentPlaying && now - lastSentAtMs >= config.hostCorrectionMs
        if (jumped || due) sendHostState(force = true)
    }

    private fun sendHostState(force: Boolean) {
        if (!connected || role != TogetherRole.Host) return
        val snapshot = player.snapshot.value
        val sig = hostSigOf(snapshot)
        val previous = lastSentSig
        if (!force && sig == previous) return
        val includeQueue = previous == null || previous.queueIds != sig.queueIds || previous.index != sig.index
        val st = snapshot.state
        val posMs = if (st.currentTrack == null) 0L else player.positionMs().coerceAtLeast(0L)
        val volume = currentVolume()
        val hostMs = if (st.currentTrack == null) null else serverNow()
        val (queue, index) = if (includeQueue) queueWindow(st) else null to null
        val state =
            TogetherState(
                seq = hostSeq + 1,
                track = st.currentTrack?.toTogether(),
                playing = sig.playing && st.currentTrack != null,
                posMs = posMs,
                queue = queue,
                index = index,
                repeat = sig.repeat,
                shuffle = sig.shuffle,
                hostMs = hostMs,
                volume = volume,
            )
        if (!send(ClientMessage.StateUpdate(state))) return
        dlog("kirim state seq=${state.seq} memutar=${state.playing} pos=${state.posMs}ms${if (volume != null) " vol=$volume" else ""}")
        lastSentVolume = volume
        hostSeq += 1
        lastSentSig = sig
        lastSentAtMs = clock.nowMs()
        lastSentPosMs = posMs
        lastSentPlaying = state.playing
    }

    private fun queueWindow(st: PlaybackState): Pair<List<TogetherTrack>?, Int?> {
        val idx = st.currentIndex
        val all = st.queue
        if (all.isEmpty() || idx == null || idx !in all.indices) return null to null
        if (all.size <= TOGETHER_MAX_QUEUE) return all.map { it.toTogether() } to idx
        val startAt = (idx - QUEUE_BEHIND).coerceIn(0, all.size - TOGETHER_MAX_QUEUE)
        return all.subList(startAt, startAt + TOGETHER_MAX_QUEUE).map { it.toTogether() } to idx - startAt
    }

    private fun onGuestState(
        incoming: TogetherState,
        fromWelcome: Boolean,
    ) {
        val last = lastSeq
        val accepted = if (fromWelcome) last == null || incoming.seq >= last else acceptSeq(last, incoming.seq)
        if (!accepted) return
        lastSeq = incoming.seq
        val merged = mergeQueue(roomState, incoming)
        roomState = merged
        dlog("terima state seq=${incoming.seq} memutar=${incoming.playing} pos=${incoming.posMs}ms${if (fromWelcome) " (welcome)" else ""}")
        applyHostVolume(merged.volume)
        if (outOfSyncFlow.value) {
            outOfSyncFlow.value = false
            outOfSyncSinceMs = null
            appliedState = null
            drift.reset()
        }
        if (!togetherClock.isSynced) {
            pendingApply = true
            refreshFlags()
            return
        }
        applyToPlayer(merged)
    }

    private fun mergeQueue(
        previous: TogetherState?,
        incoming: TogetherState,
    ): TogetherState {
        val queue = if (incoming.track == null) null else incoming.queue ?: previous?.queue
        val trackId = incoming.track?.id
        val index =
            incoming.index?.takeIf { queue != null && it in queue.indices && queue[it].id == trackId }
                ?: queue?.indexOfFirst { it.id == trackId }?.takeIf { it >= 0 }
        return incoming.copy(queue = queue, index = index)
    }

    private fun applyToPlayer(next: TogetherState) {
        val cur = player.snapshot.value.state
        val playerTrackId = cur.currentTrack?.id?.value
        val nextTrack = next.track
        val base: TogetherState? =
            when {
                nextTrack != null && playerTrackId == nextTrack.id && cur.status != PlaybackStatus.Error ->
                    (appliedState ?: next).copy(track = nextTrack, playing = guestPlaying(cur.status), queue = appliedState?.queue)
                playerTrackId != appliedState?.track?.id -> null
                else -> appliedState
            }
        appliedState = next
        if (nextTrack != null && playerTrackId == nextTrack.id && (cur.status == PlaybackStatus.Playing || cur.status == PlaybackStatus.Paused)) {
            sendReady(nextTrack.id)
        }
        val steps = guestStepsFor(base, next)
        for (step in steps) {
            when (step) {
                GuestStep.Stop -> {
                    unavailableFlow.value = false
                    loadingTrackId = null
                    remote(UserAction.Stop)
                }
                GuestStep.LoadTrack -> loadTrack(next)
                GuestStep.Pause -> remote(UserAction.Pause)
                GuestStep.Resume -> remote(UserAction.Resume)
                GuestStep.SeekCheck -> correctDrift(immediate = true)
                GuestStep.UpdateQueue -> Unit
            }
        }
        refreshFlags()
    }

    private fun guestPlaying(status: PlaybackStatus): Boolean = status.isActive || status == PlaybackStatus.Resolving

    private fun loadTrack(next: TogetherState) {
        val track = next.track ?: return
        if (track.local) {
            unavailableFlow.value = true
            loadingTrackId = null
            remote(UserAction.Pause)
            return
        }
        unavailableFlow.value = false
        val queue = next.queue
        val index = next.index
        val (tracks, startIndex) =
            if (queue != null && index != null && index in queue.indices && queue[index].id == track.id) {
                val playable = queue.filterNot { it.local }
                val at = playable.indexOfFirst { it.id == track.id }
                if (at >= 0) playable.map { it.toTrack() } to at else listOf(track.toTrack()) to 0
            } else {
                listOf(track.toTrack()) to 0
            }
        val target = serverNow()?.let { targetPositionMs(next, it) } ?: next.posMs
        loadingTrackId = track.id
        drift.reset()
        remote(UserAction.PlayQueue(tracks, startIndex, startAtSeconds = target / 1000.0))
        if (!next.playing) remote(UserAction.Pause)
    }

    private fun correctDrift(immediate: Boolean) {
        if (outOfSyncFlow.value || unavailableFlow.value) return
        val state = appliedState ?: return
        if (state.track == null) return
        val cur = player.snapshot.value.state
        if (cur.currentTrack?.id?.value != state.track.id) return
        if (cur.status != PlaybackStatus.Playing && cur.status != PlaybackStatus.Paused) return
        val now = serverNow() ?: return
        val target = targetPositionMs(state, now)
        val local = player.positionMs()
        lastDriftCheckAtMs = clock.nowMs()
        val tightMs = if (immediate && cur.status == PlaybackStatus.Paused) config.pausedSeekThresholdMs else null
        when (val decision = drift.decide(local, target, clock.nowMs(), immediate, tightMs)) {
            is SyncDecision.Seek -> {
                dlog("koreksi drift: seek selisih=${decision.toMs - local}ms${if (immediate) " (segera)" else ""}")
                releaseNudge()
                remote(UserAction.Seek(decision.toMs / 1000.0))
                lastTickPosMs = decision.toMs
                lastTickAtMs = clock.nowMs()
            }
            SyncDecision.InSync, SyncDecision.Wait -> Unit
        }
    }

    private fun guestTick() {
        val now = clock.nowMs()
        val cur = player.snapshot.value.state
        val pos = player.positionMs()
        val duration = cur.currentTrack?.durationSeconds?.let { it * 1_000L }
        nearEnd = duration != null && duration - pos < config.nearEndMs
        val prevAt = lastTickAtMs
        val prevPos = lastTickPosMs
        if (prevAt != null && prevPos != null && cur.status == PlaybackStatus.Playing && loadingTrackId == null) {
            val expected = prevPos + (now - prevAt)
            val recentRemote = now - lastRemoteAtMs < config.remoteGraceMs
            if (!recentRemote && !outOfSyncFlow.value && kotlin.math.abs(pos - expected) > config.guestLocalSeekJumpMs) {
                markOutOfSync()
            }
        }
        if (outOfSyncFlow.value) {
            val since = outOfSyncSinceMs ?: now.also { outOfSyncSinceMs = it }
            val settled = cur.status != PlaybackStatus.Resolving && cur.status != PlaybackStatus.Loading && cur.status != PlaybackStatus.Buffering
            val wait = autoResyncDelayMs(autoResyncAttempts, config.autoResyncMs)
            if (settled && now - since >= wait && now - lastAutoResyncAtMs >= wait) {
                autoResyncAttempts += 1
                lastAutoResyncAtMs = now
                outOfSyncSinceMs = null
                resync()
                return
            }
        } else {
            outOfSyncSinceMs = null
            if (autoResyncAttempts > 0 && now - lastAutoResyncAtMs >= config.autoResyncResetMs) autoResyncAttempts = 0
        }
        lastTickAtMs = now
        lastTickPosMs = pos
        if (now - lastDriftCheckAtMs >= config.guestDriftCheckMs) correctDrift(immediate = false)
        nudgeDrift()
        refreshFlags()
    }

    private fun nudgeDrift() {
        val state = appliedState
        val cur = player.snapshot.value.state
        val eligible =
            state != null && state.playing && state.track != null &&
                !outOfSyncFlow.value && !unavailableFlow.value && loadingTrackId == null &&
                cur.currentTrack?.id?.value == state.track.id && cur.status == PlaybackStatus.Playing
        val now = serverNow()
        if (!eligible || state == null || now == null) {
            releaseNudge()
            return
        }
        val factor = nudger.factorFor(player.positionMs() - targetPositionMs(state, now))
        if (factor != lastNudge) {
            lastNudge = factor
            player.nudgeSpeed(factor)
        }
    }

    private fun releaseNudge() {
        nudger.reset()
        if (lastNudge != 1f) {
            lastNudge = 1f
            player.nudgeSpeed(1f)
        }
    }

    private fun onGuestSnapshot(cur: PlaybackState) {
        val expected = appliedState ?: return
        if (outOfSyncFlow.value) return
        val now = clock.nowMs()
        val recentRemote = now - lastRemoteAtMs < config.remoteGraceMs
        val curId = cur.currentTrack?.id?.value
        val loading = loadingTrackId
        if (loading != null) {
            when {
                curId == loading && (cur.status == PlaybackStatus.Playing || cur.status == PlaybackStatus.Paused) -> {
                    loadingTrackId = null
                    sendReady(loading)
                    correctDrift(immediate = true)
                }
                curId == loading && cur.status == PlaybackStatus.Error -> {
                    loadingTrackId = null
                    unavailableFlow.value = true
                    sendReady(loading)
                }
                curId != loading && now - lastRemoteAtMs >= config.loadGraceMs -> markOutOfSync()
            }
            refreshFlags()
            return
        }
        if (expected.track != null && cur.status == PlaybackStatus.Idle && curId == null) {
            leave()
            return
        }
        if (unavailableFlow.value) {
            if (cur.status == PlaybackStatus.Playing && !recentRemote) markOutOfSync()
            return
        }
        if (cur.status == PlaybackStatus.Error && curId == expected.track?.id) {
            unavailableFlow.value = true
            return
        }
        if (curId != expected.track?.id) {
            if (!recentRemote && !nearEnd && cur.status != PlaybackStatus.Ended) markOutOfSync()
            return
        }
        if (recentRemote) return
        val localActive = cur.status.isActive
        when {
            expected.playing && cur.status == PlaybackStatus.Paused -> markOutOfSync()
            !expected.playing && localActive && cur.status == PlaybackStatus.Playing -> markOutOfSync()
        }
    }

    private fun sendReady(trackId: String) {
        if (role != TogetherRole.Guest || CAP_READY !in serverCaps || lastReadyTrackId == trackId) return
        lastReadyTrackId = trackId
        send(ClientMessage.Ready(trackId))
    }

    private fun markOutOfSync() {
        if (role != TogetherRole.Guest || outOfSyncFlow.value) return
        outOfSyncFlow.value = true
        outOfSyncSinceMs = clock.nowMs()
        dlog("tidak sinkron")
        loadingTrackId = null
        releaseNudge()
        refreshFlags()
    }

    private fun remote(event: PlayerEvent) {
        lastRemoteAtMs = clock.nowMs()
        player.dispatch(event)
    }

    private fun refreshFlags() {
        val s = statusFlow.value as? TogetherStatus.InRoom ?: return
        val syncing =
            when (role) {
                TogetherRole.Guest -> !togetherClock.isSynced || pendingApply || loadingTrackId != null
                else -> false
            }
        val weak = togetherClock.isWeak
        if (s.syncing != syncing || s.weakConnection != weak) statusFlow.value = s.copy(syncing = syncing, weakConnection = weak)
    }

    companion object {
        const val FAIL_AUTH: String = "auth"
        const val FAIL_UNCONFIGURED: String = "unconfigured"

        const val FAIL_CAST: String = "cast"

        const val FAIL_NETWORK: String = "network"

        const val REASON_HOST_STOPPED: String = "host_stopped"

        const val REASON_REPLACED: String = "replaced"

        private const val CLOSE_SERVICE_RESTART = 1012
        private const val CLOSE_GOING_AWAY = 1001

        const val REASON_RESTART: String = "restart"

        private const val QUEUE_BEHIND = 20

        const val MAX_SUGGESTIONS: Int = 10
        const val MAX_SONG_REQUESTS: Int = 100

        const val MAX_HOST_ADD: Int = 100

        private const val MAX_SENT_SUGGESTIONS = 10
        private const val SUGGEST_RESULT_BUFFER = 4
        private const val CHAT_INCOMING_BUFFER = 16
        private const val SUGGEST_ENCODE_MARGIN = 500
    }
}
