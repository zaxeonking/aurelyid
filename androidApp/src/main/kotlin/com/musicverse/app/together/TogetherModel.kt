package com.musicverse.app.together

import android.os.SystemClock
import com.musicverse.app.playback.PlaybackHost
import com.musicverse.shared.data.storage.KeyValueStore
import com.musicverse.shared.domain.player.PlayerEvent
import com.musicverse.shared.domain.player.PlaybackStatus
import com.musicverse.shared.domain.player.PlayerSnapshot
import com.musicverse.shared.domain.player.UserAction
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.together.PublicChatPhase
import com.musicverse.shared.together.PublicChatState
import com.musicverse.shared.together.TogetherChatMessage
import com.musicverse.shared.together.TogetherPublicChat
import com.musicverse.shared.together.MonotonicClock
import com.musicverse.shared.together.TogetherAccountInfo
import com.musicverse.shared.together.TogetherController
import com.musicverse.shared.together.TogetherIdentity
import com.musicverse.shared.together.TogetherIdentityStore
import com.musicverse.shared.together.TogetherPlayer
import com.musicverse.shared.together.TogetherQueueView
import com.musicverse.shared.together.TogetherRole
import com.musicverse.shared.together.TogetherStatus
import com.musicverse.shared.together.locksGuestControls
import com.musicverse.shared.together.TogetherSuggestResult
import com.musicverse.shared.together.TogetherSuggestion
import com.musicverse.shared.together.withAccount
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

/**
 * Pemegang Listen Together tingkat aplikasi (tahap C). SATU instance per proses (`MusicVerseApp.togetherModel`), hidup
 * selama proses, bukan selama Activity: koneksi tetap jalan saat musik diputar di latar (catatan 8.2 "Layanan latar").
 * UI tahap D (`TogetherSheet`) hanya memakai fungsi dan flow di sini.
 *
 * Threading: dibuat dan dipakai di thread utama (dispatcher coordinator, D12-5); controller ikut thread utama.
 */
/** Pintu masuk halaman Dengar bareng: buat room atau gabung (dipilih di popup Beranda). */
enum class TogetherStartMode { Create, Join }

/** Hasil [TogetherModel.shareRoomToPublicChat]. */
sealed interface RoomShareResult {
    /** Tautan sudah muncul di chat publik. */
    data object Sent : RoomShareResult

    /** Chat publik hanya bisa ditulis akun yang masuk. */
    data object NeedAccount : RoomShareResult

    /** Room ini baru saja dibagikan (di perangkat ini atau menurut server); coba lagi sekitar [minutes] menit lagi. */
    data class Cooldown(val minutes: Int) : RoomShareResult

    /** Tidak tersambung, terlalu cepat, atau tidak ada konfirmasi dari server. */
    data object Failed : RoomShareResult
}

