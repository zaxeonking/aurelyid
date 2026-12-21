package com.musicverse.shared.together

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/*
 * Chat PUBLIK Listen Together: satu ruang obrolan untuk semua pengguna (server: Durable Object `PublicChat`,
 * docs/catatan/CATATAN-chat-tautan-balasan-publik-v2.md). Terpisah dari room: tidak butuh room, tidak menyentuh pemutar.
 *
 * - Membaca terbuka untuk semua (tamu masuk tanpa ID token). Menulis hanya untuk akun yang terverifikasi server.
 * - Tersambung selama layarnya tampil (`start` / `stop`); riwayat terbaru datang dari server saat tersambung.
 * - Sambung ulang otomatis dengan backoff selama [start] aktif. `blocked`, `replaced`, dan `full` tidak diulang otomatis.
 * Threading: semua metode publik dipanggil di [scope] (thread utama, seperti `TogetherController`); callback transport dipindahkan dulu.
 */

/** Tahap sambungan chat publik. */
enum class PublicChatPhase { Idle, Connecting, Connected, Failed }

data class PublicChatState(
    val phase: PublicChatPhase = PublicChatPhase.Idle,
    /** Id tampilanmu di chat ini (pengenal pesan sendiri); kosong sebelum tersambung. */
    val you: String = "",
    /** Akunmu terverifikasi server: boleh menulis. Tamu hanya membaca. */
    val canWrite: Boolean = false,
    /** Jumlah yang sedang terhubung. */
    val online: Int = 0,
    /** Alasan [PublicChatPhase.Failed]: `blocked`, `replaced`, `full`, `unconfigured`, atau kode galat server. */
    val failure: String? = null,
)

data class PublicChatConfig(
    val backoffMs: List<Long> = listOf(1_000L, 2_000L, 4_000L, 8_000L, 15_000L, 30_000L),
    /** Menunggu ID token Firebase; lewat batas ini = masuk sebagai tamu (hanya membaca) dan token dicoba lagi pada sambungan berikutnya. */
    val tokenTimeoutMs: Long = 5_000L,
    val maxLines: Int = TOGETHER_MAX_CHAT_LOG,
    /** Sambungan terbuka tapi sambutan server tak kunjung datang dalam waktu ini = anggap macet dan sambung ulang. */
    val welcomeTimeoutMs: Long = 12_000L,
    /** Gagal tersambung berturut-turut sebanyak ini (tanpa pernah disambut) = berhenti memuat, tampilkan galat + "Coba lagi". */
    val maxAttempts: Int = 5,
    /** Permintaan profil tanpa jawaban selama ini dianggap tidak ada (UI berhenti memuat). */
    val profileTimeoutMs: Long = 8_000L,
)

