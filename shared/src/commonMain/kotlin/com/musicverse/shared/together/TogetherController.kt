package com.musicverse.shared.together

import com.musicverse.shared.domain.player.PlaybackState
import com.musicverse.shared.domain.player.PlaybackStatus
import com.musicverse.shared.domain.player.PlayerEvent
import com.musicverse.shared.domain.player.PlayerSnapshot
import com.musicverse.shared.domain.player.QueuePosition
import com.musicverse.shared.domain.player.UserAction
import com.musicverse.shared.domain.track.Track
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

/** Angka penyetel controller. Bawaan = catatan bagian 3, 6, 8.3; diubah hanya di tes atau setelah uji perangkat. */
data class TogetherConfig(
    /** Jeda sambung ulang (ms) berurutan; percobaan setelah daftar habis memakai angka terakhir. */
    val backoffMs: List<Long> = listOf(1_000L, 2_000L, 4_000L, 8_000L, 15_000L),
    /** Gagal menyambung sebanyak ini SEBELUM pernah masuk room = menyerah (`network`). Setelah pernah masuk: tanpa batas. */
    val maxInitialAttempts: Int = 3,
    /** Jeda antar sampel `sync` saat masuk (5 sampel; batas laju tamu server = 2/dtk lonjakan 6). */
    val initialSyncGapMs: Long = 300L,
    val resyncIntervalMs: Long = TogetherClock.RESYNC_INTERVAL_MS,
    /** Detak pemeriksaan (host: deteksi geser + koreksi berkala; tamu: deteksi geser lokal + koreksi drift). */
    val tickMs: Long = 1_000L,
    /** Host: kirim ulang posisi tiap selang ini selama memutar (bagian 3 butir 3: 20-30 dtk). */
    val hostCorrectionMs: Long = 25_000L,
    /** Host: posisi melompat lebih dari ini dari perkiraan = dianggap geser, kirim `state`. */
    val hostSeekJumpMs: Long = 2_000L,
    /** Tamu: koreksi drift rutin tiap selang ini. */
    val guestDriftCheckMs: Long = 5_000L,
    /** Tamu: posisi lokal melompat lebih dari ini tanpa perintah dari room = pengguna menggeser sendiri (keluar sinkron). */
    val guestLocalSeekJumpMs: Long = 2_500L,
    /** Perubahan pemutar dalam selang ini setelah perintah dari room dianggap akibat perintah itu (pencegah gema). */
    val remoteGraceMs: Long = 1_500L,
    /** Sisa lagu di bawah ini = pergantian lagu otomatis di tamu bukan tindakan pengguna. */
    val nearEndMs: Long = 4_000L,
    /** Tahap F: menunggu ID token Firebase sebelum `hello`; lewat batas = masuk sebagai tamu (server menutup soket tanpa `hello` setelah 15 dtk). */
    val tokenTimeoutMs: Long = 6_000L,
    /** Tamu: setelah "Tidak sinkron" selama ini, otomatis kembali mengikuti room (tanpa menunggu state baru dari host). */
    val autoResyncMs: Long = 2_000L,
    /** Tamu: setelah memulai memuat lagu room, selama ini pemutar boleh belum memegang lagu itu (resolve lambat) tanpa dianggap lepas. */
    val loadGraceMs: Long = 10_000L,
    /** Tamu: sinkron stabil sekian lama = hitungan percobaan sync otomatis beruntun diulang dari awal. */
    val autoResyncResetMs: Long = 30_000L,
    /** Host: paling lama menunggu semua tamu siap saat lagu baru dimulai (mulai bareng). Lewat batas = host jalan terus. */
    val barrierTimeoutMs: Long = 15_000L,
    /** Host: dalam selang ini sejak barrier mulai, host yang terlanjur memutar dijeda lagi (jeda pertama bisa kalah balapan). */
    val barrierReassertMs: Long = 1_500L,
    /** Tamu: selisih sekecil ini sudah di-`seek` bila pemutar sedang JEDA (murah, tidak terdengar) sebelum melanjutkan. */
    val pausedSeekThresholdMs: Long = 150L,
    /** Server memberi tahu `restarting` tanpa `retryMs` (atau menutup dengan 1012/1001): sambung lagi sesudah selang ini. */
    val restartRetryMs: Long = 5_000L,
    /** Sambung ulang karena restart server beruntun sebanyak ini tanpa pernah `welcome` = diperlakukan sebagai putus biasa (backoff). */
    val maxRestartStreak: Int = 10,
    /** Baris terakhir yang disimpan untuk laporan debug. */
    val debugLogLines: Int = 300,
)

/**
 * Penghubung Listen Together antara room (lewat [TogetherTransport]) dan pemutar ([TogetherPlayer]). Tahap C.
 *
 * - **Host**: memantau `snapshot` pemutar dan mengirim `state` hanya saat ada perubahan berarti (lagu, play/jeda, antrean,
 *   geser) ditambah koreksi posisi tiap [TogetherConfig.hostCorrectionMs]. Tidak pernah streaming posisi tiap detik.
 * - **Tamu**: menerjemahkan `state` menjadi [UserAction] lewat `dispatch` (jalur yang sama dengan pengguna, jadi notifikasi
 *   dan layar kunci ikut benar), menghitung posisi target dari jam server, dan mengoreksi drift dengan `Seek`.
 * - **Pencegah gema**: tamu tidak pernah mengirim apa pun ke room (v1). Perubahan pemutar tamu dibandingkan dengan state
 *   room terakhir; yang tidak cocok dan BUKAN akibat perintah room (lewat [TogetherConfig.remoteGraceMs]) = pengguna
 *   mengontrol sendiri -> "Tidak sinkron" ([outOfSync]); [resync] menerapkan ulang state terakhir.
 *
 * Threading: semua metode publik dan semua kerja internal berjalan di [scope], yang HARUS memakai dispatcher pemutar
 * (thread utama, D12-5). Callback transport dari thread lain dipindahkan ke [scope] dulu.
 */
