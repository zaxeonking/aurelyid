package com.musicverse.shared.together

import com.musicverse.shared.domain.player.PlayerEvent
import com.musicverse.shared.domain.player.PlayerSnapshot
import kotlinx.coroutines.flow.StateFlow

/*
 * Port Listen Together (tahap C, docs/catatan/CATATAN-listen-together.md bagian 8). commonMain hanya tahu antarmuka; implementasi
 * nyata (OkHttp) ada di androidApp. Controller dites dengan transport/pemutar palsu, seperti PlaybackEngine/EngineEventSink.
 */

/**
 * Penerima kejadian satu koneksi WebSocket. Implementasi transport BOLEH memanggilnya dari thread mana pun; controller
 * memindahkannya ke dispatcher pemutar sendiri sebelum menyentuh state.
 */
interface TogetherSocketListener {
    fun onOpen()

    fun onMessage(text: String)

    /** Ditutup oleh server/klien dengan kode WebSocket [code] dan alasan [reason] (mis. `replaced`, `host_left`). */
    fun onClosed(
        code: Int,
        reason: String,
    )

    /** Putus tak sengaja (jaringan, TLS, HTTP bukan 101). [httpStatus] bila server menjawab HTTP biasa. */
    fun onFailure(
        message: String?,
        httpStatus: Int?,
    )
}

/** Satu koneksi yang sedang berjalan. Setelah [close], listener-nya tidak boleh dipanggil lagi. */
interface TogetherSocket {
    /** False bila koneksi sudah tertutup atau antrean kirim penuh. */
    fun send(text: String): Boolean

    fun close(
        code: Int = 1000,
        reason: String = "bye",
    )
}

/** Hasil `POST /v1/together/create`. [hostToken] hanya diberikan SEKALI; simpan di memori selama room hidup. */
data class CreatedRoom(
    val code: String,
    val hostToken: String,
)

sealed interface CreateRoomResult {
    data class Ok(
        val room: CreatedRoom,
    ) : CreateRoomResult

    /** [code]: `rate`, `busy`, `network`, `bad_response`, `unconfigured`. */
    data class Failed(
        val code: String,
    ) : CreateRoomResult
}

/** Jalur jaringan Listen Together: buat room (HTTP) dan buka WebSocket ke room. */
interface TogetherTransport {
    /** True bila alamat Worker diisi (BuildConfig). False = fitur tidak aktif di build ini. */
    val isConfigured: Boolean

    suspend fun createRoom(isPublic: Boolean = true, title: String = "", description: String = "", coverBase64: String = "", guestControl: Boolean = false, guestRequests: Boolean = true): CreateRoomResult

    /** Buka `wss://.../v1/together/ws?code=[code]`. Tidak memblokir; hasilnya lewat [listener]. */
    fun open(
        code: String,
        listener: TogetherSocketListener,
    ): TogetherSocket

    /**
     * Buka `wss://.../v1/together/pchat/ws` (chat PUBLIK). Null = transport ini tidak mendukung / belum dikonfigurasi (bawaan:
     * transport palsu di tes tidak perlu mengimplementasikannya).
     */
    fun openPublicChat(listener: TogetherSocketListener): TogetherSocket? = null
}

/**
 * Pandangan Listen Together atas pemutar. Di produksi = `PlaybackHost`. Semua anggota dipanggil di thread utama
 * (dispatcher coordinator, D12-5).
 */
interface TogetherPlayer {
    val snapshot: StateFlow<PlayerSnapshot>

    /** Posisi audio hidup (ms), bukan tick 250 ms. */
    fun positionMs(): Long

    fun dispatch(event: PlayerEvent)

    /**
     * Koreksi drift halus: kalikan kecepatan pilihan pengguna dengan [factor] (mis. 0.98/1.02) TANPA menyimpannya sebagai
     * pengaturan. `1f` = kembali ke kecepatan pilihan pengguna. Bawaan no-op: pemutar tanpa dukungan tetap benar (hanya `seek`).
     */
    fun nudgeSpeed(factor: Float) = Unit

    /** Volume media perangkat 0-100 (persen), atau null bila tidak bisa dibaca. Bawaan null: pemutar tanpa dukungan tidak membagikan volume. */
    fun systemVolumePercent(): Int? = null

    /** Setel volume media perangkat ke [percent] (0-100). Hanya dipanggil bila pengguna menyalakan "ikuti volume host". Bawaan no-op. */
    fun setSystemVolumePercent(percent: Int) = Unit

    /** True bila pemutaran sedang dikirim ke perangkat lain (DLNA). v1: Listen Together tidak boleh berjalan bersamanya. */
    fun castActive(): Boolean
}
