package com.musicverse.shared.domain.download

import com.musicverse.shared.domain.track.Track
import kotlin.math.max

/**
 * Mesin antrean unduhan (Fase 16.2): fungsi MURNI `(state, event, nowMs) -> transition`, bentuknya sama dengan
 * `PlaybackMachine`. Padanan logika antrean di `native/downloads.ts` (`enqueue`, `pump`, `pauseDownloads`,
 * `holdDownload`, `downloadNow`, `retryDownload`, `cancelQueued`, `initDownloads`, hitungan sesi, teks notifikasi).
 * Tanpa I/O, coroutine, jam, atau jaringan: waktu dari `nowMs`, syarat Wi-Fi/cas dari
 * [QueueSystemEvent.ConditionsRead],
 * kerja nyata dari [QueueEffect.StartJob] yang dijalankan adaptor (16.4+), hasilnya kembali sebagai [JobEvent].
 *
 * Satu lagu berjalan sekaligus ([QueueState.current]). `pump` legacy (loop) menjadi [DownloadQueueMachine] sendiri:
 * tiap pemicu (tambah lagu, lanjutkan, lepas tahan, unduh sekarang, syarat terpenuhi, lagu selesai) memanggil langkah
 * yang sama, yang memilih lagu berikutnya atau mengakhiri putaran (blok `finally` legacy: notifikasi dijeda/menunggu,
 * atau sesi selesai).
 *
 * TIDAK dibawa (menunggu Fase 18 / diganti WorkManager, D16-1 dan D16-5): penyerahan lebih awal ke antrean native
 * (`handoff`, `prefetchAhead`, `releasePrefetched`, `NATIVE_LOOKAHEAD`), pilihan manual, sumber yang dilewati
 * (`avoid`).
 */

/** Jeda minimum antar-notifikasi progres (`notify`, 600 md); notifikasi paksa tidak ditahan. */
const val NOTIFY_MIN_GAP_MS: Long = 600L

/** Selang membaca ulang syarat Wi-Fi/cas selama ada antrean (`NET_POLL_MS`); dipakai [QueueEffect.WatchConditions]. */
const val DOWNLOAD_CONDITION_POLL_MS: Long = 4_000L

/** Unduhan gagal yang bisa dicoba lagi. [epoch] = sesi saat gagal; coba ulang hanya mengurangi sesi yang sama. */
data class FailedEntry(
    val job: DownloadJob,
    val epoch: Int,
)

/**
 * State penuh mesin antrean. Hanya [DownloadQueueMachine] yang boleh mengubahnya.
 * [queue] = menunggu (urutan jalan); [current] = sedang diproses (sudah keluar dari [queue], tetap ikut disimpan).
 * [transfers] = yang tampil di UI (menunggu, berjalan, gagal); lagu selesai keluar dari sini.
 */
