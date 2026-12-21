package com.musicverse.shared.domain.download.run

import com.musicverse.shared.core.log.Logger
import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.domain.download.DEFAULT_FAILURE_TEXT
import com.musicverse.shared.domain.download.DOWNLOAD_CONDITION_POLL_MS
import com.musicverse.shared.domain.download.DownloadJob
import com.musicverse.shared.domain.download.DownloadQueueMachine
import com.musicverse.shared.domain.download.DownloadSettings
import com.musicverse.shared.domain.download.JobEvent
import com.musicverse.shared.domain.download.QueueAction
import com.musicverse.shared.domain.download.QueueEffect
import com.musicverse.shared.domain.download.QueueEvent
import com.musicverse.shared.domain.download.QueueReply
import com.musicverse.shared.domain.download.QueueState
import com.musicverse.shared.domain.download.QueueSystemEvent
import com.musicverse.shared.domain.download.SavedDownloadQueue
import com.musicverse.shared.domain.download.finish.PublicCopyPort
import com.musicverse.shared.domain.download.index.copyDownloadsToPublicFolder
import com.musicverse.shared.domain.download.restoreDownloadQueue
import com.musicverse.shared.domain.repository.DownloadRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Antrean masih punya kerja: ada lagu berjalan, atau ada lagu yang boleh jalan (termasuk MENUNGGU syarat Wi-Fi/cas,
 * seperti `DownloadService` legacy yang tetap foreground saat menunggu). Dijeda atau habis = tidak aktif. Dipakai
 * pemilik latar belakang (Worker) untuk tahu kapan harus ada dan kapan boleh selesai.
 */
val QueueState.isActive: Boolean
    get() = running || queue.any { it.forced } || (!paused && queue.any { !it.held })

/**
 * Pemilik antrean unduhan (Fase 16.7): memutar [DownloadQueueMachine] di atas satu kotak masuk berurutan dan
 * menjalankan efeknya. Padanan sisi-efek `downloads.ts` (`pump`, `persistQueue`, `updateWatch`, `notify`,
 * `initDownloads`) + `setExportMusicEnabled`.
 *
 * Semua [QueueEvent] (aksi pengguna, perubahan sistem, laporan pengunduh) masuk lewat SATU saluran dan diproses satu
 * per satu, jadi mesin tidak pernah dipanggil bersamaan walau laporan datang dari thread unduhan. Satu lagu berjalan
 * sekaligus (mesin yang menjamin). Penyimpanan antrean/setelan memakai saluran "nilai terbaru" supaya tulis yang
 * basi tidak menimpa yang baru.
 *
 * Tidak mengenal Android: notifikasi, izin, syarat, dan pengunduh datang lewat port ([DownloadRunPorts]).
 */
