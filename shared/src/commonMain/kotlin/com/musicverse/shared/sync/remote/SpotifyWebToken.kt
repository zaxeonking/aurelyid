package com.musicverse.shared.sync.remote

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.sync.AccountSessionStore
import com.musicverse.shared.sync.SpotifyTokenSource
import com.musicverse.shared.sync.SyncProvider
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * Jalur Spotify TIDAK RESMI tanpa Client ID: layar login memuat web player Spotify di WebView dan menangkap token
 * akses yang DIMINTA web player sendiri (`open.spotify.com/api/token`). Tidak ada cookie yang disalin ke penyimpanan
 * kita dan tidak ada rahasia pembuat-token; konsekuensinya token HANYA hidup sekitar satu jam. Menyegarkannya berarti
 * membiarkan web player meminta token baru: [SpotifyWebRefresher] (Android: WebView tersembunyi) memuat web player
 * dengan cookie sesi yang masih ada di WebView, dan kait yang sama menangkap token barunya. Cookie mati = pengguna
 * harus "Masuk lagi". Jalur ini melanggar ketentuan Spotify dan bisa rusak kapan saja.
 */
data class SpotifyWebToken(
    val access: String,
    val expiresAtMs: Long,
    /** `clientId` dari respons `/api/token` (dipakai meminta Client-Token API partner); null bila tidak ada. */
    val clientId: String? = null,
) {
    fun encode(): String =
        buildJsonObject {
            put("m", WEB_MARKER)
            put("a", access)
            put("e", expiresAtMs)
            if (clientId != null) put("c", clientId)
        }.toString()

    companion object {
        const val WEB_MARKER = "web"

        /** Null bila [text] bukan token web (mis. token PKCE resmi). */
        fun decode(text: String): SpotifyWebToken? {
            val json = parseJsonOrNull(text) ?: return null
            if (json.at("m").str() != WEB_MARKER) return null
            val a = json.at("a").str() ?: return null
            val e = (json.at("e") as? JsonPrimitive)?.longOrNull ?: return null
            return SpotifyWebToken(a, e, json.at("c").str())
        }
    }
}

object SpotifyWebSession {
    /** Token tanpa kedaluwarsa yang diumumkan dianggap hidup selama ini (web player memberi ~1 jam). */
    private const val FALLBACK_LIFETIME_MS = 50 * 60_000L
    private const val MIN_TOKEN_LEN = 20
    private const val MAX_TOKEN_LEN = 4096

    /** Sisa umur minimum agar token layak dipakai (cukup untuk satu sinkron). */
    internal const val EXPIRY_SKEW_MS = 60_000L

    /**
     * Ubah isi respons `/api/token` jadi token, atau null bila bukan token yang layak simpan: bukan JSON, tanpa token,
     * sesi anonim (belum masuk), panjang tak wajar, atau sudah kedaluwarsa. Bentuk respons [?]: diambil dari perilaku web
     * player yang diketahui; nama bidang yang tak dikenal membuat null (gagal tertutup), bukan menebak.
     */
    fun parseTokenPayload(
        body: String,
        nowMs: Long,
    ): SpotifyWebToken? {
        if (body.length > 16_384) return null
        val json = parseJsonOrNull(body) ?: return null
        if ((json.at("isAnonymous") as? JsonPrimitive)?.booleanOrNull == true) return null
        val access = json.at("accessToken").str() ?: return null
        if (access.length !in MIN_TOKEN_LEN..MAX_TOKEN_LEN || access.any { it.isWhitespace() }) return null
        val expires = (json.at("accessTokenExpirationTimestampMs") as? JsonPrimitive)?.longOrNull ?: (nowMs + FALLBACK_LIFETIME_MS)
        if (expires <= nowMs + EXPIRY_SKEW_MS) return null
        val clientId = json.at("clientId").str()?.takeIf { it.length in 8..64 && it.all { c -> c.isLetterOrDigit() } }
        return SpotifyWebToken(access, expires, clientId)
    }

    /**
     * Respons `/api/token` yang menyatakan sesi anonim (cookie login tidak berlaku). Dipakai penyegar untuk membedakan
     * "cookie mati" dari "belum sempat memuat"; isi lain yang tak bisa dibaca = false.
     */
    fun isAnonymousPayload(body: String): Boolean {
        if (body.length > 16_384) return false
        val json = parseJsonOrNull(body) ?: return false
        return (json.at("isAnonymous") as? JsonPrimitive)?.booleanOrNull == true
    }

    suspend fun save(
        sessions: AccountSessionStore,
        token: SpotifyWebToken,
    ) = sessions.save(SyncProvider.Spotify, token.encode())

    /** [stored] = sesi Spotify tersimpan dari jalur web. */
    fun isWebSession(stored: String): Boolean = SpotifyWebToken.decode(stored) != null

