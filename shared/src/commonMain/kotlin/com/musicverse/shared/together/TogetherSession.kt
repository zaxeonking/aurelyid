package com.musicverse.shared.together

/**
 * Identitas anggota (catatan bagian 17.1). [memberId] SELALU `deviceId` acak yang disimpan lokal (kunci sambung-ulang di server).
 * Tanpa akun: [isAccount] = false, nama + emoji pilihan. Dengan akun (tahap F, [withAccount]): [isAccount] = true, nama depan +
 * [avatarUrl] dari profil akun. `uid` Firebase TIDAK dikirim sebagai klaim klien: server membacanya dari ID token yang
 * diverifikasi (`hello.idToken`), jadi `memberId` tidak diganti `uid` (beda dari rencana awal; lihat bagian 31).
 * Tidak ada kode room/UI yang boleh mengandaikan "pasti tamu".
 */
data class TogetherIdentity(
    val memberId: String,
    val displayName: String,
    val avatarUrl: String? = null,
    val isAccount: Boolean = false,
    /** Tahap E butir 8: emoji avatar mode tanpa akun (null = inisial). */
    val face: String? = null,
)

/** Profil akun MusicVerse yang sedang masuk, sudah dipilih aplikasi: [displayName] (nama tampil) dan [photoUrl] (https, boleh null). */
data class TogetherAccountInfo(
    val displayName: String,
    val photoUrl: String? = null,
)

/**
 * Identitas dengan profil akun (tahap F). Nama = nama depan akun (aturan yang sama dengan kolom nama tamu); foto = [TogetherAccountInfo.photoUrl]
 * hanya bila https; emoji dibuang. [account] null = identitas tamu apa adanya. Server tetap menentukan foto yang dilihat anggota lain
 * (dari ID token), jadi [avatarUrl] di sini hanya untuk tampilan lokal.
 */
fun TogetherIdentity.withAccount(account: TogetherAccountInfo?): TogetherIdentity {
    if (account == null) return this
    return copy(
        displayName = firstNameOf(account.displayName) ?: displayName,
        avatarUrl = account.photoUrl?.takeIf { it.startsWith("https://") },
        isAccount = true,
        face = null,
    )
}

/** Status sesi Listen Together yang dilihat UI. */
sealed interface TogetherStatus {
    data object Idle : TogetherStatus

    /** [code] null = sedang membuat room (kode belum ada). */
    data class Connecting(
        val code: String?,
    ) : TogetherStatus

    /** Tahap E: tamu sudah tersambung tetapi menunggu host menyetujui. Berakhir dengan `InRoom` atau `Ended("denied")`. */
    data class Waiting(
        val code: String,
    ) : TogetherStatus

    data class InRoom(
        val code: String,
        val you: String,
        val role: TogetherRole,
        val members: List<TogetherMember>,
        /** Tamu: belum ada sampel jam atau lagu masih dimuat. */
        val syncing: Boolean = true,
        val weakConnection: Boolean = false,
        /** Tahap E: host mewajibkan persetujuan untuk tamu baru. */
        val approval: Boolean = false,
        /** Tahap E: hanya terisi untuk host; yang sedang menunggu disetujui. */
        val requests: List<TogetherJoinRequest> = emptyList(),
        /** Tahap F: room hanya untuk anggota berakun. */
        val accountsOnly: Boolean = false,
        /** Obrolan hidup di room ini (host bisa mematikan). */
        val chatEnabled: Boolean = true,
        /** Setelan room (dipilih host saat membuat): tamu boleh mengontrol musik. */
        val guestControl: Boolean = false,
        /** Setelan room: tamu boleh me-request lagu. */
        val guestRequests: Boolean = true,
        /** Nama room dari host; kosong = UI memakai nama bawaan ("Room <nama host>"). */
        val title: String = "",
        /** Room tampil di daftar Active rooms (host bisa mengubah kapan saja). */
        val isPublic: Boolean = true,
    ) : TogetherStatus

    /** Putus tak sengaja; transport mencoba menyambung lagi. */
    data class Reconnecting(
        val code: String,
        val role: TogetherRole,
    ) : TogetherStatus

    /** Room selesai ([reason] dari server, mis. `host_left`) atau pengguna dikeluarkan. */
    data class Ended(
        val reason: String,
    ) : TogetherStatus

    /** Gagal masuk ([code] dari `err`, mis. `bad_code`, `full`). */
    data class Failed(
        val code: String,
    ) : TogetherStatus
}

/**
 * Menerapkan satu pesan server ke status. Hanya pesan yang mengubah status yang diperhatikan; `sync` dan `state`
 * ditangani controller, jadi status dikembalikan apa adanya. [roomCode] = kode yang diminta saat menyambung.
 */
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

