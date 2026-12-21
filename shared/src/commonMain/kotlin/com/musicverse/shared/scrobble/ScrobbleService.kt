package com.musicverse.shared.scrobble

import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.data.remote.ApiHttp
import com.musicverse.shared.data.storage.KeyValueStore
import com.musicverse.shared.domain.player.PlaybackStatus
import com.musicverse.shared.domain.player.PlayerSnapshot
import com.musicverse.shared.domain.track.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

/** Pengaturan scrobbling, disimpan di [KeyValueStore] (kunci baru, bukan impor legacy). */
data class ScrobbleConfig(
    val lastFmEnabled: Boolean = false,
    val lastFmApiKey: String = "",
    val lastFmApiSecret: String = "",
    val lastFmUsername: String = "",
    val lastFmSessionKey: String = "",
    val lastFmNowPlaying: Boolean = true,
    val listenBrainzEnabled: Boolean = false,
    val listenBrainzToken: String = "",
    val listenBrainzUsername: String = "",
    val listenBrainzBaseUrl: String = ListenBrainzClient.LISTENBRAINZ_BASE,
    val listenBrainzNowPlaying: Boolean = true,
    val rules: ScrobbleRules = ScrobbleRules(),
) {
    val lastFmReady: Boolean
        get() = lastFmEnabled && lastFmApiKey.isNotBlank() && lastFmApiSecret.isNotBlank() && lastFmSessionKey.isNotBlank()
    val listenBrainzReady: Boolean get() = listenBrainzEnabled && listenBrainzToken.isNotBlank()
}

const val SCROBBLE_CONFIG_KEY: String = "mv2:scrobble:config:v1"

class ScrobbleConfigStore(
    private val store: KeyValueStore,
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun load(): ScrobbleConfig {
        val raw = store.get(SCROBBLE_CONFIG_KEY) ?: return ScrobbleConfig()
        val o =
            try {
                json.parseToJsonElement(raw) as? JsonObject
            } catch (_: Exception) {
                null
            } ?: return ScrobbleConfig()
        val d = ScrobbleConfig()
        fun s(k: String, def: String) = (o[k] as? JsonPrimitive)?.contentOrNull ?: def
        fun b(k: String, def: Boolean) = (o[k] as? JsonPrimitive)?.booleanOrNull ?: def
        val rd = d.rules
        return ScrobbleConfig(
            lastFmEnabled = b("lfEnabled", d.lastFmEnabled),
            lastFmApiKey = s("lfKey", ""),
            lastFmApiSecret = s("lfSecret", ""),
            lastFmUsername = s("lfUser", ""),
            lastFmSessionKey = s("lfSession", ""),
            lastFmNowPlaying = b("lfNow", d.lastFmNowPlaying),
            listenBrainzEnabled = b("lbEnabled", d.listenBrainzEnabled),
            listenBrainzToken = s("lbToken", ""),
            listenBrainzUsername = s("lbUser", ""),
            listenBrainzBaseUrl = s("lbBase", d.listenBrainzBaseUrl).ifBlank { d.listenBrainzBaseUrl },
            listenBrainzNowPlaying = b("lbNow", d.listenBrainzNowPlaying),
            rules =
                ScrobbleRules(
                    minTrackSeconds = ((o["minSec"] as? JsonPrimitive)?.intOrNull ?: rd.minTrackSeconds).coerceIn(10, 600),
                    fraction = ((o["fraction"] as? JsonPrimitive)?.floatOrNull ?: rd.fraction).coerceIn(0.2f, 1f),
                    maxDelaySeconds = ((o["maxSec"] as? JsonPrimitive)?.intOrNull ?: rd.maxDelaySeconds).coerceIn(30, 600),
                ),
        )
    }

    suspend fun save(config: ScrobbleConfig) {
        store.set(
            SCROBBLE_CONFIG_KEY,
            buildJsonObject {
                put("lfEnabled", config.lastFmEnabled)
                put("lfKey", config.lastFmApiKey)
                put("lfSecret", config.lastFmApiSecret)
                put("lfUser", config.lastFmUsername)
                put("lfSession", config.lastFmSessionKey)
                put("lfNow", config.lastFmNowPlaying)
                put("lbEnabled", config.listenBrainzEnabled)
                put("lbToken", config.listenBrainzToken)
                put("lbUser", config.listenBrainzUsername)
                put("lbBase", config.listenBrainzBaseUrl)
                put("lbNow", config.listenBrainzNowPlaying)
                put("minSec", config.rules.minTrackSeconds)
                put("fraction", config.rules.fraction)
                put("maxSec", config.rules.maxDelaySeconds)
            }.toString(),
        )
    }
}