    /** Sesi web yang token-nya sudah (hampir) habis. Sesi resmi (PKCE) selalu false: ia menyegarkan diri. */
    fun isExpiredWeb(
        stored: String,
        nowMs: Long,
    ): Boolean {
        val web = SpotifyWebToken.decode(stored) ?: return false
        return nowMs >= web.expiresAtMs - EXPIRY_SKEW_MS
    }
}

/** Hasil satu percobaan menyegarkan token web tanpa campur tangan pengguna. */
sealed interface WebRefreshOutcome {
    /** [payload] = isi respons `/api/token` yang ditangkap; tetap divalidasi [SpotifyWebSession.parseTokenPayload]. */
    data class Token(
        val payload: String,
    ) : WebRefreshOutcome

    /** Cookie sesi tidak ada/tidak berlaku (web player minta login atau memberi sesi anonim): harus "Masuk lagi". */
    data object SessionGone : WebRefreshOutcome

    /** Belum berhasil tetapi sesi belum tentu mati (waktu habis, halaman tak termuat, jaringan): boleh dicoba lagi. */
    data object Unavailable : WebRefreshOutcome
}

/** Penyegar token web. Android: WebView tersembunyi. Boleh dibatalkan lewat coroutine; tidak boleh mencatat token. */
fun interface SpotifyWebRefresher {
    suspend fun refresh(): WebRefreshOutcome
}

/**
 * [SpotifyTokenSource] untuk dua jalur login Spotify: sesi web dipakai selama masih hidup; bila habis dan ada
 * [refresher], token disegarkan diam-diam (satu penyegaran sekaligus: pemanggil lain menunggu lalu memakai hasilnya);
 * tanpa [refresher] habis = minta masuk lagi. Selain sesi web diserahkan ke [official] (PKCE resmi, menyegarkan diri).
 *
 * Pemetaan galat penyegaran: cookie mati -> [MvError.PermissionDenied] (pemanggil menandai "Masuk lagi"); belum
 * berhasil/payload tak layak -> [MvError.Network] (sementara, bukan tanda sesi mati, jadi tidak memunculkan "Masuk lagi").
 */
class SpotifyAutoTokenSource(
    private val official: SpotifyTokenSource,
    private val sessions: AccountSessionStore,
    private val clock: Clock,
    private val refresher: SpotifyWebRefresher? = null,
) : SpotifyTokenSource {
    private val refreshLock = Mutex()

    private fun alive(token: SpotifyWebToken): Boolean = clock.nowMs() < token.expiresAtMs - SpotifyWebSession.EXPIRY_SKEW_MS

    override suspend fun clientId(): String? =
        sessions.cookie(SyncProvider.Spotify)?.let { SpotifyWebToken.decode(it) }?.clientId

    /**
     * Token web yang baru saja ditolak layanan ditandai habis (hanya bila MASIH token yang sama: pemanggil lain mungkin
     * sudah menyegarkannya), sehingga [accessToken] berikutnya menyegarkan diam-diam alih-alih memunculkan "Masuk lagi".
     */
    override suspend fun rejected(accessToken: String) {
        refreshLock.withLock {
            val web = sessions.cookie(SyncProvider.Spotify)?.let { SpotifyWebToken.decode(it) } ?: return
            if (web.access == accessToken && web.expiresAtMs > 0L) SpotifyWebSession.save(sessions, web.copy(expiresAtMs = 0L))
        }
    }

    override suspend fun accessToken(): AppResult<String> {
        val stored = sessions.cookie(SyncProvider.Spotify) ?: return Outcome.Err(MvError.PermissionDenied)
        val web = SpotifyWebToken.decode(stored) ?: return official.accessToken()
        if (alive(web)) return Outcome.Ok(web.access)
        val silent = refresher ?: return Outcome.Err(MvError.PermissionDenied)
        return refreshLock.withLock { refreshLocked(silent) }
    }

    private suspend fun refreshLocked(silent: SpotifyWebRefresher): AppResult<String> {
        // Pemanggil yang menunggu kunci melihat token yang baru disimpan pemanggil sebelumnya (atau sesi yang dihapus).
        val current = sessions.cookie(SyncProvider.Spotify)?.let { SpotifyWebToken.decode(it) }
        if (current == null) return Outcome.Err(MvError.PermissionDenied)
        if (alive(current)) return Outcome.Ok(current.access)
        return when (val out = silent.refresh()) {
            is WebRefreshOutcome.Token -> {
                val fresh = SpotifyWebSession.parseTokenPayload(out.payload, clock.nowMs())
                if (fresh == null) {
                    Outcome.Err(MvError.Network(timedOut = false))
                } else {
                    SpotifyWebSession.save(sessions, fresh)
                    Outcome.Ok(fresh.access)
                }
            }
            WebRefreshOutcome.SessionGone -> Outcome.Err(MvError.PermissionDenied)
            WebRefreshOutcome.Unavailable -> Outcome.Err(MvError.Network(timedOut = true))
        }
    }
}
