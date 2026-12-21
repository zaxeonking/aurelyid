package com.musicverse.shared.sponsorblock

import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.data.remote.ApiHttp
import com.musicverse.shared.data.storage.KeyValueStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull

/** Kunci baru: teks `true`/`false`. Bawaan MATI (memakai server pihak ketiga, jadi harus dipilih pengguna). */
const val SPONSORBLOCK_KEY: String = "mv2:sponsorblock:v1"

/** Kategori yang dilewati: bagian non-musik pada video musik, sponsor, promosi diri, ajakan interaksi. */
val SPONSORBLOCK_CATEGORIES: List<String> = listOf("music_offtopic", "sponsor", "selfpromo", "interaction")

fun readSponsorBlock(raw: String?): Boolean = raw?.trim() == "true"

fun sponsorBlockText(enabled: Boolean): String = if (enabled) "true" else "false"

/** Satu bagian yang dilewati, dalam detik. */
data class SkipSegment(
    val startSeconds: Double,
    val endSeconds: Double,
    val category: String,
)

/**
 * Padanan balasan `GET /api/skipSegments`: larik `{segment:[mulai, selesai], category, actionType}`. Hanya
 * `actionType` `skip` (atau kosong) yang dipakai; segmen tak valid (selesai <= mulai, negatif) dibuang; hasil urut
 * mulai. Data rusak = kosong.
 */
fun parseSkipSegments(raw: String): List<SkipSegment> {
    val array =
        try {
            Json.parseToJsonElement(raw) as? JsonArray
        } catch (_: Exception) {
            null
        } ?: return emptyList()
    val out = ArrayList<SkipSegment>()
    for (item in array) {
        val o = item as? JsonObject ?: continue
        val action = (o["actionType"] as? JsonPrimitive)?.contentOrNull
        if (action != null && action != "skip") continue
        val category = (o["category"] as? JsonPrimitive)?.contentOrNull ?: continue
        val pair = o["segment"] as? JsonArray ?: continue
        if (pair.size != 2) continue
        val start = (pair[0] as? JsonPrimitive)?.doubleOrNull ?: continue
        val end = (pair[1] as? JsonPrimitive)?.doubleOrNull ?: continue
        if (start < 0 || end <= start) continue
        out += SkipSegment(start, end, category)
    }
    return out.sortedBy { it.startSeconds }
}

/** Pencari segmen; null/kosong = tidak ada (jaringan mati, 404 = tidak ada data). */
fun interface SkipSegmentSource {
    suspend fun segments(videoId: String): List<SkipSegment>
}

/** SponsorBlock publik (`sponsor.ajay.app`). Id video dikirim apa adanya ke server itu. */
class SponsorBlockApi(
    private val http: ApiHttp,
    private val baseUrl: String = "https://sponsor.ajay.app",
) : SkipSegmentSource {
    override suspend fun segments(videoId: String): List<SkipSegment> {
        if (videoId.isBlank() || !videoId.all { it.isLetterOrDigit() || it == '-' || it == '_' }) return emptyList()
        val categories = SPONSORBLOCK_CATEGORIES.joinToString("&") { "category=$it" }
        val url = "${baseUrl.trimEnd('/')}/api/skipSegments?videoID=$videoId&$categories&actionType=skip"
        return when (val r = http.getText(url, 8_000L)) {
            is Outcome.Ok -> parseSkipSegments(r.value)
            is Outcome.Err -> emptyList()
        }
    }
}

/**
 * Titik lompat bila [positionSeconds] ada di dalam salah satu [segments] yang belum di-[done]: akhir segmen itu.
 * "Di dalam" = dari 0,25 dtk sebelum awal segmen sampai akhir (akhir eksklusif). [durationSeconds] membatasi
 * lompatan agar tidak melewati akhir lagu.
 */
fun nextSkipTarget(
    segments: List<SkipSegment>,
    positionSeconds: Double,
    done: Set<Int>,
    durationSeconds: Double? = null,
): Pair<Int, Double>? {
    for ((i, seg) in segments.withIndex()) {
        if (i in done) continue
        if (positionSeconds >= seg.startSeconds - 0.25 && positionSeconds < seg.endSeconds) {
            val target = if (durationSeconds != null) minOf(seg.endSeconds, durationSeconds) else seg.endSeconds
            return i to target
        }
    }
    return null
}

/**
 * Pelompat: tiap [pollMs] membaca lagu aktif ([videoId]) dan posisinya; mengambil segmen sekali per video;
 * melompat lewat [seek] tepat sekali per segmen (jadi pengguna yang mundur ke segmen itu tidak ditarik lagi).
 * Mati = tidak ada permintaan jaringan sama sekali.
 */
class SponsorBlockSkipper(
    private val scope: CoroutineScope,
    private val source: SkipSegmentSource,
    private val enabled: () -> Boolean,
    private val videoId: () -> String?,
    private val position: () -> Double?,
    private val duration: () -> Double?,
    private val seek: (Double) -> Unit,
    private val pollMs: Long = 400L,
) {
    private var job: Job? = null
    private var currentVideo: String? = null
    private var segments: List<SkipSegment> = emptyList()
    private var done = HashSet<Int>()
    private var fetch: Job? = null

    fun start() {
        if (job?.isActive == true) return
        job =
            scope.launch {
                while (isActive) {
                    tick()
                    delay(pollMs)
                }
            }
    }

    fun stop() {
        job?.cancel()
        job = null
        fetch?.cancel()
    }

    internal fun tick() {
        val id = if (enabled()) videoId() else null
        if (id != currentVideo) {
            currentVideo = id
            segments = emptyList()
            done = HashSet()
            fetch?.cancel()
            if (id != null) {
                fetch =
                    scope.launch {
                        val found =
                            try {
                                source.segments(id)
                            } catch (c: CancellationException) {
                                throw c
                            } catch (_: Exception) {
                                emptyList()
                            }
                        if (currentVideo == id) segments = found
                    }
            }
        }
        if (segments.isEmpty()) return
        val pos = position() ?: return
        val hit = nextSkipTarget(segments, pos, done, duration()) ?: return
        done += hit.first
        seek(hit.second)
    }
}