data class QueueState(
    val queue: List<DownloadJob> = emptyList(),
    val current: DownloadJob? = null,
    val transfers: Map<String, Transfer> = emptyMap(),
    val failed: Map<String, FailedEntry> = emptyMap(),
    /** Kunci unduhan selesai; diisi [QueueSystemEvent.DownloadedKeysChanged] dan bertambah saat sukses. */
    val downloadedKeys: Set<String> = emptySet(),
    val settings: DownloadSettings = DownloadSettings(),
    /** Koneksi seluler; hanya bermakna bila `wifiOnly` menyala. */
    val cellular: Boolean = false,
    /** HP tidak dicas; hanya bermakna bila `chargingOnly` menyala. */
    val unplugged: Boolean = false,
    val paused: Boolean = false,
    /** Jumlah lagu antrean pulihan yang menunggu "Lanjutkan unduhan". */
    val restored: Int = 0,
    val sessionTotal: Int = 0,
    val sessionDone: Int = 0,
    val sessionFailed: Int = 0,
    /** Naik tiap sesi selesai; "coba lagi" hanya mengurangi hitungan gagal sesi yang masih berjalan. */
    val sessionEpoch: Int = 0,
    /** Adaptor sedang diminta memantau syarat Wi-Fi/cas ([QueueEffect.WatchConditions]). */
    val watching: Boolean = false,
    val notifyAtMs: Long? = null,
) {
    val running: Boolean get() = current != null

    /** Syarat yang belum terpenuhi sekarang, atau null. */
    val unmetCondition: HeldReason? get() = heldReason(settings, cellular, unplugged)

    /** Lagu yang belum selesai: berjalan + menunggu (tanpa yang gagal). */
    val pendingCount: Int get() = queue.size + (if (current != null) 1 else 0)

    /**
     * Padanan `throwIfPaused`: titik aman di pengunduh bertanya apakah lagu [key] harus berhenti. Lagu "unduh sekarang"
     * tidak pernah berhenti; yang lain berhenti bila ditahan satu per satu atau antrean dijeda. Bila true, pengunduh
     * mengirim [JobEvent.Interrupted] (bukan [JobEvent.Failed]).
     */
    fun shouldInterrupt(key: String): Boolean {
        val job = current ?: return false
        if (job.key != key) return false
        // Tahan/batal satu lagu adalah permintaan eksplisit: berlaku juga untuk lagu "unduh sekarang".
        return job.cancelled || job.held || (!job.forced && paused)
    }

    /**
     * Titik henti DI TENGAH mengunduh berkas: hanya atas permintaan eksplisit pengguna pada lagu ini (tahan atau
     * batalkan). Jeda semua tetap menunggu lagu berjalan selesai (lihat [shouldInterrupt]).
     */
    fun shouldAbort(key: String): Boolean {
        val job = current ?: return false
        return job.key == key && (job.cancelled || job.held)
    }

    /** Isi `download-queue:v1` sekarang: yang berjalan dulu, lalu yang menunggu, plus daftar gagal dan pesannya. */
    fun saved(): SavedDownloadQueue =
        SavedDownloadQueue(
            queue = (listOfNotNull(current) + queue).map { it.track },
            failed =
                failed.values.map {
                    FailedDownload(it.job.track, transfers[it.job.key]?.message ?: DEFAULT_FAILURE_TEXT)
                },
        )

    private fun wantsWatch(): Boolean =
        (settings.wifiOnly || settings.chargingOnly) && (queue.isNotEmpty() || current != null)

    internal fun withWatch(): QueueState = copy(watching = wantsWatch())
}

// ------------------------------------------------------------------------------------------------ masukan

sealed interface QueueEvent

/** Aksi pengguna. */
sealed interface QueueAction : QueueEvent {
    data class Enqueue(
        val track: Track,
    ) : QueueAction

    /** Unduh banyak lagu (satu playlist); balasan [QueueReply.Bulk]. */
    data class EnqueueAll(
        val tracks: List<Track>,
    ) : QueueAction

    /** Batalkan lagu: yang mengantre langsung dibuang; yang sedang berjalan dihentikan lalu dibuang (sisa `.part` dihapus). */
    data class Cancel(
        val key: String,
    ) : QueueAction

    /** Buang unduhan gagal dari daftar. */
    data class DismissError(
        val key: String,
    ) : QueueAction

    data class Retry(
        val key: String,
    ) : QueueAction

    data object RetryAllFailed : QueueAction

    data object Pause : QueueAction

    data object Resume : QueueAction

    /** Tahan SATU lagu (juga yang sedang diunduh: berhenti di tengah, `.part` disimpan); yang lain jalan terus. */
    data class Hold(
        val key: String,
    ) : QueueAction

    data class ResumeHeld(
        val key: String,
    ) : QueueAction

    /** Unduh sekarang: jalan walau dijeda atau syarat Wi-Fi/cas belum terpenuhi. */
    data class DownloadNow(
        val key: String,
    ) : QueueAction
}

/** Perubahan dari luar antrean. */
sealed interface QueueSystemEvent : QueueEvent {
    /** Setelan baru (semua saklar sekaligus). Saklar yang mati menghapus syaratnya; antrean lanjut bila bisa. */
    data class SettingsChanged(
        val settings: DownloadSettings,
    ) : QueueSystemEvent

    /** Hasil membaca syarat. Nilai hanya dipakai bila saklarnya menyala; yang tak terbaca dikirim false. */
    data class ConditionsRead(
        val cellular: Boolean,
        val unplugged: Boolean,
    ) : QueueSystemEvent

    /** Daftar unduhan yang sudah selesai berubah (mis. pengguna menghapus). Tidak menjalankan antrean. */
    data class DownloadedKeysChanged(
        val keys: Set<String>,
    ) : QueueSystemEvent

