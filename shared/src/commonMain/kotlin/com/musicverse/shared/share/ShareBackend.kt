package com.musicverse.shared.share

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.AppResult

/** Kode galat bagikan, dibawa di [MvError.BadResponse.detail] (sama dengan kode galat di SQL). */
object ShareErrors {
    const val RATE_LIMITED = "rate_limited"
    const val NOT_FOUND = "not_found"
    const val FORBIDDEN = "forbidden"
    const val TOO_LARGE = "too_large"
    const val INVALID = "invalid"
    const val BUSY = "busy"

    /** Kode galat bagikan dari [error], atau null bila galatnya bukan dari server bagikan (mis. jaringan). */
    fun codeOf(error: MvError): String? = (error as? MvError.BadResponse)?.detail?.takeIf { it in ALL }

    private val ALL = setOf(RATE_LIMITED, NOT_FOUND, FORBIDDEN, TOO_LARGE, INVALID, BUSY)

    /** Status HTTP dari galat transport (`http_404` -> 404), atau null bila galatnya bukan status HTTP. */
    fun httpStatusOf(error: MvError): Int? {
        val detail = (error as? MvError.BadResponse)?.detail ?: return null
        if (!detail.startsWith("http_")) return null
        return detail.removePrefix("http_").toIntOrNull()
    }
}

/**
 * Penyebab gagal bagikan/buka tautan yang cukup spesifik untuk dijelaskan ke pengguna (teksnya = string resource di UI).
 * Sebelumnya semua galat selain kode server disamakan jadi "Tidak bisa menghubungi server", padahal penyebabnya bisa
 * ponsel offline, koneksi lambat, server bagikan belum dipasang (HTTP 404), kunci ditolak (401/403), atau server mati (5xx).
 */
enum class ShareFailure {
    /** Ponsel tidak tersambung / permintaan tidak sampai (mode pesawat, DNS, TLS). */
    Offline,

    /** Tersambung tetapi server tidak menjawab tepat waktu. */
    Timeout,

    /** Server menjawab 404: fungsi bagikan belum dipasang di database (SQL belum dijalankan) atau alamat salah. */
    ServerNotReady,

    /** Server menolak kunci (401/403). */
    KeyRejected,

    /** Server mati/error (5xx). */
    ServerDown,

    /** Server menjawab tetapi isinya tidak bisa dipahami. */
    BadReply,

    /** Bukan salah satu di atas. */
    Unknown,
}

/** Pilah galat transport menjadi [ShareFailure]. Kode server ([ShareErrors.codeOf]) ditangani terpisah oleh pemanggil. */
fun MvError.toShareFailure(): ShareFailure =
    when (this) {
        is MvError.Network -> if (timedOut) ShareFailure.Timeout else ShareFailure.Offline
        is MvError.BadResponse -> {
            val status = ShareErrors.httpStatusOf(this)
            when {
                status == 404 -> ShareFailure.ServerNotReady
                status == 401 || status == 403 -> ShareFailure.KeyRejected
                status != null && status >= 500 -> ShareFailure.ServerDown
                status != null -> ShareFailure.Unknown
                else -> ShareFailure.BadReply
            }
        }
        else -> ShareFailure.Unknown
    }

/** Hasil simpan: [manageToken] rahasia, hanya diberikan SEKALI oleh server. */
data class ShareReceipt(
    val code: String,
    val manageToken: String,
)

/** Batas daftar tautan akun yang ditarik dari server ([ShareBackend.listOwned]); sama dengan batas catatan lokal. */
const val OWNED_LIST_LIMIT: Int = 300

/** Satu database bagikan (tanpa akun atau login). Galat = [MvError]; kode server lewat [ShareErrors]. */
interface ShareBackend {
    val mode: ShareMode

    /** [playlistId] = id playlist lokal asal tautan; backend akun mencatatnya di indeks pemilik supaya perangkat lain menemukannya. */
    suspend fun create(
        playlist: SharedPlaylist,
        playlistId: String = "",
    ): AppResult<ShareReceipt>

    suspend fun fetch(code: String): AppResult<SharedPlaylist>

    suspend fun update(
        code: String,
        manageToken: String,
        playlist: SharedPlaylist,
    ): AppResult<Unit>

    suspend fun revoke(
        code: String,
        manageToken: String,
    ): AppResult<Unit>

    /**
     * Tautan milik akun yang sedang login, terbaru dulu, maks. [OWNED_LIST_LIMIT] (token kelola = [ACCOUNT_TOKEN]).
     * Hanya backend akun yang punya daftar; backend tanpa akun mengembalikan kosong.
     */
    suspend fun listOwned(): AppResult<List<ShareRecord>> = com.musicverse.shared.core.result.Outcome.Ok(emptyList())
}