/**
 * Satu pesan obrolan di room. [fromId] = id anggota pengirim; [tsMs] = jam server (hanya untuk urutan/tampilan).
 * [mid] = id pesan dari server (kosong = server lama; tanpa id pesan tidak bisa dibalas/diberi reaksi).
 * [reactions] = emoji -> id anggota yang bereaksi. Teks boleh kosong bila ada [attachment].
 */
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
    /** Foto profil pengirim (https) bila server menyertakannya; kosong = pakai [face]/inisial. */
    val avatar: String? = null,
    /** Emoji/ikon avatar pengirim tanpa foto; kosong = inisial nama. */
    val face: String? = null,
)

/** Jenis lampiran obrolan; ditentukan server dari ekstensi tautan. */
enum class TogetherAttachmentKind { Image, Link }

/** Tautan/gambar di pesan obrolan. [url] selalu https. Gambar TIDAK dimuat otomatis: penerima harus mengetuk dulu. */
data class TogetherChatAttachment(
    val kind: TogetherAttachmentKind,
    val url: String,
)

/** Kutipan pesan yang dibalas, disalin server dari pesan aslinya. [kind] != null = pesan asli membawa lampiran. */
data class TogetherChatQuote(
    val mid: String,
    val name: String,
    val text: String,
    val kind: TogetherAttachmentKind? = null,
)

/** Domain dari tautan https (tanpa `www.`), untuk tampilan. Kosong bila tak terbaca. */
fun togetherLinkHost(url: String): String =
    url.removePrefix("https://").substringBefore('/').substringBefore('?').substringBefore('#').substringBefore(':').removePrefix("www.")

/**
 * Pisahkan tautan https pertama dari teks ketikan. Hasil: (teks tanpa tautan itu, tautan) atau (teks, null).
 * Dipakai pengirim agar tautan panjang (maks. 500) tidak terpotong batas 300 karakter teks.
 */
fun splitChatLink(input: String): Pair<String, String?> {
    val match = CHAT_URL.find(input) ?: return input.trim() to null
    val url = "https://" + match.value.substring(8).trimEnd('.', ',', ';', ':', '!', '?', ')', ']')
    if (url.length > TOGETHER_MAX_URL) return input.trim() to null
    val rest = (input.substring(0, match.range.first) + input.substring(match.range.first + (url.length))).replace(Regex("\\s+"), " ").trim()
    return rest to url
}

private val CHAT_URL = Regex("https://[^\\s]+", RegexOption.IGNORE_CASE)

/** Tahap E: saran lagu dari tamu yang menunggu jawaban host. [fromId] = id anggota pengirim (bukan deviceId). */
data class TogetherSuggestion(
    val sid: String,
    val fromId: String,
    val fromName: String,
    val track: TogetherTrack,
    /** Saran playlist: lagu setelah [track]. */
    val more: List<TogetherTrack> = emptyList(),
    /** Nama playlist (saran massal); null = lagu satuan. */
    val label: String? = null,
) {
    /** Semua lagu dalam saran ini, urut. */
    val tracks: List<TogetherTrack> get() = listOf(track) + more
}

/** Status satu permintaan lagu di sisi host. */
enum class TogetherRequestStatus { Pending, Accepted, Denied }

/** Catatan permintaan lagu tamu (sesi room ini): dipakai daftar "Permintaan" host. */
data class TogetherSongRequest(
    val suggestion: TogetherSuggestion,
    val status: TogetherRequestStatus,
)

/** Tahap E: jawaban host atas saran yang kamu kirim. [title] = judul lagu yang kamu sarankan. */
data class TogetherSuggestResult(
    val title: String,
    val accepted: Boolean,
)

/**
 * Antrean room untuk dilihat tamu: [nowPlaying] = lagu yang sedang diputar host, [upcoming] = lagu setelahnya menurut
 * urutan antrean host (maks. [TOGETHER_MAX_QUEUE]). Hanya tampilan; tamu tidak bisa mengubahnya.
 */
data class TogetherQueueView(
    val nowPlaying: TogetherTrack?,
    val upcoming: List<TogetherTrack>,
)

/** Null bila host belum mengirim antrean. Indeks tak dikenal = antrean tidak bisa dipotong, jadi `upcoming` kosong. */
internal fun TogetherState.toQueueView(): TogetherQueueView? {
    val q = queue ?: return null
    val i = index
    return TogetherQueueView(
        nowPlaying = track,
        upcoming = if (i != null && i in q.indices) q.subList(i + 1, q.size) else emptyList(),
    )
}