    /** Pulihkan antrean tersimpan (`initDownloads`): lagu menunggu dijeda dulu sampai pengguna menekan lanjutkan. */
    data class Restore(
        val restored: RestoredDownloadQueue,
    ) : QueueSystemEvent
}

/** Laporan pengunduh tentang lagu yang sedang berjalan ([QueueState.current]); kunci lain diabaikan. */
sealed interface JobEvent : QueueEvent {
    val key: String

    /** Berkas mulai diunduh, ukuran belum diketahui. */
    data class Downloading(
        override val key: String,
    ) : JobEvent

    data class Progress(
        override val key: String,
        val bytes: Long,
        val contentLength: Long,
    ) : JobEvent

    data class Succeeded(
        override val key: String,
    ) : JobEvent

    data class Failed(
        override val key: String,
        val message: String,
    ) : JobEvent

    /** Berhenti di titik aman karena ditahan/dijeda: kembali ke depan antrean, BUKAN gagal. */
    data class Interrupted(
        override val key: String,
    ) : JobEvent
}

// ------------------------------------------------------------------------------------------------ keluaran

enum class NotifyAction { Pause, Resume }

sealed interface QueueEffect {
    /** Jalankan unduhan lagu ini (resolve, unduh, periksa, simpan); lapor lewat [JobEvent]. */
    data class StartJob(
        val job: DownloadJob,
    ) : QueueEffect

    /** Tulis `download-queue:v1`; kedua daftar kosong = hapus kuncinya. Hanya dikirim bila isinya berubah. */
    data class Persist(
        val saved: SavedDownloadQueue,
    ) : QueueEffect

    data class PersistSettings(
        val settings: DownloadSettings,
    ) : QueueEffect

    /** Mulai/hentikan membaca syarat tiap [DOWNLOAD_CONDITION_POLL_MS], hasilnya [QueueSystemEvent.ConditionsRead]. */
    data class WatchConditions(
        val enabled: Boolean,
    ) : QueueEffect

    data class Notify(
        val title: String,
        val text: String,
        val percent: Int?,
        val done: Boolean,
        val force: Boolean,
        val waiting: Boolean,
        val action: NotifyAction?,
    ) : QueueEffect

    /** Adaptor meminta izin notifikasi sekali saja (`askNotificationPermissionOnce`). */
    data object AskNotificationPermission : QueueEffect

    /** Lagu yang dibatalkan: buang `.part` dan catatan ukurannya. Dikirim SETELAH pengunduhnya berhenti. */
    data class DiscardPartial(
        val key: String,
    ) : QueueEffect

    /** Lirik ikut disimpan supaya tampil offline; usaha terbaik. */
    data class SaveLyrics(
        val track: Track,
        val key: String,
    ) : QueueEffect
}

/** Jawaban sinkron atas sebuah aksi (nilai kembali fungsi legacy). */
sealed interface QueueReply {
    data class Enqueued(
        val result: EnqueueResult,
    ) : QueueReply

    data class Bulk(
        val result: BulkEnqueueResult,
    ) : QueueReply

    /** `holdDownload`, `resumeHeld`, `downloadNow`, `retryDownload`: false = lagunya tidak ada / tidak bisa. */
    data class Accepted(
        val ok: Boolean,
    ) : QueueReply

    data class RetriedAll(
        val count: Int,
    ) : QueueReply
}

data class QueueTransition(
    val state: QueueState,
    val effects: List<QueueEffect> = emptyList(),
    val reply: QueueReply? = null,
)

// ------------------------------------------------------------------------------------------------ mesin

class DownloadQueueMachine {
    private class Acc(
        var s: QueueState,
        val nowMs: Long,
    ) {
        val fx = ArrayList<QueueEffect>()
        var reply: QueueReply? = null
    }

    fun reduce(
        state: QueueState,
        event: QueueEvent,
        nowMs: Long,
    ): QueueTransition {
        val a = Acc(state, nowMs)
        dispatch(a, event)
        val next = a.s.withWatch()
        val fx = a.fx
        val saved = next.saved()
        if (saved != state.saved()) fx += QueueEffect.Persist(saved)
        if (next.settings != state.settings) fx += QueueEffect.PersistSettings(next.settings)
        if (next.watching != state.watching) fx += QueueEffect.WatchConditions(next.watching)
        return QueueTransition(next, fx, a.reply)
    }