class DownloadQueueController(
    private val repository: DownloadRepository,
    private val executor: DownloadJobExecutor,
    private val conditions: DownloadConditionsReader,
    private val notifier: DownloadNotifier,
    private val permission: NotificationPermissionPort,
    private val lyrics: DownloadLyricsSaver,
    private val clock: Clock,
    private val scope: CoroutineScope,
    private val publicCopy: PublicCopyPort? = null,
    private val logger: Logger? = null,
    /** Menghapus `.part` lagu yang dibatalkan saat sedang berjalan (`FileTransferPort.deletePart`). */
    private val discardPartial: suspend (String) -> Unit = {},
    private val machine: DownloadQueueMachine = DownloadQueueMachine(),
) {
    private class Envelope(
        val event: QueueEvent,
        val reply: CompletableDeferred<QueueReply?>?,
    )

    private val stateFlow = MutableStateFlow(QueueState())
    private val inbox = Channel<Envelope>(Channel.UNLIMITED)
    private val queueWrites = Channel<SavedDownloadQueue>(Channel.CONFLATED)
    private val settingsWrites = Channel<DownloadSettings>(Channel.CONFLATED)
    private var started = false
    private var watchJob: Job? = null
    private var permissionAsked = false

    /** State terbaru untuk UI. Hanya berubah lewat mesin. */
    val state: StateFlow<QueueState> = stateFlow.asStateFlow()

    /** true selama [isActive]; tiap perubahan sekali. */
    val activity: Flow<Boolean> = stateFlow.map { it.isActive }.distinctUntilChanged()

    /**
     * Memulai pengendali dan memulihkan antrean (`initDownloads`): setelan, kunci unduhan selesai, lalu antrean
     * tersimpan (dijeda sampai pengguna menekan lanjutkan). Aman dipanggil berulang. Panggil SETELAH rekonsiliasi
     * indeks supaya kunci unduhan benar (urutan peluncuran D16-13, `DownloadLaunch`).
     */
    suspend fun start() {
        if (started) return
        started = true
        scope.launch { consume() }
        scope.launch { writeQueues() }
        scope.launch { writeSettings() }
        val settings = repository.settings()
        val keys = repository.downloadedKeys()
        val restored = restoreDownloadQueue(repository.loadQueue(), keys)
        post(QueueSystemEvent.SettingsChanged(settings))
        post(QueueSystemEvent.DownloadedKeysChanged(keys))
        post(QueueSystemEvent.Restore(restored))
    }

    /**
     * Aksi pengguna; jawabannya = nilai kembali fungsi legacy (`downloadTrack`, `holdDownload`, ...). Bila syarat
     * Wi-Fi/cas menyala, syarat dibaca DULU supaya lagu pertama tidak mulai di data seluler (legacy `pump` membaca
     * ulang sebelum tiap lagu, `conditionsBlocked`).
     */
    suspend fun dispatch(action: QueueAction): QueueReply? {
        refreshConditionsIfNeeded()
        val reply = CompletableDeferred<QueueReply?>()
        inbox.send(Envelope(action, reply))
        return reply.await()
    }

    /** Peristiwa tanpa jawaban (laporan pengunduh, perubahan sistem). Tidak memblokir. */
    fun post(event: QueueEvent) {
        inbox.trySend(Envelope(event, null))
    }

    /**
     * Setelan baru dari layar Pengaturan. Menyalakan "salin ke Musik" juga menyalin unduhan yang SUDAH ada
     * (`setExportMusicEnabled(true)`), berhenti segera bila saklar dimatikan lagi.
     */
    fun updateSettings(settings: DownloadSettings) {
        val before = stateFlow.value.settings
        post(QueueSystemEvent.SettingsChanged(settings))
        val port = publicCopy
        if (port != null && settings.exportMusic && !before.exportMusic) {
            scope.launch { copyExisting(port) }
        }
    }

    /** Daftar unduhan selesai berubah di luar antrean (mis. pengguna menghapus lagu). */
    suspend fun refreshDownloadedKeys() {
        post(QueueSystemEvent.DownloadedKeysChanged(repository.downloadedKeys()))
    }

    // ------------------------------------------------------------------------------------------ kotak masuk

    private suspend fun consume() {
        for (envelope in inbox) {
            val transition =
                try {
                    machine.reduce(stateFlow.value, envelope.event, clock.nowMs())
                } catch (e: CancellationException) {
                    throw e
                } catch (e: IllegalStateException) {
                    // Mesin murni tidak melempar; bila ada cacat, jangan matikan seluruh antrean.
                    logger?.error("The download queue engine rejected an event (${e::class.simpleName}).")
                    envelope.reply?.complete(null)
                    continue
                }
            stateFlow.value = transition.state
            envelope.reply?.complete(transition.reply)
            for (effect in transition.effects) run(effect)
        }
    }

    private suspend fun run(effect: QueueEffect) {
        when (effect) {
            is QueueEffect.StartJob -> scope.launch { runJob(effect.job) }
            is QueueEffect.Persist -> queueWrites.trySend(effect.saved)
            is QueueEffect.PersistSettings -> settingsWrites.trySend(effect.settings)
            is QueueEffect.WatchConditions -> watch(effect.enabled)
            is QueueEffect.Notify -> notifier.show(effect)
            is QueueEffect.DiscardPartial ->
                // Sebelum StartJob berikutnya (urutan efek): lagu yang sama diantrekan lagi tidak boleh kehilangan `.part` barunya.
                try {
                    discardPartial(effect.key)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    logger?.warn("Partial download was not removed (${e::class.simpleName}).")
                }
            QueueEffect.AskNotificationPermission -> askPermissionOnce()
            is QueueEffect.SaveLyrics ->
                scope.launch {
                    try {
                        lyrics.save(effect.track, effect.key)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        logger?.warn("Download lyrics were not saved (${e::class.simpleName}).")
                    }
                }
        }
    }

    // ------------------------------------------------------------------------------------------ lagu berjalan

    private suspend fun runJob(job: DownloadJob) {
        val key = job.key
        val result =
            try {
                executor.run(
                    job = job,
                    settings = stateFlow.value.settings,
                    shouldInterrupt = { stateFlow.value.shouldInterrupt(key) },
                    shouldAbort = { stateFlow.value.shouldAbort(key) },
                    report = { post(it) },
                )
            } catch (e: CancellationException) {
                // Cakupan dihentikan: `.part` dibiarkan supaya bisa disambung; antrean tersimpan sudah memuat lagu ini.
                throw e
            } catch (e: Exception) {
                logger?.error("Download failed unexpectedly (${e::class.simpleName}).")
                JobResult.Failed(DEFAULT_FAILURE_TEXT)
            }
        // Lagu berikutnya diputuskan mesin segera setelah laporan ini: syarat harus segar (`conditionsBlocked`).
        refreshConditionsIfNeeded()
        post(
            when (result) {
                is JobResult.Done -> JobEvent.Succeeded(key)
                is JobResult.Failed -> JobEvent.Failed(key, result.message)
                JobResult.Interrupted -> JobEvent.Interrupted(key)
            },
        )
    }

    // ------------------------------------------------------------------------------------------ sampingan

    private suspend fun writeQueues() {
        for (saved in queueWrites) {
            try {
                repository.saveQueue(saved)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger?.warn("Download queue was not saved (${e::class.simpleName}).")
            }
        }
    }

    private suspend fun writeSettings() {
        for (settings in settingsWrites) {
            try {
                repository.setSettings(settings)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger?.warn("Download settings were not saved (${e::class.simpleName}).")
            }
        }
    }

    /** `updateWatch`: baca syarat segera, lalu tiap [DOWNLOAD_CONDITION_POLL_MS] selama diminta. */
    private fun watch(enabled: Boolean) {
        watchJob?.cancel()
        watchJob = null
        if (!enabled) return
        watchJob =
            scope.launch {
                while (true) {
                    postConditions()
                    delay(DOWNLOAD_CONDITION_POLL_MS)
                }
            }
    }

    /** Membaca syarat dan memasukkannya ke antrean bila saklar Wi-Fi/cas menyala; tak terbaca = tidak memblokir. */
    private suspend fun refreshConditionsIfNeeded() {
        val settings = stateFlow.value.settings
        if (!settings.wifiOnly && !settings.chargingOnly) return
        postConditions()
    }

    private suspend fun postConditions() {
        try {
            val read = conditions.read()
            post(QueueSystemEvent.ConditionsRead(read.cellular, read.unplugged))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            post(QueueSystemEvent.ConditionsRead(cellular = false, unplugged = false))
        }
    }

    private fun askPermissionOnce() {
        if (permissionAsked) return
        permissionAsked = true
        scope.launch {
            try {
                permission.requestOnce()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger?.warn("Notification permission could not be requested (${e::class.simpleName}).")
            }
        }
    }

    private suspend fun copyExisting(port: PublicCopyPort) {
        try {
            val items = repository.downloads().first()
            val summary = copyDownloadsToPublicFolder(items, { stateFlow.value.settings.exportMusic }, port)
            logger?.info(
                "Copy to Music: ${summary.copied} copied, ${summary.failed} failed" +
                    if (summary.interrupted) " (interrupted)." else ".",
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger?.warn("Copy to Music failed (${e::class.simpleName}).")
        }
    }
}
