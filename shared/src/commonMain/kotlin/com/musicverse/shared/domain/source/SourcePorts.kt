package com.musicverse.shared.domain.source

import com.musicverse.shared.domain.audio.ResolvedAudio
import com.musicverse.shared.domain.track.Track

/**
 * Port Fase 18. Adaptor nyata (YouTube Music/YouTube lewat API internal, pembaca metadata ExoPlayer, StreamProxy,
 * iTunes, penyimpanan pin) dibuat di irisan 18.3+ dan tinggal dicolokkan; domain ini tidak tahu jaringan/platform.
 *
 * Kontrak galat untuk semua port `suspend`: lempar exception biasa bila gagal (jaringan, respons rusak). JANGAN
 * menelan `CancellationException`; resolver menganggap exception lain sebagai "penyedia gagal" dan lanjut/ulang.
 */
interface SourcePlugin {
    /** Id stabil, dipakai di kunci `plugin:<id>` untuk daftar `avoid` (mis. `ytmusic`, `ytvideo`). */
    val id: String

    /** Nama untuk pengguna (daftar Cari manual). */
    val displayName: String

    /**
     * False = penyedia ini tidak dipakai untuk lagu [wanted] (mis. penyedia khusus podcast untuk lagu biasa).
     * Hanya memengaruhi pencarian otomatis; Cari manual tetap menampilkan semua penyedia yang diberikan padanya.
     */
    fun supports(wanted: WantedTrack): Boolean = true

    suspend fun search(query: String): List<SourceHit>

    suspend fun streams(hitId: String): List<StreamSource>

    /** True bila hit.id adalah id video YouTube (dipakai untuk bekal unduhan langsung). */
    val isYoutube: Boolean get() = id == "ytmusic" || id == "ytvideo"
}

/** Membaca durasi sebenarnya dari audio di [url] (hanya metadata). null = tidak terbaca / lewat [timeoutMs]. */
fun interface AudioProbe {
    suspend fun probeDurationSeconds(
        url: String,
        timeoutMs: Long,
    ): Double?
}

/** Menyalurkan stream lewat proxy lokal bila perlu (User-Agent, sambung ulang); tanpa proxy: `stream.url`. */
fun interface PlayableUrlPreparer {
    suspend fun prepare(stream: StreamSource): String
}

/** Nama lain lagu yang sama (iTunes, dst.). [fetch] tidak boleh melempar kecuali pembatalan; [peek] tanpa jaringan. */
interface AliasProvider {
    fun peek(wanted: WantedTrack): List<TrackAlias>

    suspend fun fetch(wanted: WantedTrack): List<TrackAlias>

    object None : AliasProvider {
        override fun peek(wanted: WantedTrack): List<TrackAlias> = emptyList()

        override suspend fun fetch(wanted: WantedTrack): List<TrackAlias> = emptyList()
    }
}

/** Pilihan manual pengguna per lagu (legacy `manualPins.ts`). */
fun interface ManualPinLookup {
    suspend fun pinFor(wanted: WantedTrack): ManualPick?
}

/** Kualitas jaringan saat ini (legacy `networkQuality.ts`); menentukan batas waktu resolve. */
enum class NetworkTier { Good, Medium, Poor }

fun interface NetworkTierProvider {
    fun tier(): NetworkTier
}

/** Audio yang sudah ada di perangkat: berkas lokal (`local:<id>`) dan lagu yang sudah diunduh. */
interface StoredAudioLookup {
    /** Audio lokal untuk lagu bertautan `local:`; null bila berkas/izinnya hilang. */
    suspend fun local(track: Track): ResolvedAudio?

    /** Berkas unduhan untuk lagu ini; null bila tidak ada. */
    suspend fun downloaded(track: Track): ResolvedAudio?
}

/** Kejadian untuk diagnosis; TIDAK membawa URL stream. [observer] tidak boleh melempar. */
sealed interface ResolveEvent {
    data class CacheHit(
        val pluginId: String?,
    ) : ResolveEvent

    data class Searched(
        val pluginId: String,
        val queryIndex: Int,
        val hits: Int,
    ) : ResolveEvent

    data class Candidate(
        val pluginId: String,
        val score: Double,
    ) : ResolveEvent

    data class StreamRejected(
        val pluginId: String,
        val reason: StreamRejection,
    ) : ResolveEvent

    data class PluginFailed(
        val pluginId: String,
        val errorKind: String,
    ) : ResolveEvent

    data class Accepted(
        val pluginId: String,
        val score: Double,
        val probedSeconds: Double,
    ) : ResolveEvent

    data class Finished(
        val outcome: ResolveOutcome,
        val elapsedMs: Long,
    ) : ResolveEvent
}

enum class StreamRejection { Unreadable, Clip, DurationMismatch, Strict }

fun interface ResolveObserver {
    fun onEvent(event: ResolveEvent)

    companion object {
        val None = ResolveObserver { }
    }
}