    private fun dispatch(
        a: Acc,
        event: QueueEvent,
    ) {
        when (event) {
            is QueueAction -> action(a, event)
            is QueueSystemEvent -> system(a, event)
            is JobEvent -> job(a, event)
        }
    }

    // ---------------------------------------------------------------- aksi pengguna

    private fun action(
        a: Acc,
        e: QueueAction,
    ) {
        when (e) {
            is QueueAction.Enqueue -> {
                val result = enqueueOne(a, e.track)
                a.reply = QueueReply.Enqueued(result)
                if (result == EnqueueResult.Queued) {
                    a.fx += QueueEffect.AskNotificationPermission
                    pump(a)
                }
            }
            is QueueAction.EnqueueAll -> {
                var queued = 0
                var already = 0
                var busy = 0
                for (track in e.tracks) {
                    when (enqueueOne(a, track)) {
                        EnqueueResult.Queued -> queued += 1
                        EnqueueResult.Already -> already += 1
                        EnqueueResult.Busy -> busy += 1
                        EnqueueResult.Unsupported -> Unit
                    }
                }
                a.reply = QueueReply.Bulk(BulkEnqueueResult(queued, already, busy))
                if (queued > 0) {
                    a.fx += QueueEffect.AskNotificationPermission
                    pump(a)
                }
            }
            is QueueAction.Cancel -> cancel(a, e.key)
            is QueueAction.DismissError -> {
                val s = a.s
                if (s.current?.key == e.key) return
                a.s = s.copy(failed = s.failed - e.key, transfers = s.transfers - e.key)
            }
            is QueueAction.Retry -> a.reply = QueueReply.Accepted(retryOne(a, e.key))
            QueueAction.RetryAllFailed -> {
                var count = 0
                for (key in a.s.failed.keys.toList()) if (retryOne(a, key)) count += 1
                a.reply = QueueReply.RetriedAll(count)
            }
            QueueAction.Pause -> {
                // Antrean kosong: tidak ada yang dijeda. Yang berjalan diselesaikan dulu (berhenti di titik aman).
                if (a.s.queue.isNotEmpty()) a.s = a.s.copy(paused = true)
            }
            QueueAction.Resume -> {
                a.s = a.s.copy(paused = false, restored = 0)
                pump(a)
            }
            is QueueAction.Hold -> a.reply = QueueReply.Accepted(hold(a, e.key))
            is QueueAction.ResumeHeld -> {
                val s = a.s
                val index = s.queue.indexOfFirst { it.key == e.key }
                if (index < 0) {
                    a.reply = QueueReply.Accepted(false)
                    return
                }
                a.s =
                    s.copy(
                        queue = s.queue.mapIndexed { i, j -> if (i == index) j.copy(held = false) else j },
                        transfers = s.transfers.withHeld(e.key, false),
                    )
                a.reply = QueueReply.Accepted(true)
                pump(a)
            }
            is QueueAction.DownloadNow -> {
                val s = a.s
                val index = s.queue.indexOfFirst { it.key == e.key }
                if (index < 0) {
                    a.reply = QueueReply.Accepted(false)
                    return
                }
                val base = s.transfers[e.key] ?: Transfer(e.key, TransferStatus.Queued)
                a.s =
                    s.copy(
                        queue = s.queue.mapIndexed { i, j -> if (i == index) forceNow(j) else j },
                        transfers = s.transfers.withTransfer(base.copy(forced = true, held = false)),
                    )
                a.reply = QueueReply.Accepted(true)
                pump(a)
            }
        }
    }

    /** Padanan `enqueue` (tanpa pump). */
    private fun enqueueOne(
        a: Acc,
        track: Track,
    ): EnqueueResult {
        val s = a.s
        val result = decideEnqueue(track, s.downloadedKeys, s.transfers)
        if (result != EnqueueResult.Queued) return result
        val key = downloadKeyOf(track)
        a.s =
            s.copy(
                queue = s.queue + DownloadJob(track, key),
                sessionTotal = s.sessionTotal + 1,
                transfers = s.transfers + (key to Transfer(key, TransferStatus.Queued, title = track.title)),
            )
        return result
    }

