package com.musicverse.shared.domain.player

/**
 * Status playback (`types/player.ts`). `Playing` HANYA boleh diisi setelah mesin audio melaporkan benar-benar
 * berjalan; respons API atau permintaan play saja tidak cukup (aturan legacy, ditegakkan di Fase 12).
 */
enum class PlaybackStatus {
    /** Belum ada lagu. */
    Idle,

    /** Menunggu endpoint `/api/spotifyplay`. */
    Resolving,

    /** Audio dimuat / play diminta, belum ada event berjalan. */
    Loading,

    /** Audio benar-benar berjalan. */
    Playing,

    /** Sempat berjalan lalu menunggu data. */
    Buffering,

    /** Dijeda. */
    Paused,

    /** Selesai. */
    Ended,

    /** Gagal di tahap mana pun. */
    Error,
    ;

    /** Padanan `ACTIVE_STATUSES` legacy: `playing`, `buffering`, `loading`. */
    val isActive: Boolean
        get() = this == Playing || this == Buffering || this == Loading
}

/**
 * Mode ulang (`RepeatMode`).
 *
 * - [Off]: lanjut normal ke lagu berikutnya.
 * - [Once]: tiap lagu diulang 1x, baru lanjut.
 * - [One]: lagu yang sama diulang terus sampai dimatikan.
 */
enum class RepeatMode(
    /** Nilai di `musicverse.player.prefs.v1` (`off` / `once` / `one`). */
    val storedName: String,
) {
    Off("off"),
    Once("once"),
    One("one"),
    ;

    /** Urutan tombol ulang: off -> once -> one -> off (`REPEAT_CYCLE`). */
    fun next(): RepeatMode =
        when (this) {
            Off -> Once
            Once -> One
            One -> Off
        }

    companion object {
        /** Nama tersimpan -> mode. Selain `once`/`one` (termasuk huruf besar, null) -> [Off], seperti `loadPrefs`. */
        fun fromStoredName(name: String?): RepeatMode =
            when (name) {
                Once.storedName -> Once
                One.storedName -> One
                else -> Off
            }
    }
}

/**
 * Hasil menambah lagu ke antrean (`QueueAddResult`). Aturan yang menghasilkannya = Fase 11.
 *
 * - [Started]: belum ada yang diputar, antrean dimulai dari lagu ini.
 * - [Added]: masuk ke daftar "Berikutnya".
 * - [Moved]: sudah ada di "Berikutnya", dipindah ke depan.
 * - [Duplicate]: sudah ada di "Berikutnya", tidak diubah.
 * - [Current]: lagu ini sedang diputar.
 * - [Blocked]: lagu dari luar antrean ini dan bukan dari hasil pencarian: tidak dicampur.
 * - [WrongKind]: musik ke antrean podcast atau sebaliknya: antrean dipisah, tidak dicampur.
 */
enum class QueueAddResult {
    Started,
    Added,
    Moved,
    Duplicate,
    Current,
    Blocked,
    WrongKind,
}

/** Posisi putar (`PlaybackTime`), dipisah dari state karena berubah beberapa kali per detik. */
data class PlaybackTime(
    /** Detik. */
    val currentTime: Double = 0.0,
    /** Detik; null = belum diketahui. */
    val duration: Double? = null,
    /** True hanya bila mesin audio mendukung seek untuk lagu ini. */
    val seekable: Boolean = false,
)