class TogetherPublicChat(
    private val scope: CoroutineScope,
    private val transport: TogetherTransport,
    private val identity: suspend () -> TogetherIdentity,
    /** ID token Firebase untuk `hello.idToken` (parameter = paksa token baru). null = tidak ada token; masuk sebagai tamu. */
    private val idToken: suspend (forceRefresh: Boolean) -> String? = { null },
    private val config: PublicChatConfig = PublicChatConfig(),
) {
    private val stateFlow = MutableStateFlow(PublicChatState())
    private val linesFlow = MutableStateFlow<List<TogetherChatMessage>>(emptyList())
    private val unreadFlow = MutableStateFlow(0)
    private val noticeFlow = MutableSharedFlow<String>(extraBufferCapacity = NOTICE_BUFFER)
    private val profilesFlow = MutableStateFlow<Map<String, PublicProfileEntry>>(emptyMap())

    val state: StateFlow<PublicChatState> get() = stateFlow

    /** Obrolan (terlama dulu; maks. [PublicChatConfig.maxLines]). Tidak disimpan di perangkat. */
    val lines: StateFlow<List<TogetherChatMessage>> get() = linesFlow

    /** Pesan baru dari orang lain selagi layar obrolan tertutup (`setOpen(false)`). */
    val unread: StateFlow<Int> get() = unreadFlow

    /** Pesan kita ditolak server tanpa memutus sesi: `rate` (terlalu cepat), `room_rate` (tautan room itu baru saja dibagikan) atau `need_account`. Untuk petunjuk singkat di UI. */
    val notices: SharedFlow<String> get() = noticeFlow

    /** Profil yang sudah diminta (id tampilan -> keadaan). Dikosongkan saat [stop]; `Loading` yang menggantung dibuang saat sambung ulang. */
    val profiles: StateFlow<Map<String, PublicProfileEntry>> get() = profilesFlow

    private var socket: TogetherSocket? = null
    private var generation = 0L
    private var connected = false
    private var wanted = false
    private var viewing = true
    private var attempts = 0
    private var authRetried = false
    private var forceFreshToken = false
    private var asGuest = false
    private var reconnectJob: Job? = null
    private var welcomeJob: Job? = null

    /** Mulai tersambung (idempotent). Dipanggil saat layar chat publik tampil. */
    fun start() {
        if (wanted) return
        wanted = true
        resetAttempts()
        connect()
    }

    /** Putus dan kosongkan semuanya. Dipanggil saat layar chat publik hilang. */
    fun stop() {
        wanted = false
        reconnectJob?.cancel()
        reconnectJob = null
        welcomeJob?.cancel()
        welcomeJob = null
        generation += 1
        socket?.close(1000, "bye")
        socket = null
        connected = false
        stateFlow.value = PublicChatState()
        linesFlow.value = emptyList()
        unreadFlow.value = 0
        profilesFlow.value = emptyMap()
    }

    /** Coba lagi sesudah [PublicChatPhase.Failed] (tombol "Coba lagi"). */
    fun retry() {
        if (!wanted || stateFlow.value.phase != PublicChatPhase.Failed) return
        resetAttempts()
        connect()
    }

    /** Layar obrolan terbuka/tertutup: terbuka = pesan baru tidak menambah [unread]. */
    fun setOpen(value: Boolean) {
        viewing = value
        if (value) unreadFlow.value = 0
    }

    /**
     * Kirim satu pesan. False = belum tersambung, kamu tamu (tidak boleh menulis), atau kosong. Tautan https pertama di [text]
     * dikirim sebagai lampiran (server menentukan gambar/tautan); [replyTo] = `mid` pesan yang dibalas. Pesan muncul lewat siaran server.
     */
    fun send(
        text: String,
        replyTo: String? = null,
    ): Boolean {
        val st = stateFlow.value
        if (st.phase != PublicChatPhase.Connected || !st.canWrite) return false
        val (rest, link) = splitChatLink(text)
        if (rest.isEmpty() && link == null) return false
        return sendRaw(ClientMessage.Chat(rest, link = link, reply = replyTo?.takeIf { it.isNotEmpty() }))
    }

    /**
     * Laporkan pesan [mid] (kolom `mid` pesan orang lain) ke server untuk ditinjau. False = belum tersambung, kamu tamu,
     * atau [mid] kosong. Jawaban server (`reported`) tidak dipakai UI: pesan langsung disembunyikan di perangkat ini.
     */
    fun report(mid: String): Boolean {
        val st = stateFlow.value
        if (st.phase != PublicChatPhase.Connected || !st.canWrite || mid.isEmpty()) return false
        return sendRaw(ClientMessage.Report(mid))
    }

    /**
     * Unggah ringkasan dengar milik sendiri untuk kartu profilmu. False = belum tersambung atau kamu tamu. Server membuang yang terlalu
     * rapat (maks. satu per 15 detik), jadi aman dipanggil tiap kali layar chat dibuka.
     */
    fun uploadProfile(summary: PublicProfileSummary): Boolean {
        val st = stateFlow.value
        if (st.phase != PublicChatPhase.Connected || !st.canWrite) return false
        return sendRaw(ClientMessage.Profile(summary))
    }

    /**
     * Minta profil anggota [id] (`TogetherChatMessage.fromId`). Hasil muncul di [profiles]: `Loading` dulu, lalu `Found` atau `Missing`.
     * Permintaan yang sudah `Found` tidak diulang kecuali [refresh]. Belum tersambung = `Missing` (UI memakai nama dari pesan).
     */
    fun requestProfile(
        id: String,
        refresh: Boolean = false,
    ) {
        if (id.isBlank()) return
        val current = profilesFlow.value[id]
        if (current is PublicProfileEntry.Loading) return
        if (current is PublicProfileEntry.Found && !refresh) return
        if (!sendRaw(ClientMessage.ProfileGet(id))) {
            if (current == null) profilesFlow.value = profilesFlow.value + (id to PublicProfileEntry.Missing)
            return
        }
        profilesFlow.value = profilesFlow.value + (id to (current as? PublicProfileEntry.Found ?: PublicProfileEntry.Loading))
        if (current !is PublicProfileEntry.Found) scheduleProfileTimeout(id)
    }

    private fun scheduleProfileTimeout(id: String) {
        val gen = generation
        scope.launch {
            delay(config.profileTimeoutMs)
            if (gen == generation && profilesFlow.value[id] is PublicProfileEntry.Loading) {
                profilesFlow.value = profilesFlow.value + (id to PublicProfileEntry.Missing)
            }
        }
    }

    // ================================================================= sambungan

    private fun resetAttempts() {
        attempts = 0
        authRetried = false
        forceFreshToken = false
        asGuest = false
    }

    private fun connect() {
        reconnectJob?.cancel()
        reconnectJob = null
        welcomeJob?.cancel()
        welcomeJob = null
        socket?.close(1000, "reconnect")
        socket = null
        generation += 1
        connected = false
        profilesFlow.value = profilesFlow.value.filterValues { it !is PublicProfileEntry.Loading }
        val opened = transport.openPublicChat(listenerFor(generation))
        if (opened == null) {
            fail("unconfigured")
            return
        }
        socket = opened
        stateFlow.value = stateFlow.value.copy(phase = PublicChatPhase.Connecting, failure = null)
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
                scope.launch { if (gen == generation) handleClosed(reason) }
            }

            override fun onFailure(
                message: String?,
                httpStatus: Int?,
            ) {
                scope.launch {
                    if (gen != generation) return@launch
                    // Worker lama / belum dideploy: rute chat publik tidak ada (404) atau mati (503). Mengulang tidak ada gunanya.
                    if (httpStatus == 404 || httpStatus == 503) fail("unavailable") else scheduleReconnect()
                }
            }
        }

    private fun handleOpen() {
        connected = true
        val gen = generation
        scope.launch {
            val id = identity()
            // Akun: token segar tiap sambungan (kedaluwarsa 1 jam). Gagal/lambat/ditolak berulang = masuk sebagai tamu (hanya membaca).
            val token = if (id.isAccount && !asGuest) fetchIdToken(forceFreshToken) else null
            forceFreshToken = false
            if (gen != generation || !connected) return@launch // koneksi sudah diganti/ditutup selagi menunggu token
            sendRaw(
                ClientMessage.Hello(
                    name = id.displayName,
                    deviceId = id.memberId,
                    idToken = token,
                    face = if (id.isAccount) null else id.face,
                    caps = emptyList(),
                ),
            )
            // Hello terkirim tapi sambutan tak datang (server macet / pesan hilang): jangan memuat selamanya.
            welcomeJob?.cancel()
            welcomeJob =
                scope.launch {
                    delay(config.welcomeTimeoutMs)
                    if (gen == generation && wanted && stateFlow.value.phase != PublicChatPhase.Connected) scheduleReconnect()
                }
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

    private fun handleText(text: String) {
        when (val message = decodePublicChatMessage(text) ?: return) {
            is PublicChatServerMessage.Welcome -> {
                welcomeJob?.cancel()
                welcomeJob = null
                attempts = 0
                authRetried = false
                linesFlow.value = message.log.takeLast(config.maxLines)
                stateFlow.value = PublicChatState(PublicChatPhase.Connected, message.you, message.acct, message.online)
            }
            is PublicChatServerMessage.Profile ->
                profilesFlow.value =
                    profilesFlow.value +
                    (message.id to (message.profile?.let { PublicProfileEntry.Found(it) } ?: PublicProfileEntry.Missing))
            is PublicChatServerMessage.Online -> stateFlow.value = stateFlow.value.copy(online = message.count)
            is PublicChatServerMessage.Line -> onLine(message.message)
            is PublicChatServerMessage.Closed -> onServerClose(message.reason)
            is PublicChatServerMessage.Error -> onServerError(message.code)
        }
    }

    private fun onLine(line: TogetherChatMessage) {
        val current = linesFlow.value
        if (line.mid.isNotEmpty() && current.any { it.mid == line.mid }) return // siaran ganda (mis. sesudah sambung ulang)
        linesFlow.value = (current + line).takeLast(config.maxLines)
        if (!viewing && line.fromId != stateFlow.value.you) unreadFlow.value = unreadFlow.value + 1
    }

    private fun onServerError(code: String) {
        when (code) {
            "rate", "room_rate", "need_account" -> noticeFlow.tryEmit(code) // pesan dibuang; sesi tetap jalan
            "forbidden" -> Unit
            "auth" -> onAuthRejected()
            else -> fail(code.ifEmpty { "error" })
        }
    }

    /** Server menolak token: satu percobaan ulang dengan token baru, lalu tetap masuk sebagai tamu supaya bisa membaca. */
    private fun onAuthRejected() {
        if (!authRetried) {
            authRetried = true
            forceFreshToken = true
        } else {
            asGuest = true
        }
        connect()
    }

    private fun onServerClose(reason: String) {
        if (reason == "blocked" || reason == "replaced") fail(reason)
    }

    private fun handleClosed(reason: String) {
        if (reason == "blocked" || reason == "replaced" || reason == "full") {
            fail(reason)
            return
        }
        scheduleReconnect()
    }

    private fun scheduleReconnect() {
        if (!wanted) return
        socket = null
        connected = false
        welcomeJob?.cancel()
        welcomeJob = null
        attempts += 1
        if (attempts > config.maxAttempts && stateFlow.value.phase != PublicChatPhase.Connected) {
            fail("unreachable")
            return
        }
        stateFlow.value = stateFlow.value.copy(phase = PublicChatPhase.Connecting)
        val wait = config.backoffMs.getOrElse(attempts - 1) { config.backoffMs.last() }
        reconnectJob?.cancel()
        reconnectJob =
            scope.launch {
                delay(wait)
                if (wanted) connect()
            }
    }

    /** Berhenti mencoba: soket ditutup, riwayat yang sudah terlihat dibiarkan, UI menampilkan [reason] dan tombol coba lagi. */
    private fun fail(reason: String) {
        welcomeJob?.cancel()
        welcomeJob = null
        generation += 1
        socket?.close(1000, "bye")
        socket = null
        connected = false
        reconnectJob?.cancel()
        reconnectJob = null
        stateFlow.value = PublicChatState(phase = PublicChatPhase.Failed, failure = reason)
    }

    private fun sendRaw(message: ClientMessage): Boolean {
        val s = socket ?: return false
        if (!connected) return false
        return s.send(message.encode())
    }

    private companion object {
        const val NOTICE_BUFFER = 4
    }
}