    /** Padanan `retryDownload`: true bila lagunya masuk antrean lagi. */
    private fun retryOne(
        a: Acc,
        key: String,
    ): Boolean {
        val entry = a.s.failed[key] ?: return false
        var s = a.s.copy(failed = a.s.failed - key)
        // Gagal yang sudah dihitung di sesi berjalan dicabut; sesi yang sudah selesai tidak diubah.
        if (entry.epoch == s.sessionEpoch) s = s.copy(sessionFailed = max(0, s.sessionFailed - 1))
        a.s = s
        val result = enqueueOne(a, entry.job.track)
        if (result != EnqueueResult.Queued) return false
        a.fx += QueueEffect.AskNotificationPermission
        pump(a)
        return true
    }

    private fun cancel(
        a: Acc,
        key: String,
    ) {
        var s = a.s
        val running = s.current
        if (running != null && running.key == key) {
            // Lagu berjalan: tandai saja. Pengunduh berhenti di titik berikutnya dan melapor lewat [JobEvent]; barisnya
            // langsung hilang dari layar (transfer dibuang), laporan kemajuan yang masih datang diabaikan.
            if (running.cancelled) return
            a.s = s.copy(current = running.copy(cancelled = true), transfers = s.transfers - key)
            return
        }
        val index = s.queue.indexOfFirst { it.key == key }
        if (index >= 0) {
            s = s.copy(queue = s.queue.filterIndexed { i, _ -> i != index }, sessionTotal = max(0, s.sessionTotal - 1))
        }
        s = s.copy(transfers = s.transfers - key)
        if (s.queue.isEmpty() && s.current == null) s = s.copy(paused = false, restored = 0)
        a.s = s
    }

    /** Padanan `holdDownload`; beda dari legacy: lagu yang sedang mengunduh berkas juga bisa ditahan (berhenti, `.part` tetap). */
    private fun hold(
        a: Acc,
        key: String,
    ): Boolean {
        val s = a.s
        val index = s.queue.indexOfFirst { it.key == key }
        val isCurrent = index < 0 && s.current?.key == key
        if (index < 0 && !isCurrent) return false
        if (isCurrent && (s.current?.cancelled == true || s.current?.held == true)) return false
        a.s =
            if (index >= 0) {
                s.copy(
                    queue = s.queue.mapIndexed { i, j -> if (i == index) j.copy(held = true) else j },
                    transfers = s.transfers.withHeld(key, true),
                )
            } else {
                s.copy(current = s.current?.copy(held = true), transfers = s.transfers.withHeld(key, true))
            }
        return true
    }

    // ---------------------------------------------------------------- perubahan sistem

    private fun system(
        a: Acc,
        e: QueueSystemEvent,
    ) {
        when (e) {
            is QueueSystemEvent.SettingsChanged -> {
                val s = a.s
                a.s =
                    s.copy(
                        settings = e.settings,
                        cellular = if (e.settings.wifiOnly) s.cellular else false,
                        unplugged = if (e.settings.chargingOnly) s.unplugged else false,
                    )
                maybeAutoStart(a)
            }
            is QueueSystemEvent.ConditionsRead -> {
                val s = a.s
                a.s =
                    s.copy(
                        cellular = if (s.settings.wifiOnly) e.cellular else s.cellular,
                        unplugged = if (s.settings.chargingOnly) e.unplugged else s.unplugged,
                    )
                maybeAutoStart(a)
            }
            is QueueSystemEvent.DownloadedKeysChanged -> a.s = a.s.copy(downloadedKeys = e.keys)
            is QueueSystemEvent.Restore -> restore(a, e.restored)
        }
    }

    /** Padanan pemulihan di `initDownloads`: daftar gagal dulu, lalu antrean; yang pulihan dijeda. */
    private fun restore(
        a: Acc,
        restored: RestoredDownloadQueue,
    ) {
        var s = a.s
        val failed = LinkedHashMap(s.failed)
        var transfers = s.transfers
        for (entry in restored.failed) {
            val key = downloadKeyOf(entry.track)
            if (key in s.downloadedKeys || key in failed) continue
            failed[key] = FailedEntry(DownloadJob(entry.track, key), s.sessionEpoch)
            val transfer = Transfer(key, TransferStatus.Error, title = entry.track.title, message = entry.message)
            transfers = transfers.withTransfer(transfer)
        }
        val queue = ArrayList(s.queue)
        var count = 0
        for (job in restored.jobs) {
            val key = job.key
            if (key in s.downloadedKeys || key in failed || key in transfers) continue
            queue += DownloadJob(job.track, key)
            transfers = transfers + (key to Transfer(key, TransferStatus.Queued, title = job.track.title))
            count += 1
        }
        s = s.copy(failed = failed, transfers = transfers, queue = queue, sessionTotal = s.sessionTotal + count)
        if (count > 0) s = s.copy(paused = true, restored = count)
        a.s = s
    }

