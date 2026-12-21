package com.musicverse.shared.data.remote

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.policy.RetryPolicy
import com.musicverse.shared.core.policy.execute
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.result.flatMap
import com.musicverse.shared.core.text.encodeUriComponent
import com.musicverse.shared.data.dto.KyzzAudioDto
import com.musicverse.shared.data.dto.parseKyzzResponse

private const val KYZZ_PATH = "/api/download/spotify"

/** Legacy: batas 30 dtk per permintaan ("Cadangan 1", `01-current-state.md` §4). */
internal const val KYZZ_TIMEOUT_MS = 30_000L

/** Legacy: "Cadangan 1" 2 percobaan dengan jeda 700 ms = 1 coba-ulang, jeda tetap 700 ms. */
internal val KYZZ_RETRY = RetryPolicy(maxRetries = 1, baseDelayMs = 700, maxDelayMs = 700)

private val JSON_HEADERS = mapOf("Accept" to "application/json")

/**
 * Klien backend audio CADANGAN `app.kyzznekoo.my.id` (kelas C, default MATI; `09-networking.md` §2). Hanya
 * mengambil data mentah ([KyzzAudioDto]); verifikasi judul/artis/durasi/isi berkas dan keputusan KAPAN cadangan
 * dipakai (hanya bila sumber lain gagal) = orkestrator unduhan/resolver (Fase 18), bukan kelas ini.
 *
 * Mengembalikan [MvError.Unsupported] bila [ApiEndpoints.kyzzBase] kosong (host hanya dari konfigurasi build, D9-4).
 *
 * Dicocokkan dengan `src/plugins/thirdParty.ts` legacy (v0.5.54.7, 12 Nov 2026): `GET {base}/api/download/spotify?url=`
 * (tautan lagu di-encode), `Accept: application/json`, batas 30 dtk, 2 percobaan jeda 700 ms (galat apa pun, termasuk
 * respons tidak valid, kecuali dibatalkan). Legacy memakai host tetap `https://app.kyzznekoo.my.id`; di sini host dari
 * `KYZZ_BASE_URL` (D9-4). Sumber ini hanya dipakai bila pengguna menyalakannya di Pengaturan unduhan (default MATI),
 * plugin YouTube Music/YouTube tidak menemukan yang cocok, dan tidak ada kegagalan sebelumnya (`registry.ts`, Fase 18).
 */
class KyzzApi(
    private val http: ApiHttp,
    private val endpoints: ApiEndpoints,
) {
    /** [trackLink] sudah dinormalkan pemanggil (`extractSpotifyTrackLink`). */
    suspend fun trackAudio(trackLink: String): AppResult<KyzzAudioDto> {
        val base = endpoints.kyzzBase() ?: return Outcome.Err(MvError.Unsupported)
        val url = "$base$KYZZ_PATH?url=${encodeUriComponent(trackLink)}"
        return KYZZ_RETRY.execute(isRetryable = { it != MvError.Unsupported }) {
            http
                .getText(url, KYZZ_TIMEOUT_MS, JSON_HEADERS)
                .flatMap { body -> parseKyzzResponse(body) }
        }
    }
}