/** Klien siap pakai dari [config]; hanya layanan yang menyala dan lengkap kredensialnya. */
fun buildScrobbleClients(
    config: ScrobbleConfig,
    http: ApiHttp,
): List<ScrobbleClient> =
    buildList {
        if (config.lastFmReady) {
            add(LastFmClient(http, config.lastFmApiKey, config.lastFmApiSecret, config.lastFmSessionKey))
        }
        if (config.listenBrainzReady) {
            add(ListenBrainzClient(http, config.listenBrainzToken, config.listenBrainzBaseUrl))
        }
    }

/**
 * Perekat: baca pemutar -> [ScrobbleTracker] -> kirim "sedang diputar" -> antrekan scrobble -> kirim dengan
 * percobaan ulang. Scrobble SELALU masuk antrean dulu (tahan offline/restart), baru dicoba kirim.
 *
 * [config] dan [clients] dibaca tiap kali dipakai, jadi pengaturan baru berlaku tanpa memulai ulang.
 */
class ScrobbleService(
    private val scope: CoroutineScope,
    private val queue: PendingScrobbleQueue,
    private val config: () -> ScrobbleConfig,
    private val clients: () -> List<ScrobbleClient>,
    private val clock: Clock,
    private val monotonicMs: () -> Long,
) {
    private val tracker = ScrobbleTracker { config().rules }
    private val sendLock = Mutex()
    private val authFailed = MutableStateFlow<Set<ScrobbleProvider>>(emptySet())

    /** Layanan yang menolak kredensial dan butuh masuk ulang (untuk banner di pengaturan). */
    val needsLogin: StateFlow<Set<ScrobbleProvider>> get() = authFailed

    private var loop: Job? = null

    /** Sinkron; panggil dari satu thread. Bisa dipanggil tiap detik dan tiap snapshot berubah. */
    fun onPlayer(
        track: Track?,
        playing: Boolean,
        durationSecondsOverride: Int? = null,
    ) {
        val active = clients()
        if (active.isEmpty()) {
            // Tetap lacak supaya menyalakan layanan di tengah lagu tidak mengirim scrobble basi.
            tracker.update(track, playing, monotonicMs(), clock.nowMs(), durationSecondsOverride)
            return
        }
        for (action in tracker.update(track, playing, monotonicMs(), clock.nowMs(), durationSecondsOverride)) {
            when (action) {
                is ScrobbleAction.NowPlaying -> scope.launch { sendNowPlaying(action.track, active) }
                is ScrobbleAction.Submit -> scope.launch { enqueueAndSend(action.candidate, active) }
            }
        }
    }

    fun onSnapshot(
        snapshot: PlayerSnapshot,
        durationSecondsOverride: Int? = null,
    ) {
        onPlayer(snapshot.state.currentTrack, snapshot.state.status == PlaybackStatus.Playing, durationSecondsOverride)
    }

    /**
     * Mulai pengulangan: denyut tiap 1 dtk dari [latest] dan kirim ulang antrean tiap 30 dtk. [engineDurationSeconds]
     * = durasi dari mesin untuk lagu yang `durationSeconds`-nya kosong.
     */
    fun start(
        engineDurationSeconds: () -> Int? = { null },
        latest: () -> PlayerSnapshot,
    ) {
        if (loop?.isActive == true) return
        loop =
            scope.launch {
                var sinceFlush = 0
                while (isActive) {
                    try {
                        onSnapshot(latest(), engineDurationSeconds())
                        sinceFlush++
                        if (sinceFlush >= FLUSH_EVERY_TICKS) {
                            sinceFlush = 0
                            flush()
                        }
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (_: Exception) {
                        // satu denyut gagal tidak boleh menghentikan scrobbling
                    }
                    delay(1_000)
                }
            }
    }

    fun stop() {
        loop?.cancel()
        loop = null
    }

    /** Kirim ulang entri antrean yang sudah jatuh tempo. Berhenti per layanan di kegagalan sementara pertama. */
    suspend fun flush() {
        sendLock.withLock {
            val byProvider = clients().associateBy { it.provider }
            if (byProvider.isEmpty()) return
            val blocked = HashSet<ScrobbleProvider>()
            val now = clock.nowMs()
            for (entry in queue.all()) {
                if (entry.provider in blocked || entry.nextAttemptAtMs > now) continue
                val client = byProvider[entry.provider] ?: continue
                handle(client, entry, client.scrobble(entry), blocked)
            }
        }
    }

    private suspend fun enqueueAndSend(
        candidate: ScrobbleCandidate,
        active: List<ScrobbleClient>,
    ) {
        val track = candidate.track
        val artist = primaryArtist(track.artistText)
        if (artist.isEmpty() || track.title.isBlank()) return
        val entries =
            active.map {
                PendingScrobble(
                    id = "${it.provider.code}:${candidate.startedAtSeconds}:${track.id.value}",
                    provider = it.provider,
                    artist = artist,
                    title = track.title.trim(),
                    album = track.album.takeIf { a -> a.isNotBlank() },
                    durationSeconds = track.durationSeconds,
                    timestampSeconds = candidate.startedAtSeconds,
                )
            }
        queue.add(entries)
        flush()
    }

    private suspend fun sendNowPlaying(
        track: Track,
        active: List<ScrobbleClient>,
    ) {
        val artist = primaryArtist(track.artistText)
        if (artist.isEmpty() || track.title.isBlank()) return
        val cfg = config()
        for (client in active) {
            val wanted = if (client.provider == ScrobbleProvider.LastFm) cfg.lastFmNowPlaying else cfg.listenBrainzNowPlaying
            if (!wanted) continue
            val result =
                try {
                    client.nowPlaying(artist, track.title.trim(), track.album.takeIf { it.isNotBlank() }, track.durationSeconds)
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    continue
                }
            if (result.failure == FailureKind.Auth) markAuthFailed(client.provider)
        }
    }

    private suspend fun handle(
        client: ScrobbleClient,
        entry: PendingScrobble,
        result: SubmitResult,
        blocked: MutableSet<ScrobbleProvider>,
    ) {
        when (result.failure) {
            null -> {
                queue.remove(entry.id)
                clearAuthFailed(client.provider)
            }
            FailureKind.Permanent -> queue.remove(entry.id)
            FailureKind.Auth -> {
                // Buang yang ini (percuma dicoba ulang dengan kredensial sama) dan hentikan layanan ini dulu.
                queue.remove(entry.id)
                markAuthFailed(client.provider)
                blocked += client.provider
            }
            FailureKind.Retry -> {
                val attempts = entry.attempts + 1
                queue.update(entry.copy(attempts = attempts, nextAttemptAtMs = clock.nowMs() + nextAttemptDelayMs(attempts)))
                blocked += client.provider
            }
        }
    }

    private fun markAuthFailed(provider: ScrobbleProvider) {
        authFailed.value = authFailed.value + provider
    }

    private fun clearAuthFailed(provider: ScrobbleProvider) {
        if (provider in authFailed.value) authFailed.value = authFailed.value - provider
    }

    private companion object {
        const val FLUSH_EVERY_TICKS = 30
    }
}