    // ---------------------------------------------------------------- laporan pengunduh

    private fun job(
        a: Acc,
        e: JobEvent,
    ) {
        val s = a.s
        val job = s.current ?: return
        if (job.key != e.key) return // laporan basi dari lagu lain
        val title = job.track.title
        if (job.cancelled) {
            when (e) {
                // Baris sudah dihapus dari layar: laporan basi tidak boleh memunculkannya lagi.
                is JobEvent.Downloading, is JobEvent.Progress -> return
                // Berhenti karena dibatalkan (atau gagal sesudahnya): bukan galat, lagu dibuang.
                is JobEvent.Interrupted, is JobEvent.Failed -> {
                    finishCancelled(a, job)
                    return
                }
                // Sempat selesai sebelum berhenti: lagunya sudah jadi, simpan seperti biasa.
                is JobEvent.Succeeded -> Unit
            }
        }
        when (e) {
            is JobEvent.Downloading -> {
                val transfer = Transfer(e.key, TransferStatus.Downloading, title = title, forced = job.forced)
                a.s = s.copy(transfers = s.transfers.withTransfer(transfer))
            }
            is JobEvent.Progress -> {
                val percent = progressPercent(e.bytes, e.contentLength)
                val transfer =
                    Transfer(
                        key = e.key,
                        status = TransferStatus.Downloading,
                        percent = percent,
                        title = title,
                        bytes = e.bytes,
                        total = if (e.contentLength > 0L) e.contentLength else null,
                        forced = s.transfers[e.key]?.forced ?: false,
                    )
                a.s = s.copy(transfers = s.transfers + (e.key to transfer))
                notify(a, title, a.s.line(), percent, action = NotifyAction.Pause)
            }
            is JobEvent.Succeeded -> {
                a.s =
                    s.copy(
                        current = null,
                        transfers = s.transfers - e.key,
                        failed = s.failed - e.key,
                        downloadedKeys = s.downloadedKeys + e.key,
                        sessionDone = s.sessionDone + 1,
                    )
                a.fx += QueueEffect.SaveLyrics(job.track, e.key)
                advance(a)
            }
            is JobEvent.Failed -> {
                val message = e.message.ifBlank { DEFAULT_FAILURE_TEXT }
                val errorTransfer = Transfer(e.key, TransferStatus.Error, title = title, message = message)
                a.s =
                    s.copy(
                        current = null,
                        sessionFailed = s.sessionFailed + 1,
                        failed = s.failed + (e.key to FailedEntry(job, s.sessionEpoch)),
                        transfers = s.transfers.withTransfer(errorTransfer),
                    )
                advance(a)
            }
            is JobEvent.Interrupted -> {
                // `forced` tidak dibawa: lagu yang dipaksa tidak pernah berhenti, jadi tidak ada yang hilang.
                val queuedTransfer = Transfer(e.key, TransferStatus.Queued, title = title, held = job.held)
                a.s =
                    s.copy(
                        current = null,
                        queue = listOf(DownloadJob(job.track, job.key, held = job.held)) + s.queue,
                        transfers = s.transfers.withTransfer(queuedTransfer),
                    )
                advance(a)
            }
        }
    }

    /** Lagu berjalan yang dibatalkan sudah berhenti: buang dari antrean dan sesi, hapus sisa `.part`, lanjut ke berikutnya. */
    private fun finishCancelled(
        a: Acc,
        job: DownloadJob,
    ) {
        val s = a.s
        a.s =
            s.copy(
                current = null,
                transfers = s.transfers - job.key,
                failed = s.failed - job.key,
                sessionTotal = max(0, s.sessionTotal - 1),
            )
        a.fx += QueueEffect.DiscardPartial(job.key)
        advance(a)
    }

    // ---------------------------------------------------------------- pump