class TogetherModel(
    private val host: PlaybackHost,
    settings: KeyValueStore,
    baseUrl: String,
    /** Tahap F: profil akun MusicVerse yang sedang masuk (null = belum masuk). Dipakai sebagai nama/foto di room bila [useAccount]. */
    val account: StateFlow<TogetherAccountInfo?> = MutableStateFlow(null),
    /** Tahap F: ID token Firebase untuk `hello` (parameter = paksa token baru). null = tidak ada token / belum masuk. */
    private val idToken: suspend (forceRefresh: Boolean) -> String? = { null },
    /** Volume media perangkat 0-100 (persen); null = tidak bisa dibaca. Dipakai host untuk membagikan volume. */
    private val systemVolume: () -> Int? = { null },
    /** Setel volume media perangkat (0-100). Dipakai tamu yang menyalakan "ikuti volume host". */
    private val setSystemVolume: (Int) -> Unit = {},
    /**
     * Ringkasan dengar milik sendiri (nama tampil -> ringkasan) untuk kartu profil di chat publik; dihitung dari riwayat putar di perangkat.
     * null = tidak ada. Dipanggil tiap chat publik tersambung sebagai akun.
     */
    private val profileSource: suspend (displayName: String) -> com.musicverse.shared.together.PublicProfileSummary? = { null },
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val identityStore = TogetherIdentityStore(settings)
    private val togetherTransport = OkHttpTogetherTransport(baseUrl)
    private val publicRoomsFlow = MutableStateFlow<List<PublicTogetherRoom>>(emptyList())

    /** Dideklarasikan sebelum blok `init` mana pun (dispatcher Main.immediate bisa menjalankan coroutine init seketika). */
    private val blockedChatFlow = MutableStateFlow<Set<String>>(emptySet())
    val publicRooms: StateFlow<List<PublicTogetherRoom>> get() = publicRoomsFlow

    /** false sampai pengambilan direktori room publik yang pertama selesai (berhasil atau gagal); dipakai untuk menampilkan loading. */
    private val publicRoomsLoadedFlow = MutableStateFlow(false)
    val publicRoomsLoaded: StateFlow<Boolean> get() = publicRoomsLoadedFlow

    /** Ambil direktori room publik dari Worker; gagal jaringan tidak menghapus room yang sudah terlihat. */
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

            // Perintah dari room harus lolos kunci tamu: pakai jalur sistem, bukan jalur aksi pengguna.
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

    /**
     * Chat PUBLIK (satu ruang untuk semua pengguna), terpisah dari room: tersambung hanya selagi layarnya tampil
     * ([startPublicChat] / [stopPublicChat]). Memakai identitas dan ID token yang sama dengan room.
     */
    private val publicChat =
        TogetherPublicChat(
            scope = scope,
            transport = togetherTransport,
            identity = this::currentIdentity,
            idToken = idToken,
        )

    init {
        // Akun yang tersambung ke chat publik mengunggah ringkasan dengarnya sendiri, supaya orang lain bisa membuka kartu profilnya.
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

    /** Profil anggota chat publik yang sudah diminta (id tampilan -> Loading / Found / Missing). */
    val publicProfiles: StateFlow<Map<String, com.musicverse.shared.together.PublicProfileEntry>> get() = publicChat.profiles

    /** Minta profil pengirim [id] (`TogetherChatMessage.fromId`) dari server; hasilnya muncul di [publicProfiles]. */
    fun requestPublicProfile(
        id: String,
        refresh: Boolean = false,
    ) = publicChat.requestProfile(id, refresh)

    /**
     * Identitas untuk `hello`: tamu (nama + emoji tersimpan) atau, bila ada akun yang masuk dan pengguna tidak memilih "tamu",
     * akun (nama depan + foto profil, token dikirim controller). Dibaca tiap sambungan, jadi pilihan baru berlaku di room berikutnya.
     */
    private suspend fun currentIdentity(): TogetherIdentity {
        val guest = identityStore.current()
        val useAccount = settingsStore.get(KEY_USE_ACCOUNT) != "0"
        return if (useAccount) guest.withAccount(account.value) else guest
    }

    private val useAccountFlow = MutableStateFlow(true)

    /** Tahap F: pakai akun yang masuk sebagai identitas di room (bawaan hidup). Mati = masuk sebagai tamu walau sedang login. */
    val useAccount: StateFlow<Boolean> get() = useAccountFlow

    fun setUseAccount(enabled: Boolean) {
        useAccountFlow.value = enabled
        scope.launch { settingsStore.set(KEY_USE_ACCOUNT, if (enabled) "1" else "0") }
    }

    val status: StateFlow<TogetherStatus> get() = controller.status
    val outOfSync: StateFlow<Boolean> get() = controller.outOfSync

    /** Tamu: antrean host untuk dilihat (null = belum ada). */
    val queueView: StateFlow<TogetherQueueView?> get() = controller.queueView

    /**
     * True selama kita TAMU di sebuah room: tombol jeda/lanjut, berikutnya/sebelumnya, bar progres, acak, dan ulang
     * dikunci (UI meredupkannya; `PlaybackHost` membuang aksinya dari notifikasi, headset, dan sebagainya).
     */
    val guestLocked: StateFlow<Boolean> =
        controller.status
            .map { it.locksGuestControls() && !(it is TogetherStatus.InRoom && it.guestControl) }
            .distinctUntilChanged()
            .stateIn(scope, SharingStarted.Eagerly, false)

    /** Lagu yang sedang aktif di pemutar (host: miliknya; tamu: lagu room yang diputar lokal). Untuk pemutar ringkas di halaman room. */
    val nowPlaying: StateFlow<Track?> =
        host.snapshot
            .map { it.state.currentTrack }
            .distinctUntilChanged()
            .stateIn(scope, SharingStarted.Eagerly, null)

    /** True saat audio benar-benar berjalan. */
    val nowPlayingActive: StateFlow<Boolean> =
        host.snapshot
            .map { it.state.status == PlaybackStatus.Playing }
            .distinctUntilChanged()
            .stateIn(scope, SharingStarted.Eagerly, false)

    /** True saat lagu sedang dicari/dimuat/menunggu data (belum benar-benar berjalan); dipakai untuk menampilkan loading di room. */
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

    /** Posisi lagu saat ini (detik); disampel UI sendiri supaya halaman tidak direkomposisi tiap tick. */
    fun positionSeconds(): Double = host.livePositionSeconds()

    /** Kontrol pemutar ringkas di halaman room. Lewat jalur yang sama dengan mini player (dispatch host). */
    fun togglePlayPause() = host.dispatch(UserAction.TogglePlayPause)

    fun skipNext() = host.dispatch(UserAction.Next)

    init {
        // PlaybackHost tetap mengunci pemutar lokal selama kita tamu; bila room mengizinkan kontrol, aksi dikirim ke host.
        scope.launch { controller.status.map { it.locksGuestControls() }.distinctUntilChanged().collect { host.setTransportLocked(it) } }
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

    /** Tamu: room mengizinkan tamu me-request (menyarankan) lagu. Selalu true di luar room / sebagai host. */
    val guestRequestsAllowed: StateFlow<Boolean> =
        controller.status
            .map { (it as? TogetherStatus.InRoom)?.guestRequests ?: true }
            .distinctUntilChanged()
            .stateIn(scope, SharingStarted.Eagerly, true)

    // ---- pengaturan host (disimpan, berlaku di room berikutnya juga) ----

    private val settingsStore = settings
    private val autoApproveJoinFlow = MutableStateFlow(true)

    /** Host: tamu baru langsung masuk. Mati = tiap tamu baru menunggu diterima (`approval` di server). Bawaan hidup. */
    val autoApproveJoin: StateFlow<Boolean> get() = autoApproveJoinFlow

    /** Host: saran lagu tamu langsung masuk antrean. Bawaan mati. */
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
        // Room baru milik kita (host): terapkan pilihan persetujuan sekali per room.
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

    /** Host: bagikan volume media ke tamu yang menyalakan "ikuti volume host". Bawaan mati. */
    val shareVolume: StateFlow<Boolean> get() = controller.shareVolume

    /** Tamu: volume media mengikuti host. Bawaan mati (mengubah volume perangkat harus pilihan pengguna). */
    val followVolume: StateFlow<Boolean> get() = controller.followVolume

    fun setShareVolume(enabled: Boolean) {
        controller.setShareVolume(enabled)
        scope.launch { settingsStore.set(KEY_SHARE_VOLUME, if (enabled) "1" else "0") }
    }

    fun setFollowVolume(enabled: Boolean) {
        controller.setFollowVolume(enabled)
        scope.launch { settingsStore.set(KEY_FOLLOW_VOLUME, if (enabled) "1" else "0") }
    }

    /** Teks laporan untuk dikirim ke pengembang: [header] (perangkat/versi dari UI) + keadaan dan catatan controller. Tanpa token/kode room/nama. */
    fun debugReport(header: String): String = header.trim() + "\n" + controller.debugReport()

    val trackUnavailable: StateFlow<Boolean> get() = controller.trackUnavailable

    /** Tahap E, host: saran lagu dari tamu yang belum dijawab. */
    val suggestions: StateFlow<List<TogetherSuggestion>> get() = controller.suggestions

    /** Host: riwayat permintaan lagu (menunggu / diterima / ditolak). */
    val songRequests: StateFlow<List<com.musicverse.shared.together.TogetherSongRequest>> get() = controller.songRequests

    /** Tahap E, tamu: jawaban host atas saranmu. */
    val suggestResults: SharedFlow<TogetherSuggestResult> get() = controller.suggestResults

    /** True selama di room atau menyambung: UI mengunci pilihan Cast. */
    val inSession: Boolean get() = controller.inSession

    // ---- tahap E butir 6: tautan gabung ----

    private var offeredCode: String? = null

    /**
     * Kode dari tautan `/t/<kode>`: lembar berikutnya mengisinya di kolom kode. Diabaikan bila sudah di room / sedang
     * menyambung (lembar menampilkan room itu; tautan tidak boleh memindahkan pengguna).
     */
    fun offerCode(code: String) {
        offeredCode = if (inSession) null else code
    }

    /** Ambil (dan hapus) kode tawaran dari tautan. Null bila tidak ada. */
    fun consumeOfferedCode(): String? = offeredCode.also { offeredCode = null }

    private var startMode: TogetherStartMode = TogetherStartMode.Create

    /** Dipilih di popup Beranda sebelum membuka halaman; dibaca halaman saat belum di room. */
    fun offerMode(mode: TogetherStartMode) {
        startMode = mode
    }

    fun currentStartMode(): TogetherStartMode = startMode

    fun createRoom(isPublic: Boolean = true) = controller.createRoom(isPublic)

    fun joinRoom(code: String) = controller.joinRoom(code)

    /** Simpan profil (nama depan + emoji) LALU buat room. Berurutan di satu coroutine supaya `hello` memakai profil baru. */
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

    /** Simpan profil (nama depan + emoji) LALU gabung. */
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

    /** Profil tersimpan untuk kolom di lembar: nama tampil dan emoji (null = inisial). */
    fun loadProfile(onLoaded: (name: String, face: String?) -> Unit) {
        scope.launch {
            val id = identityStore.current()
            onLoaded(id.displayName, id.face)
        }
    }

    fun leave() = controller.leave()

    fun resync() = controller.resync()

    fun dismiss() = controller.dismiss()

    // ---- tahap E ----

    fun setApproval(enabled: Boolean) = controller.setApproval(enabled)

    // ---- obrolan ----

    /** Obrolan room (terlama dulu). Tidak disimpan; kosong di luar room. */
    val chat: StateFlow<List<TogetherChatMessage>> get() = controller.chat

    /** Pesan orang lain yang masuk selagi layar obrolan tertutup. */
    val chatUnread: StateFlow<Int> get() = controller.chatUnread

    /** Pesan baru dari orang lain (siaran langsung, bukan riwayat). Untuk notifikasi sistem. */
    val chatIncoming: SharedFlow<TogetherChatMessage> get() = controller.chatIncoming

    /** Layar obrolan sedang terbuka. */
    val isChatOpen: Boolean get() = controller.isChatOpen

    /** Kirim pesan. Tautan https pertama di teks dikirim sebagai lampiran; [replyTo] = `mid` pesan yang dibalas. */
    fun sendChat(
        text: String,
        replyTo: String? = null,
    ): Boolean = controller.sendChat(text, replyTo)

    /** Beri/cabut reaksi pada pesan. */
    fun sendReaction(
        mid: String,
        emoji: String,
    ): Boolean = controller.sendReaction(mid, emoji)

    /** Host: bisukan/lepas bisu satu anggota (obrolan + reaksi). */
    fun setMuted(
        id: String,
        muted: Boolean,
    ) = controller.setMuted(id, muted)

    fun setChatOpen(open: Boolean) = controller.setChatOpen(open)

    // ---- chat publik ----

    /** Sambungan chat publik: tahap, akun boleh menulis atau tidak, jumlah online, alasan gagal. */
    val publicChatState: StateFlow<PublicChatState> get() = publicChat.state

    /** Obrolan publik (terlama dulu). Tidak disimpan; kosong saat layarnya tidak tampil. */
    val publicChatLines: StateFlow<List<TogetherChatMessage>> get() = publicChat.lines

    /** Pesan orang lain yang masuk selagi layar chat publik tertutup. */
    val publicChatUnread: StateFlow<Int> get() = publicChat.unread

    /** Pesan kita ditolak tanpa memutus sesi: `rate` atau `need_account`. */
    val publicChatNotices: SharedFlow<String> get() = publicChat.notices

    /** Layar chat publik tampil: mulai tersambung (idempotent). */
    fun startPublicChat() = publicChat.start()

    /** Layar chat publik hilang: putus dan kosongkan. */
    fun stopPublicChat() = publicChat.stop()

    fun retryPublicChat() = publicChat.retry()

    fun setPublicChatOpen(open: Boolean) {
        publicChatViewing = open
        publicChat.setOpen(open)
    }

    /** Kirim ke chat publik. Tautan https pertama dikirim sebagai lampiran; [replyTo] = `mid` pesan yang dibalas. False = tidak terkirim. */
    fun sendPublicChat(
        text: String,
        replyTo: String? = null,
    ): Boolean = publicChat.send(text, replyTo)

    private val roomShareAt = HashMap<String, Long>()
    private var publicChatViewing = false

    /**
     * Bagikan tautan room ke chat publik tanpa layar chat harus terbuka: menyambung sendiri bila perlu, mengirim [text]
     * (berisi tautan gabung [code]), menunggu siaran balik dari server, lalu memutus lagi kalau tadi kita yang menyambungkan.
     * Batas per room: sekali per [ROOM_SHARE_COOLDOWN_MS] (dicek di sini supaya cepat, dan di server supaya tidak bisa dilewati).
     * Hanya host yang ditawari tombolnya di UI; server tidak tahu siapa host, jadi batas per room-lah penjaganya.
     */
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
                // Mulai mendengar SEBELUM mengirim, supaya notice cepat dari server tidak terlewat.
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
            // Jangan memutus sambungan milik layar chat publik yang sempat dibuka selagi kita menunggu.
            if (startedHere && !publicChatViewing) publicChat.stop()
        }
    }

    // ---- blokir pengirim chat publik (hanya di perangkat ini; server tidak tahu) ----

    /** Id tampilan pengirim (`TogetherChatMessage.fromId`) yang pesannya disembunyikan di chat publik. Tersimpan di perangkat. */
    val blockedChatIds: StateFlow<Set<String>> get() = blockedChatFlow

    /** Sembunyikan semua pesan [id] di chat publik. Id akun stabil (hash uid), jadi tetap berlaku di sesi berikutnya. */
    fun blockChatUser(id: String) {
        if (id.isBlank() || id in blockedChatFlow.value) return
        blockedChatFlow.value = blockedChatFlow.value + id
        persistBlockedChat()
    }

    /** Kosongkan daftar blokir. */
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

    /** Laporkan pesan chat publik [mid] ke server (butuh akun). False = tidak terkirim. */
    fun reportPublicChat(mid: String): Boolean = publicChat.report(mid)

    /** Host: hidupkan/matikan obrolan room. */
    fun setChatEnabled(enabled: Boolean) = controller.setChatEnabled(enabled)

    /** Host: tambahkan lagu/playlist ke akhir antrean room tanpa mengganggu pemutaran. Mengembalikan jumlah yang ditambahkan. */
    fun addToRoomQueue(tracks: List<Track>): Int = controller.addToQueueAsHost(tracks)

    /** Host berakun: room hanya untuk anggota berakun (tahap F). */
    fun setAccountsOnly(enabled: Boolean) = controller.setAccountsOnly(enabled)

    /** Host: ganti nama room (kosong = nama bawaan). */
    fun setRoomTitle(title: String) = controller.setRoomTitle(title)

    /** Host: tampil / sembunyi di daftar Active rooms setelah room dibuat. */
    fun setRoomPublic(enabled: Boolean) = controller.setRoomPublic(enabled)

    fun setGuestControl(enabled: Boolean) = controller.setGuestControl(enabled)

    fun setGuestRequests(enabled: Boolean) = controller.setGuestRequests(enabled)

    /** Host: minta kode room baru (kode, tautan, QR lama tidak berlaku lagi). */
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

    /** Tamu: sarankan lagu ke antrean host. False = tidak bisa (bukan tamu di room, lagu lokal, atau gagal kirim). */
    fun suggest(track: Track): Boolean = controller.suggest(track)

    /** Tamu: sarankan satu playlist (beberapa lagu dalam satu pesan). Mengembalikan jumlah lagu terkirim; 0 = gagal. */
    fun suggestMany(
        tracks: List<Track>,
        label: String?,
    ): Int = controller.suggestMany(tracks, label)

    /** Nama tampil di room (berlaku pada room berikutnya / sambung ulang). */
    fun setDisplayName(
        name: String,
        onSaved: (String) -> Unit = {},
    ) {
        scope.launch { onSaved(identityStore.setName(name)) }
    }

    /** Nama tampil sekarang (untuk kolom ubah nama). */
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
        const val ROOM_SHARE_COOLDOWN_MS = 120_000L // sama dengan PCHAT.roomShareMs di Worker
        const val SHARE_CONNECT_TIMEOUT_MS = 10_000L
        const val SHARE_ACK_TIMEOUT_MS = 5_000L
    }
}
