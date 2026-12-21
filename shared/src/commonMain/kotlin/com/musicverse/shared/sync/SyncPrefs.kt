package com.musicverse.shared.sync

import com.musicverse.shared.data.storage.KeyValueStore

/** Pilihan jeda sinkron periodik (jam). WorkManager menolak < 15 menit; pilihan ini sengaja jauh di atasnya. */
val SyncIntervalChoicesHours: List<Int> = listOf(6, 12, 24)

const val DEFAULT_SYNC_INTERVAL_HOURS = 24

/**
 * Pengaturan sinkron periodik. Bawaan MENYALA (jeda 24 jam): sinkron otomatis menyentuh akun pihak ketiga di latar belakang;
 * pengguna bisa mematikannya di Pengaturan. [wifiOnly] bawaan menyala (hemat kuota).
 */
data class SyncPrefs(
    val periodic: Boolean = true,
    val intervalHours: Int = DEFAULT_SYNC_INTERVAL_HOURS,
    val wifiOnly: Boolean = true,
) {
    /** Nilai di luar [SyncIntervalChoicesHours] (data rusak/versi lain) dirapikan ke pilihan terdekat yang sah. */
    fun normalized(): SyncPrefs =
        copy(intervalHours = SyncIntervalChoicesHours.minByOrNull { kotlin.math.abs(it - intervalHours) } ?: DEFAULT_SYNC_INTERVAL_HOURS)
}

class SyncPrefsStore(
    private val store: KeyValueStore,
) {
    suspend fun read(): SyncPrefs =
        SyncPrefs(
            periodic = store.get(K_PERIODIC) != "0",
            intervalHours = store.get(K_HOURS)?.toIntOrNull() ?: DEFAULT_SYNC_INTERVAL_HOURS,
            wifiOnly = store.get(K_WIFI) != "0",
        ).normalized()

    suspend fun write(prefs: SyncPrefs) {
        val p = prefs.normalized()
        store.set(K_PERIODIC, if (p.periodic) "1" else "0")
        store.set(K_HOURS, p.intervalHours.toString())
        store.set(K_WIFI, if (p.wifiOnly) "1" else "0")
    }

    private companion object {
        const val K_PERIODIC = "sync.periodic.enabled"
        const val K_HOURS = "sync.periodic.hours"
        const val K_WIFI = "sync.periodic.wifi_only"
    }
}

/** Jejak putaran terakhir untuk layar (waktu + layanan yang butuh masuk ulang). Tanpa data lagu/akun. */
class SyncStatusStore(
    private val store: KeyValueStore,
) {
    suspend fun lastRunAtMs(): Long? = store.get(K_LAST)?.toLongOrNull()

    suspend fun needsLogin(provider: SyncProvider): Boolean = store.get(K_NEEDS + provider.key) == "1"

    suspend fun record(summary: SyncRunSummary) {
        store.set(K_LAST, summary.finishedAtMs.toString())
        for (r in summary.results) {
            when (r.status) {
                ProviderSyncStatus.NeedsLogin -> store.set(K_NEEDS + r.provider.key, "1")
                ProviderSyncStatus.Done -> store.remove(K_NEEDS + r.provider.key)
                else -> Unit
            }
        }
    }

    suspend fun clearNeedsLogin(provider: SyncProvider) {
        store.remove(K_NEEDS + provider.key)
    }

    private companion object {
        const val K_LAST = "sync.last_run_ms"
        const val K_NEEDS = "sync.needs_login."
    }
}