    /** Padanan `maybeAutoStart`. */
    private fun maybeAutoStart(a: Acc) {
        val s = a.s
        if (s.queue.any { !it.held } && s.current == null && !s.paused && s.unmetCondition == null) pump(a)
    }

    /** Padanan `pump()`: bila belum ada yang berjalan, pilih lagu berikutnya atau akhiri putaran. */
    private fun pump(a: Acc) {
        if (a.s.current != null) return
        advance(a)
    }

    /** Satu iterasi loop `pump`: mulai lagu berikutnya, atau keluar loop (blok `finally`). */
    private fun advance(a: Acc) {
        val s = a.s
        val wantsForced = s.queue.any { it.forced }
        // Lagu "unduh sekarang" jalan walau dijeda dan walau syarat belum terpenuhi; yang ditahan dilewati.
        val stop = !wantsForced && (s.paused || s.queue.none { !it.held } || s.unmetCondition != null)
        if (stop) {
            exitLoop(a)
            return
        }
        val index = if (wantsForced) s.queue.indexOfFirst { it.forced } else s.queue.indexOfFirst { !it.held }
        if (index < 0) {
            exitLoop(a)
            return
        }
        val job = s.queue[index]
        val resolving = Transfer(job.key, TransferStatus.Resolving, title = job.track.title, forced = job.forced)
        a.s =
            s.copy(
                queue = s.queue.filterIndexed { i, _ -> i != index },
                current = job,
                transfers = s.transfers.withTransfer(resolving),
            )
        notify(a, job.track.title, s.line(), force = true, action = NotifyAction.Pause)
        a.fx += QueueEffect.StartJob(job)
    }

    /** Blok `finally` legacy: dijeda / menunggu syarat = notifikasi; selain itu antrean dianggap selesai. */
    private fun exitLoop(a: Acc) {
        val s = a.s
        val waiting = s.queue.size
        val reason = s.unmetCondition
        when {
            waiting > 0 && s.paused ->
                notify(
                    a,
                    "Downloads paused",
                    "$waiting ${songsWord(waiting)} waiting. Open Downloads to resume.",
                    done = true,
                    force = true,
                    action = NotifyAction.Resume,
                )
            waiting > 0 && reason != null ->
                notify(
                    a,
                    "Waiting for ${reason.text}",
                    "$waiting ${songsWord(waiting)} waiting. Resumes automatically when ${resumeHintText(reason)}.",
                    force = true,
                    waiting = true,
                )
            else -> {
                // Antrean habis: jeda tidak boleh "menempel" ke unduhan berikutnya. Bila hanya tersisa lagu yang
                // ditahan satu per satu, legacy juga berakhir di sini (sesi ditutup, lagu tetap ditahan).
                a.s = s.copy(paused = false, restored = 0)
                finishSession(a)
            }
        }
    }

    private fun finishSession(a: Acc) {
        val s = a.s
        val text = finishSessionText(s.sessionDone, s.sessionFailed) ?: return
        notify(a, "Downloads finished", text, done = true, force = true)
        a.s = a.s.copy(sessionTotal = 0, sessionDone = 0, sessionFailed = 0, sessionEpoch = s.sessionEpoch + 1)
    }

    private fun notify(
        a: Acc,
        title: String,
        text: String,
        percent: Int? = null,
        done: Boolean = false,
        force: Boolean = false,
        waiting: Boolean = false,
        action: NotifyAction? = null,
    ) {
        val last = a.s.notifyAtMs
        if (!force && last != null && a.nowMs - last < NOTIFY_MIN_GAP_MS) return
        a.s = a.s.copy(notifyAtMs = a.nowMs)
        a.fx += QueueEffect.Notify(title, text, percent, done, force, waiting, action)
    }
}

private fun Map<String, Transfer>.withTransfer(transfer: Transfer): Map<String, Transfer> =
    this + (transfer.key to transfer)

private fun forceNow(job: DownloadJob): DownloadJob = job.copy(forced = true, held = false)

private fun QueueState.line(): String = sessionLine(sessionTotal, sessionDone, sessionFailed)

private fun Map<String, Transfer>.withHeld(
    key: String,
    held: Boolean,
): Map<String, Transfer> {
    val transfer = this[key] ?: return this
    return this + (key to transfer.copy(held = held))
}