class TogetherController(
    private val scope: CoroutineScope,
    private val transport: TogetherTransport,
    private val player: TogetherPlayer,
    private val clock: MonotonicClock,
    private val identity: suspend () -> TogetherIdentity,
    /**
     * Tahap F: ID token Firebase untuk `hello.idToken` (hanya dipanggil bila [TogetherIdentity.isAccount]). Parameter = paksa
     * token baru dari server (setelah ditolak `auth`). null = tidak ada token; anggota masuk sebagai tamu.
     */
    private val idToken: suspend (forceRefresh: Boolean) -> String? = { null },
    private val config: TogetherConfig = TogetherConfig(),
) {
    private val statusFlow = MutableStateFlow<TogetherStatus>(TogetherStatus.Idle)
    private val outOfSyncFlow = MutableStateFlow(false)
    private val unavailableFlow = MutableStateFlow(false)

    /** Status yang dilihat UI (lembar Dengar bareng, banner). */
    val status: StateFlow<TogetherStatus> get() = statusFlow

    /** Tamu: pengguna mengontrol pemutar sendiri; room tidak diikuti sampai [resync]. */
    val outOfSync: StateFlow<Boolean> get() = outOfSyncFlow

    /** Tamu: lagu host tidak bisa diputar di perangkat ini (lagu lokal host, atau gagal di-resolve). Menunggu lagu berikutnya. */
    val trackUnavailable: StateFlow<Boolean> get() = unavailableFlow

    private val suggestionsFlow = MutableStateFlow<List<TogetherSuggestion>>(emptyList())
    private val songRequestsFlow = MutableStateFlow<List<TogetherSongRequest>>(emptyList())

    /** Host: riwayat permintaan lagu tamu selama room ini (menunggu / diterima / ditolak), terlama dulu; maks. [MAX_SONG_REQUESTS]. */
    val songRequests: StateFlow<List<TogetherSongRequest>> get() = songRequestsFlow
    private val suggestResultsFlow = MutableSharedFlow<TogetherSuggestResult>(extraBufferCapacity = SUGGEST_RESULT_BUFFER)

    /** Host: saran lagu dari tamu yang belum dijawab (terlama dulu; maks. [MAX_SUGGESTIONS]). */
    val suggestions: StateFlow<List<TogetherSuggestion>> get() = suggestionsFlow

    /** Tamu: jawaban host atas saranmu (untuk toast). */
    val suggestResults: SharedFlow<TogetherSuggestResult> get() = suggestResultsFlow

    private val chatFlow = MutableStateFlow<List<TogetherChatMessage>>(emptyList())

    /** Obrolan room (terlama dulu; maks. [TOGETHER_MAX_CHAT_LOG]). Tidak disimpan di perangkat; kosong saat keluar room. */
    val chat: StateFlow<List<TogetherChatMessage>> get() = chatFlow

    private val chatUnreadFlow = MutableStateFlow(0)

    /** Jumlah pesan orang lain yang masuk selagi layar obrolan tertutup. */
    val chatUnread: StateFlow<Int> get() = chatUnreadFlow
    private var chatOpen = false

    private val chatIncomingFlow = MutableSharedFlow<TogetherChatMessage>(extraBufferCapacity = CHAT_INCOMING_BUFFER)

    /** Pesan obrolan BARU dari orang lain (siaran langsung; bukan riwayat saat masuk). Dipakai notifikasi sistem. */
    val chatIncoming: SharedFlow<TogetherChatMessage> get() = chatIncomingFlow

    /** Layar obrolan sedang terbuka (pesan baru langsung terbaca). */
    val isChatOpen: Boolean get() = chatOpen

    private val queueViewFlow = MutableStateFlow<TogetherQueueView?>(null)

    /** Tamu: antrean host (lagu yang sedang diputar + yang berikutnya), null bila belum ada / bukan tamu. Hanya untuk dilihat. */
    val queueView: StateFlow<TogetherQueueView?> get() = queueViewFlow

    private val autoApproveSuggestionsFlow = MutableStateFlow(false)

    /** Host: saran lagu dari tamu langsung diterima (masuk antrean) tanpa menunggu ketukan host. Bawaan mati. */
    val autoApproveSuggestions: StateFlow<Boolean> get() = autoApproveSuggestionsFlow

    // ---------------------------------------------------------------- sesi

    private var code: String? = null
    private var hostToken: String? = null
    private var role: TogetherRole? = null
    private var me: TogetherIdentity? = null
    private var socket: TogetherSocket? = null

    /** Naik tiap koneksi baru / teardown; callback dari koneksi lama dibuang. */
    private var generation = 0L
    private var connected = false
    private var welcomedOnce = false
    private var failedAttempts = 0

    /** Tahap F: server menolak ID token (`auth`) -> coba SEKALI lagi dengan token baru; gagal lagi = `Failed("auth")`. */
    private var authRetried = false
    private var forceFreshToken = false

    private var syncJob: Job? = null
    private var tickJob: Job? = null
    private var reconnectJob: Job? = null
    private var snapshotJob: Job? = null

    private val togetherClock = TogetherClock()

    /** Kemampuan server dari `welcome` (kosong = server lama: `ready`/`vol` tidak dipakai). */
    private var serverCaps: Set<String> = emptySet()

    /** Server mengumumkan restart: selang sambung ulang (ms) dari `restarting`, dipakai oleh penutupan berikutnya. */
    private var restartRetryMs: Long? = null
    private var restartStreak = 0

    // ---------------------------------------------------------------- volume host

    private val shareVolumeFlow = MutableStateFlow(false)
    private val followVolumeFlow = MutableStateFlow(false)

    /** Host: ikut mengirim volume media ponsel ini ke tamu (hanya dipakai tamu yang menyalakan [followVolume]). Bawaan mati. */
    val shareVolume: StateFlow<Boolean> get() = shareVolumeFlow

    /** Tamu: volume media ponsel mengikuti volume host. Bawaan mati (mengubah volume perangkat harus pilihan pengguna). */
    val followVolume: StateFlow<Boolean> get() = followVolumeFlow
    private var lastSentVolume: Int? = null
    private var lastSeenVolume: Int? = null
    private var lastAppliedHostVolume: Int? = null

    // ---------------------------------------------------------------- laporan debug

    private val debugLines = ArrayDeque<String>()
    private val createdAtMs = clock.nowMs()

    /** Satu baris catatan. TIDAK PERNAH memuat token, kode room, nama anggota, atau judul lagu. */
    private fun dlog(text: String) {
        if (config.debugLogLines <= 0) return
        debugLines.addLast("T+${clock.nowMs() - createdAtMs}ms $text")
        while (debugLines.size > config.debugLogLines) debugLines.removeFirst()
    }

    // ---------------------------------------------------------------- host

    private var hostSeq = 0L
    private var lastSentSig: HostSig? = null
    private var lastSentAtMs = 0L
    private var lastSentPosMs = 0L
    private var lastSentPlaying = false

    // ---------------------------------------------------------------- tamu

    private var lastSeq: Long? = null

    /** Tamu: saran yang terkirim dan belum dijawab (sid -> judul). */
    private val sentSuggestions = LinkedHashMap<String, String>()
    private var suggestCounter = 0L

    /** State room terakhir (antrean digabung: `queue` yang tidak dikirim ulang dianggap tetap). */
    private var roomState: TogetherState? = null
        set(value) {
            field = value
            queueViewFlow.value = value?.toQueueView()
        }

    /** State yang terakhir benar-benar DITERAPKAN ke pemutar (dasar `guestStepsFor`). */
    private var appliedState: TogetherState? = null

    /** State tiba sebelum jam tersinkron: diterapkan saat balasan `sync` pertama datang. */
    private var pendingApply = false

    /** Tamu sedang memuat lagu dari room (resolve + buffer) dan belum `Playing`/`Paused` stabil. */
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

    // Mulai bareng (host): saat lagu BARU dimulai dan ada tamu, host menahan pemutarnya sampai semua tamu melapor `ready`
    // (atau [TogetherConfig.barrierTimeoutMs]), lalu lanjut. Tamu memuat lagu dalam keadaan jeda di awal, jadi tidak perlu
    // `seek` ke tengah lagu yang belum di-buffer (penyebab patah). Tidak dipakai untuk lanjut otomatis di akhir lagu.
    private class HostBarrier(
        val trackId: String,
        val expected: Set<String>,
        val startedAtMs: Long,
        val ready: MutableSet<String> = mutableSetOf(),
    )

    private var barrier: HostBarrier? = null
    private var barrierJob: Job? = null
    private var hostNearEnd = false

    /**
     * Pilihan host untuk "Show in Active rooms" (dari form buat room atau saklar di menu). Menjadi sumber kebenaran di sisi host:
     * Worker lama tidak mengirim `isPublic` (welcome dibaca sebagai publik) dan menolak `settings` yang hanya berisi `isPublic`,
     * sehingga tanpa ini centang di menu tidak pernah berubah.
     */
    private var hostPublicChoice: Boolean? = null

    /** Sama seperti [hostPublicChoice], untuk dua izin tamu yang kini bisa diubah host kapan saja. */
    private var hostGuestControlChoice: Boolean? = null
    private var hostGuestRequestsChoice: Boolean? = null
    private var lastAutoResyncAtMs = Long.MIN_VALUE / 2

    // ================================================================= API publik

    /** Buat room baru dan masuk sebagai host. Diabaikan bila sudah di room. */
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
                    if (statusFlow.value != TogetherStatus.Connecting(null)) return@launch // dibatalkan saat menunggu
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

    /** Gabung ke room dengan kode ketikan pengguna (spasi/tanda hubung/huruf besar dirapikan). */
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

    /** Keluar. Host: room ditutup untuk semua (`bye` dari host = `closed host_left`). Status kembali `Idle`. */
    fun leave() {
        val s = socket
        if (s != null && connected) s.send(ClientMessage.Bye.encode())
        teardown()
        statusFlow.value = TogetherStatus.Idle
    }

    /** Tamu: kembali mengikuti room setelah "Tidak sinkron". Dipanggil otomatis dari `guestTick` ([TogetherConfig.autoResyncMs]). */
    fun resync() {
        if (role != TogetherRole.Guest) return
        dlog("sinkron lagi")
        outOfSyncFlow.value = false
        outOfSyncSinceMs = null
        appliedState = null // paksa terapkan penuh dari keadaan pemutar sekarang
        drift.reset()
        lastTickAtMs = null // jangan banding posisi dengan detak sebelum koreksi (cegah salah deteksi "geser sendiri")
        lastTickPosMs = null
        roomState?.let { applyToPlayer(it) }
    }

    /** Host: bagikan volume media ke tamu (atau berhenti). Langsung dikirim ulang supaya server memperbarui/menghapus `vol`. */
    fun setShareVolume(enabled: Boolean) {
        shareVolumeFlow.value = enabled
        lastSentVolume = null
        lastSeenVolume = null
        sendHostState(force = true)
    }

    /** Tamu: ikuti volume host. Dinyalakan = volume host terakhir langsung diterapkan. */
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

    /**
     * Catatan untuk laporan bug: ringkasan keadaan + [debugLogLines] baris terakhir. Aman dibagikan: tanpa token, kode room,
     * nama anggota, atau judul lagu (anggota hanya dihitung, dengan peran dan kemampuannya).
     */
    fun debugReport(): String =
        buildString {
            appendLine("MusicVerse Dengar bareng - laporan debug")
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

    // ---------------------------------------------------------------- tahap E: host

    /** Host: ganti nama room. Kosong = kembali ke nama bawaan. Semua anggota menerima nama baru lewat `settings`. */
    fun setRoomTitle(title: String) {
        if (role == TogetherRole.Host) send(ClientMessage.Settings(title = cleanRoomTitle(title)))
    }

    /** Host: tampilkan / sembunyikan room di daftar Active rooms (bisa kapan saja, juga setelah room dibuat). */
    fun setRoomPublic(enabled: Boolean) {
        if (role != TogetherRole.Host) return
        hostPublicChoice = enabled
        // Langsung tampil di menu; siaran `settings` dari server hanya mengonfirmasi.
        statusFlow.value = withHostChoices(statusFlow.value)
        send(ClientMessage.Settings(isPublic = enabled))
    }

    /** Host: izinkan tamu mengontrol musik (jeda/lanjut/lewati/geser). Berlaku seketika, juga untuk yang sudah di dalam. */
    fun setGuestControl(enabled: Boolean) {
        if (role != TogetherRole.Host) return
        hostGuestControlChoice = enabled
        statusFlow.value = withHostChoices(statusFlow.value)
        send(ClientMessage.Settings(guestControl = enabled))
    }

    /** Host: izinkan tamu me-request lagu. Berlaku seketika. */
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

    /**
     * Host: minta kode room baru. Kode, tautan, dan QR lama berhenti berlaku untuk yang mau masuk; anggota yang sudah di dalam
     * tetap di room (mereka menerima kode baru lewat `code`). Kode baru tampil lewat [TogetherStatus.InRoom.code].
     */
    fun requestNewCode() {
        if (role == TogetherRole.Host) send(ClientMessage.NewCode)
    }

    /** Host: wajibkan persetujuan untuk tamu baru. Dimatikan = yang menunggu langsung diterima. */
    fun setApproval(enabled: Boolean) {
        if (role == TogetherRole.Host) send(ClientMessage.Settings(approval = enabled))
    }

    /** Host: hidupkan/matikan obrolan room. Dimatikan = riwayat dibuang dan semua anggota tidak bisa mengirim. */
    fun setChatEnabled(enabled: Boolean) {
        if (role == TogetherRole.Host) send(ClientMessage.Settings(chat = enabled))
    }

    /**
     * Kirim satu pesan obrolan. False = kosong, tidak tersambung, obrolan mati, atau kamu dibisukan host. Pesan muncul lewat siaran server.
     * Tautan https pertama di [text] dilepas dan dikirim sebagai lampiran (server menentukan gambar/tautan); [replyTo] = `mid` pesan yang dibalas.
     */
    fun sendChat(
        text: String,
        replyTo: String? = null,
    ): Boolean {
        if (role == null) return false
        val status = statusFlow.value as? TogetherStatus.InRoom ?: return false
        if (!status.chatEnabled) return false
        // Hanya anggota berakun yang boleh menulis (server menolak tamu dengan `need_account`); yang dibisukan host juga tidak.
        val me = status.members.firstOrNull { it.id == status.you } ?: return false
        if (!me.acct || me.muted) return false
        val (rest, link) = splitChatLink(text)
        if (rest.isEmpty() && link == null) return false
        return send(ClientMessage.Chat(rest, link = link, reply = replyTo?.takeIf { it.isNotEmpty() }))
    }

    /** Beri/cabut reaksi [emoji] (salah satu [TOGETHER_REACTIONS]) pada pesan [mid]. Hasilnya datang lewat siaran server. */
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

    /** Host: bisukan ([muted] = true) atau lepas bisu anggota [id]. Yang dibisukan tidak bisa mengobrol/bereaksi, tetap bisa membaca dan mendengarkan. */
    fun setMuted(
        id: String,
        muted: Boolean,
    ) {
        if (role == TogetherRole.Host) send(ClientMessage.Mute(id, muted))
    }

    /** UI obrolan terbuka/tertutup: terbuka = pesan baru tidak menambah hitungan belum dibaca. */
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

    /** Selisih reaksi dari server: pasang/cabut [ServerMessage.Reaction.emoji] milik [ServerMessage.Reaction.from] pada pesan yang cocok. */
    private fun onReaction(reaction: ServerMessage.Reaction) {
        val list = chatFlow.value
        val at = list.indexOfFirst { it.mid.isNotEmpty() && it.mid == reaction.mid }
        if (at < 0) return // pesan sudah terpotong dari daftar lokal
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

    /** Host berakun: hanya anggota berakun yang boleh masuk. Tamu tanpa akun yang sudah di dalam dikeluarkan server. */
    fun setAccountsOnly(enabled: Boolean) {
        if (role == TogetherRole.Host) send(ClientMessage.Settings(accountsOnly = enabled))
    }

    /** Host: setujui ([allow] = true) atau tolak permintaan gabung [id] (dari [TogetherStatus.InRoom.requests]). */
    fun decide(
        id: String,
        allow: Boolean,
    ) {
        if (role == TogetherRole.Host) send(ClientMessage.Decide(id, allow))
    }

    /**
     * Host: terima saran lagu tamu otomatis. Dinyalakan = saran yang SUDAH menunggu ikut diterima sekarang juga.
     * Berlaku selama proses hidup; penyimpanan antarsesi diurus pemanggil (`TogetherModel`).
     */
    fun setAutoApproveSuggestions(enabled: Boolean) {
        autoApproveSuggestionsFlow.value = enabled
        if (enabled && role == TogetherRole.Host) {
            suggestionsFlow.value.map { it.sid }.forEach { answerSuggestion(it, true) }
        }
    }

    /** Host: keluarkan anggota [id]. Perangkat itu tidak bisa masuk lagi ke room ini. */
    fun kick(id: String) {
        if (role == TogetherRole.Host) send(ClientMessage.Kick(id))
    }

    /** Host: serahkan peran host ke anggota [id]. Kamu menjadi tamu biasa. */
    fun transfer(id: String) {
        if (role == TogetherRole.Host) send(ClientMessage.Transfer(id))
    }

    /** Host: jawab saran lagu. Diterima = ditambahkan di akhir antrean host (lalu ikut ke tamu lewat `state`). */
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
        // Perintah pengguna biasa (bukan `remote`): antrean host berubah -> `state` berikutnya membawa antrean baru.
        if (accept) {
            item.tracks.forEach { player.dispatch(UserAction.AddToQueue(it.toTrack(), QueuePosition.End, fromSearch = true)) }
        }
    }

    /**
     * Host: tambahkan lagu/playlist ke AKHIR antrean room tanpa mengganggu pemutaran (lagu yang sedang jalan, posisi, dan
     * jeda/putar tidak berubah; yang berubah hanya antrean, yang ikut ke tamu lewat `state` berikutnya). Lagu lokal dibuang
     * (tamu tidak bisa memutarnya). Maks. [MAX_HOST_ADD] lagu per panggilan.
     * Mengembalikan jumlah lagu yang benar-benar ditambahkan (0 = bukan host, atau tidak ada lagu yang bisa ditambahkan).
     */
    fun addToQueueAsHost(tracks: List<Track>): Int {
        if (role != TogetherRole.Host) return 0
        val fresh =
            tracks
                .filter { it.externalUrl?.startsWith("local:") != true }
                .take(MAX_HOST_ADD)
        // Perintah pengguna biasa (bukan `remote`), sama seperti saran yang diterima.
        fresh.forEach { player.dispatch(UserAction.AddToQueue(it, QueuePosition.End, fromSearch = true)) }
        return fresh.size
    }

    // ---------------------------------------------------------------- tahap E: tamu

    /**
     * Tamu: sarankan [track] ke antrean host. False bila bukan tamu di room, lagunya berkas lokal, atau gagal kirim.
     * Jawaban host datang lewat [suggestResults]. Server membatasi laju (3 lonjakan, lalu 1 tiap 5 dtk).
     */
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

    /**
     * Tamu: sarankan beberapa lagu sekaligus (satu playlist) dalam SATU pesan, supaya tidak kena batas laju per pesan dan
     * host cukup menjawab sekali. Lagu lokal dibuang; maks. [TOGETHER_MAX_SUGGEST_TRACKS] lagu (sisanya dipotong).
     * Mengembalikan jumlah lagu yang benar-benar dikirim; 0 bila bukan tamu di room, tak ada lagu yang bisa dikirim, atau gagal kirim.
     * Jawaban host datang lewat [suggestResults] dengan [label] (atau judul lagu pertama) sebagai judul.
     */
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
        // Pesan dibatasi [TOGETHER_MAX_MESSAGE_CHARS]; lagu dengan metadata panjang bisa melewatinya -> buang dari belakang.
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

    /** Tutup pesan `Ended`/`Failed` di UI. */
    fun dismiss() {
        val s = statusFlow.value
        if (s is TogetherStatus.Ended || s is TogetherStatus.Failed) statusFlow.value = TogetherStatus.Idle
    }

    /** True selama di room atau sedang menyambung (dipakai UI untuk mengunci Cast). */
    val inSession: Boolean
        get() =
            when (statusFlow.value) {
                is TogetherStatus.Connecting, is TogetherStatus.Waiting, is TogetherStatus.InRoom, is TogetherStatus.Reconnecting -> true
                else -> false
            }

    // ================================================================= sambungan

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
            if (!inSession || code == null) return@launch // dibatalkan saat membaca identitas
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
            // Akun: token segar tiap sambungan (kedaluwarsa 1 jam, jadi sambung ulang tidak boleh memakai yang lama).
            // Gagal/lambat = masuk sebagai tamu dengan nama yang sama.
            val token = if (id.isAccount) fetchIdToken(forceFreshToken) else null
            forceFreshToken = false
            if (gen != generation || !connected) return@launch // koneksi sudah diganti/ditutup selagi menunggu token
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

    /** Server menolak token (`err auth` / tutup `auth`): satu percobaan ulang dengan token baru, lalu menyerah. */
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
                checkBarrier() // tamu yang pergi tidak perlu ditunggu
            }
            is ServerMessage.Ready -> onGuestReady(message)
            // Pesan ini disusul penutupan soket (1012): simpan selangnya untuk `scheduleRestartReconnect`.
            is ServerMessage.Restarting -> {
                restartRetryMs = message.retryMs
                dlog("server akan restart (retry ${message.retryMs}ms)")
            }
            is ServerMessage.Closed -> endSession(message.reason)
            is ServerMessage.Error -> onServerError(message.code)
            // ---- tahap E ----
            ServerMessage.Pending -> statusFlow.value = reduceTogetherStatus(statusFlow.value, message, code)
            is ServerMessage.Requests -> statusFlow.value = reduceTogetherStatus(statusFlow.value, message, code)
            is ServerMessage.Settings -> {
                // Worker baru menyiarkan nilai sebenarnya: itu yang berlaku.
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
            // Perangkat/host yang sama masuk lagi di koneksi lain: JANGAN sambung ulang (catatan tahap B).
            REASON_REPLACED -> endSession(REASON_REPLACED)
            "host_left", "expired", "kicked", "denied" -> endSession(reason)
            "auth" -> onAuthRejected()
            "bad_code", "full", "forbidden", "version", "too_big" -> fail(reason)
            // Tahap F: room hanya akun / akun diblokir. Sedang di dalam = diusir (sesi berakhir); saat masuk = gagal gabung.
            "accounts_only", "blocked" -> if (welcomedOnce) endSession(reason) else fail(reason)
            "bye" -> Unit // kita sendiri yang keluar
            // Server restart (deploy): bukan kegagalan jaringan, jadi tanpa backoff yang menumpuk dan tanpa menyerah.
            else -> if (closeCode == CLOSE_SERVICE_RESTART || closeCode == CLOSE_GOING_AWAY || reason == REASON_RESTART || restartRetryMs != null) scheduleRestartReconnect() else scheduleReconnect()
        }
    }

    /**
     * Sambung ulang sesudah restart server. Menunggu `retryMs` dari `restarting` (atau [TogetherConfig.restartRetryMs]) lalu menyambung
     * tanpa menambah [failedAttempts]. Sebelum pernah masuk room, atau setelah [TogetherConfig.maxRestartStreak] restart beruntun
     * tanpa `welcome`, diperlakukan sebagai putus biasa supaya tidak menyambung tanpa akhir.
     */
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
            "rate" -> Unit // pesan dibuang server; tidak fatal
            "need_account" -> Unit // host tanpa akun menyalakan "hanya akun": ditolak server, sesi tetap jalan
            "chat_off" -> Unit // obrolan dimatikan host: pesan dibuang, sesi tetap jalan
            "muted" -> Unit // dibisukan host: pesan/reaksi dibuang, sesi tetap jalan (UI membaca TogetherMember.muted)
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
        // Host pergi/room habis: tamu yang masih mengikuti ikut berhenti (dijeda, antrean tetap ada).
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

    // ================================================================= jam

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

    // ================================================================= masuk room

    /** Host memutar kode: pakai kode baru untuk sambung ulang berikutnya dan untuk undangan (status ikut berganti). */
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
        if (welcome.role == TogetherRole.Guest) hostToken = null // mis. host lama menyambung ulang setelah menyerahkan peran
        statusFlow.value = withHostChoices(reduceTogetherStatus(statusFlow.value, welcome, code))
        // Riwayat dari server menggantikan daftar; tanpa riwayat (server tidur / obrolan mati) daftar yang ada dipertahankan.
        if (!welcome.chat) {
            chatFlow.value = emptyList()
            chatUnreadFlow.value = 0
        } else if (welcome.chatLog.isNotEmpty()) {
            chatFlow.value = welcome.chatLog.takeLast(TOGETHER_MAX_CHAT_LOG)
        }
        startTicks()
        when (welcome.role) {
            TogetherRole.Host -> {
                // Host yang menyambung ulang melanjutkan seq dari yang terakhir diterima server (tahap A/B).
                hostSeq = maxOf(hostSeq, welcome.state?.seq ?: 0L)
                lastSentSig = null // kirim penuh (dengan antrean)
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

    // ================================================================= host

    // ================================================================= tahap E: peran, saran

    /**
     * Host: dipanggil bila tamu meminta aksi pemutar ([act] dari [TOGETHER_CONTROL_ACTS], [posMs] untuk seek) dan room
     * mengizinkannya. Dipasang `TogetherModel`; null = diabaikan.
     */
    var guestControlHandler: ((act: String, posMs: Long?) -> Unit)? = null

    /** Tamu: minta host menjalankan [act]. false bila bukan tamu / room tidak mengizinkan / gagal kirim. */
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

    /** Host menyerahkan peran (atau kita yang diserahi). Sesi, jam, dan koneksi tetap; yang berganti hanya peran. */
    private fun onRoleChanged(message: ServerMessage.RoleChanged) {
        if (statusFlow.value !is TogetherStatus.InRoom || message.role == role) return
        statusFlow.value = reduceTogetherStatus(statusFlow.value, message, code)
        // Keadaan tamu dibuang di kedua arah: state room lama bukan dasar yang benar lagi.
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
                // `seq` host baru HARUS melewati yang terakhir diterima server, kalau tidak state-nya dibuang sebagai basi.
                hostSeq = maxOf(hostSeq, message.seq)
                refreshHostQueueView()
                sendHostState(force = true)
            }
            TogetherRole.Guest -> {
                hostToken = null
                role = TogetherRole.Guest
                // State pertama dari host baru bernomor lebih besar dari `seq` server ini.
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
            // Selama barrier host DIKABARKAN jeda (lagu belum mulai), walau pemutarnya sempat jalan sebelum jeda berlaku.
            playing = hostPlaying(st.status) && barrier == null,
            queueIds = st.queue.map { it.id.value },
            index = st.currentIndex,
            repeat = snapshot.queueState.repeat.storedName,
            shuffle = snapshot.queueState.shuffle,
        )
    }

    /**
     * `Buffering` dihitung memutar (biasanya singkat; menjeda tamu tiap kedip buffer malah terasa patah).
     * `Resolving`/`Loading` dihitung jeda: posisi host belum bergerak, tamu tidak boleh berlari duluan.
     */
    private fun hostPlaying(status: PlaybackStatus): Boolean = status == PlaybackStatus.Playing || status == PlaybackStatus.Buffering

    private fun onHostSnapshot(snapshot: PlayerSnapshot) {
        val st = snapshot.state
        updateBarrier(st)
        val sig = hostSigOf(snapshot)
        updateHostQueueView(snapshot, sig)
        // Host menutup pemutar (Stop): room TETAP ada. State tanpa lagu (`track = null`) dikirim seperti biasa dan tamu
        // ikut menutup pemutarnya (`GuestStep.Stop`). Lagu berikutnya dari host langsung dimuat tamu lagi.
        if (sig != lastSentSig) sendHostState(force = false)
    }

    /** Kunci terakhir antrean host yang sudah dijadikan [queueView] (lagu + urutan + indeks); null = belum / harus dibuat ulang. */
    private var hostQueueKey: Triple<String?, List<String>, Int?>? = null

    private fun refreshHostQueueView() {
        val snapshot = player.snapshot.value
        updateHostQueueView(snapshot, hostSigOf(snapshot), force = true)
    }

    /**
     * Host: "Up next" dari antrean pemutar lokal (tamu memakai antrean dari `state` host; host tidak menerima `state`, jadi dibuat
     * sendiri). Hanya dibangun ulang saat lagu / urutan / indeks berubah, bukan tiap detak posisi.
     */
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

    /** Id tamu (bukan kita) yang sedang ada di room. */
    private fun guestIds(): Set<String> {
        val s = statusFlow.value as? TogetherStatus.InRoom ?: return emptySet()
        return s.members.filter { it.role == TogetherRole.Guest && it.id != s.you }.mapTo(mutableSetOf()) { it.id }
    }

    /**
     * Tamu yang boleh ditunggu barrier: hanya yang mengirim `ready` (caps anggota) dan hanya bila server meneruskannya (caps server).
     * Tamu / server lama dilewati, jadi host tidak menunggu `barrierTimeoutMs` penuh untuk pesan yang tak akan datang.
     */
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
                    // Jeda kita belum berlaku (balapan) = jeda lagi; setelah itu dianggap host menekan putar sendiri = barrier selesai.
                    if (clock.nowMs() - current.startedAtMs < config.barrierReassertMs) player.dispatch(UserAction.Pause) else clearBarrier()
                }
                return
            }
            clearBarrier() // ganti lagu lagi saat menunggu: barrier lama basi
        }
        beginBarrierIfNeeded(st, track.toTogether())
    }

    private fun beginBarrierIfNeeded(
        st: PlaybackState,
        track: TogetherTrack,
    ) {
        if (!connected || track.local || hostNearEnd) return
        val sent = lastSentSig ?: return
        if (sent.trackId == track.id) return // bukan lagu baru
        if (!(st.status.isActive || st.status == PlaybackStatus.Resolving)) return // host memang tidak sedang memutar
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

    /** Semua tamu siap (atau waktu habis): host melanjutkan; state "memutar" terkirim lewat snapshot biasa begitu benar-benar berbunyi. */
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
        // Volume: kirim hanya setelah stabil satu detak (menggeser slider tidak membanjiri room dengan state).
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

    /** [force] = kirim walau tanda tangan sama (geser, koreksi berkala, masuk ulang). Antrean ikut bila berubah. */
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
        // Cap jam server diambil SEKETIKA setelah posisi: tamu memakainya (bukan saat server menerima) supaya latency naik host tidak ikut.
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

    /** Antrean dipotong ke [TOGETHER_MAX_QUEUE] di sekitar lagu aktif (20 lagu sebelumnya tetap ikut). */
    private fun queueWindow(st: PlaybackState): Pair<List<TogetherTrack>?, Int?> {
        val idx = st.currentIndex
        val all = st.queue
        if (all.isEmpty() || idx == null || idx !in all.indices) return null to null
        if (all.size <= TOGETHER_MAX_QUEUE) return all.map { it.toTogether() } to idx
        val startAt = (idx - QUEUE_BEHIND).coerceIn(0, all.size - TOGETHER_MAX_QUEUE)
        return all.subList(startAt, startAt + TOGETHER_MAX_QUEUE).map { it.toTogether() } to idx - startAt
    }

    // ================================================================= tamu

    private fun onGuestState(
        incoming: TogetherState,
        fromWelcome: Boolean,
    ) {
        val last = lastSeq
        // `welcome` setelah sambung ulang boleh membawa seq yang sama (state yang sudah kita punya); tetap dipakai untuk menyusul.
        val accepted = if (fromWelcome) last == null || incoming.seq >= last else acceptSeq(last, incoming.seq)
        if (!accepted) return
        lastSeq = incoming.seq
        val merged = mergeQueue(roomState, incoming)
        roomState = merged
        dlog("terima state seq=${incoming.seq} memutar=${incoming.playing} pos=${incoming.posMs}ms${if (fromWelcome) " (welcome)" else ""}")
        applyHostVolume(merged.volume)
        if (outOfSyncFlow.value) {
            // Tombol "Sinkron lagi" dihapus: state baru dari host otomatis membawa tamu kembali ke room
            // (termasuk jeda/lanjut), bukan diabaikan sampai ada yang menekan tombol.
            outOfSyncFlow.value = false
            outOfSyncSinceMs = null
            appliedState = null // paksa terapkan penuh dari keadaan pemutar sekarang
            drift.reset()
        }
        if (!togetherClock.isSynced) {
            pendingApply = true
            refreshFlags()
            return
        }
        applyToPlayer(merged)
    }

    /** `queue`/`index` yang tidak dikirim ulang host dianggap tetap (sama dengan server). Indeks dicari ulang bila lagu pindah. */
    private fun mergeQueue(
        previous: TogetherState?,
        incoming: TogetherState,
    ): TogetherState {
        // Host tidak memutar apa pun (pemutar ditutup): antrean lama tidak berlaku lagi.
        val queue = if (incoming.track == null) null else incoming.queue ?: previous?.queue
        val trackId = incoming.track?.id
        val index =
            incoming.index?.takeIf { queue != null && it in queue.indices && queue[it].id == trackId }
                ?: queue?.indexOfFirst { it.id == trackId }?.takeIf { it >= 0 }
        return incoming.copy(queue = queue, index = index)
    }

    /** Terapkan [next] ke pemutar tamu, dengan dasar perbandingan dari apa yang SEBENARNYA ada di pemutar. */
    private fun applyToPlayer(next: TogetherState) {
        val cur = player.snapshot.value.state
        val playerTrackId = cur.currentTrack?.id?.value
        val nextTrack = next.track
        val base: TogetherState? =
            when {
                // Pemutar sudah memegang lagu ini (mis. lanjut otomatis di akhir lagu, atau sambung ulang): cukup koreksi.
                nextTrack != null && playerTrackId == nextTrack.id && cur.status != PlaybackStatus.Error ->
                    (appliedState ?: next).copy(track = nextTrack, playing = guestPlaying(cur.status), queue = appliedState?.queue)
                playerTrackId != appliedState?.track?.id -> null
                else -> appliedState
            }
        appliedState = next
        // Pemutar sudah memegang lagu room (mis. lanjut otomatis di akhir lagu): lapor siap, host tak perlu menunggu waktu habis.
        if (nextTrack != null && playerTrackId == nextTrack.id && (cur.status == PlaybackStatus.Playing || cur.status == PlaybackStatus.Paused)) {
            sendReady(nextTrack.id)
        }
        val steps = guestStepsFor(base, next)
        for (step in steps) {
            when (step) {
                GuestStep.Stop -> {
                    unavailableFlow.value = false
                    loadingTrackId = null
                    // Host menutup lagu: pemutar tamu ikut ditutup (bukan sekadar jeda), tetap di room. `remote` mencatat
                    // waktunya, dan `appliedState.track` sudah null sehingga tidak dianggap tamu menutup sendiri (keluar room).
                    remote(UserAction.Stop)
                }
                GuestStep.LoadTrack -> loadTrack(next)
                GuestStep.Pause -> remote(UserAction.Pause)
                GuestStep.Resume -> remote(UserAction.Resume)
                GuestStep.SeekCheck -> correctDrift(immediate = true)
                // v1: mesin belum punya aksi "ganti antrean tanpa mengganti lagu". Antrean disimpan di roomState dan
                // dipakai saat lagu berikutnya dimuat; lagu yang didengar tetap mengikuti host lewat `track`.
                GuestStep.UpdateQueue -> Unit
            }
        }
        refreshFlags()
    }

    // Resolving = sedang mengambil URL untuk diputar (wantsPlaying): dihitung memutar, supaya jeda dari host tetap
    // menghasilkan langkah Pause. Kalau tidak, tamu lanjut memutar setelah resolve selesai.
    private fun guestPlaying(status: PlaybackStatus): Boolean = status.isActive || status == PlaybackStatus.Resolving

    private fun loadTrack(next: TogetherState) {
        val track = next.track ?: return
        if (track.local) {
            // Berkas di ponsel host: tidak bisa diputar di sini. Tunggu lagu berikutnya (T-3: menunggu + pesan).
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
                // Lagu lokal host dibuang dari antrean tamu (tidak bisa di-resolve di sini).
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
        // PlayQueue selalu memutar; host sedang jeda = jeda segera (posisi mulai tetap tersimpan untuk Resume).
        if (!next.playing) remote(UserAction.Pause)
    }

    /** Seek bila selisih posisi tamu dengan target melewati ambang. [immediate] melewati jeda antar koreksi. */
    private fun correctDrift(immediate: Boolean) {
        if (outOfSyncFlow.value || unavailableFlow.value) return
        val state = appliedState ?: return
        if (state.track == null) return
        val cur = player.snapshot.value.state
        if (cur.currentTrack?.id?.value != state.track.id) return
        // Masih resolve/memuat/buffer: posisi belum bisa dipercaya; dicek lagi saat Playing (onGuestSnapshot).
        if (cur.status != PlaybackStatus.Playing && cur.status != PlaybackStatus.Paused) return
        val now = serverNow() ?: return
        val target = targetPositionMs(state, now)
        val local = player.positionMs()
        lastDriftCheckAtMs = clock.nowMs()
        // Pemutar sedang jeda (mis. tepat sebelum lanjut): `seek` murah dan tak terdengar, jadi ambangnya lebih rapat.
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
        // Geser lokal: posisi melompat jauh dari perkiraan tanpa perintah room baru-baru ini.
        val prevAt = lastTickAtMs
        val prevPos = lastTickPosMs
        if (prevAt != null && prevPos != null && cur.status == PlaybackStatus.Playing && loadingTrackId == null) {
            val expected = prevPos + (now - prevAt)
            val recentRemote = now - lastRemoteAtMs < config.remoteGraceMs
            if (!recentRemote && !outOfSyncFlow.value && kotlin.math.abs(pos - expected) > config.guestLocalSeekJumpMs) {
                markOutOfSync()
            }
        }
        // Sync otomatis: "Tidak sinkron" tidak boleh bertahan. Tanpa ini tamu baru kembali bila host mengirim state baru, dan
        // host yang sedang jeda tidak mengirim apa pun (jeda tidak terikuti). Pakai state room terakhir yang sudah kita simpan.
        // Pengaman anti-glitch: tidak saat pemutar masih memuat/buffer (jangan memulai ulang pemuatan), dan jedanya berlipat
        // (2, 4, 8, 16 dtk) bila lepas terus, supaya tamu tidak ditarik-lepas-ditarik tiap beberapa detik.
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

    /**
     * Koreksi halus tiap detak (1 dtk): selisih kecil (< ambang `seek`) diredam lewat kecepatan 0.97-1.03x, bukan loncatan.
     * Hanya saat tamu mengikuti room, lagu sama, dan sedang memutar. Selain itu kecepatan dikembalikan.
     */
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

    /** Kembalikan kecepatan ke pilihan pengguna bila sedang dikoreksi. Aman dipanggil kapan saja. */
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
                    correctDrift(immediate = true) // resolve bisa makan beberapa detik: susul sekarang
                }
                curId == loading && cur.status == PlaybackStatus.Error -> {
                    loadingTrackId = null
                    unavailableFlow.value = true // T-3: menunggu lagu berikutnya
                    sendReady(loading) // gagal pun lapor, supaya host tidak menunggu sampai waktu habis
                }
                // Resolve bisa lama: pemutar belum memegang lagu room bukan berarti tamu memutar lagu lain.
                curId != loading && now - lastRemoteAtMs >= config.loadGraceMs -> markOutOfSync()
            }
            refreshFlags()
            return
        }
        if (expected.track != null && cur.status == PlaybackStatus.Idle && curId == null) {
            // Pengguna menutup pemutar: keluar dari room.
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
            // Lanjut otomatis di akhir lagu (tamu selesai sedikit lebih dulu dari host) bukan tindakan pengguna.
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

    /** Tamu: kabari host bahwa lagu [trackId] sudah dimuat (sekali per lagu). Host lama/tanpa barrier mengabaikannya. */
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

    /** Kirim perintah ke pemutar atas nama room; dicatat waktunya untuk pencegah gema. */
    private fun remote(event: PlayerEvent) {
        lastRemoteAtMs = clock.nowMs()
        player.dispatch(event)
    }

    // ================================================================= status UI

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
        /** Alamat Worker kosong di build ini. */
        /** Tahap F: ID token ditolak server dua kali berturut-turut (sama dengan kode `err` server). */
        const val FAIL_AUTH: String = "auth"
        const val FAIL_UNCONFIGURED: String = "unconfigured"

        /** Sedang memutar ke perangkat lain (DLNA): v1 tidak bisa bersamaan. */
        const val FAIL_CAST: String = "cast"

        /** Tidak bisa tersambung ke server. */
        const val FAIL_NETWORK: String = "network"

        /** Room ditutup karena host menutup pemutar. */
        const val REASON_HOST_STOPPED: String = "host_stopped"

        /** Koneksi digantikan koneksi lain dari perangkat yang sama. */
        const val REASON_REPLACED: String = "replaced"

        /** Kode penutupan WebSocket: layanan dimulai ulang (RFC 6455 ext.) dan "going away". */
        private const val CLOSE_SERVICE_RESTART = 1012
        private const val CLOSE_GOING_AWAY = 1001

        /** Alasan penutupan dari server saat restart (`announceRestart`). */
        const val REASON_RESTART: String = "restart"

        private const val QUEUE_BEHIND = 20

        /** Host: saran yang menunggu jawaban; yang paling lama dibuang bila lebih. */
        const val MAX_SUGGESTIONS: Int = 10
        const val MAX_SONG_REQUESTS: Int = 100

        /** Host: batas lagu yang ditambahkan sekali jalan lewat [addToQueueAsHost] (cermin ukuran jendela antrean room). */
        const val MAX_HOST_ADD: Int = 100

        private const val MAX_SENT_SUGGESTIONS = 10
        private const val SUGGEST_RESULT_BUFFER = 4
        private const val CHAT_INCOMING_BUFFER = 16
        private const val SUGGEST_ENCODE_MARGIN = 500
    }
}
