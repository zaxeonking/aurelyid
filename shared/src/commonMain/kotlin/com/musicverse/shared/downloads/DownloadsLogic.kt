package com.musicverse.shared.downloads

import com.musicverse.shared.domain.download.Download
import com.musicverse.shared.domain.download.HeldReason
import com.musicverse.shared.domain.download.LocalMediaState
import com.musicverse.shared.domain.download.LocalScanStatus
import com.musicverse.shared.domain.download.Transfer
import com.musicverse.shared.domain.download.TransferStatus
import com.musicverse.shared.domain.download.downloadKeyOf
import com.musicverse.shared.domain.playlist.UserPlaylist
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.playlist.trackIdentity
import com.musicverse.shared.search.PODCAST_TRACK_PREFIX
import com.musicverse.shared.search.isSameSong
import com.musicverse.shared.search.songRef

/*
 * Fase 24.1 — logika murni layar Unduhan (legacy `components/library/DownloadsSection.tsx` + `LocalFolder.tsx`).
 *
 * Pola sama dengan fase 21-23: keputusan tampilan = fungsi murni tanpa Compose/Android, teks Indonesia ada di
 * `androidApp` (res/values/strings.xml). Di sini hanya STRUKTUR (jenis label, hitungan, kelompok) supaya bisa dites
 * dan dipakai ulang di iOS/desktop.
 */

/** Id kelompok "Lagu satuan" (legacy `'__single'`): lagu terunduh yang tidak ada di playlist mana pun. */
const val SINGLES_GROUP_ID: String = "__single"

/** Id kelompok “Episode satuan”: episode podcast terunduh (`ytpod:`) yang tidak ada di playlist/podcast mana pun. */
const val PODCAST_SINGLES_GROUP_ID: String = "__podcast_single"

/** Baris folder Lokal yang tampil sekaligus; daftar bisa ribuan, jadi dibuka bertahap (legacy `PAGE`). */
const val LOCAL_PAGE_SIZE: Int = 100

// ------------------------------------------------------------------------------------------------ pengelompokan

/** Satu kelompok unduhan = satu playlist beserta lagunya yang SUDAH terunduh. Playlist tanpa unduhan tidak jadi kelompok. */
data class DownloadGroup(
    val id: String,
    val name: String,
    val rows: List<Download>,
)

data class DownloadGroups(
    val groups: List<DownloadGroup>,
    val singles: List<Download>,
)

/**
 * Padanan `useMemo` pengelompokan di `DownloadsSection`: tiap playlist memuat lagunya yang sudah terunduh (urutan
 * playlist, tanpa kembar dalam satu playlist); lagu terunduh yang tidak ada di playlist mana pun = [DownloadGroups.singles].
 *
 * Kunci cocok = [downloadKeyOf] (sama dengan `trackKey` legacy). Bila indeks unduhan punya kunci ganda (data impor),
 * entri TERAKHIR yang dipakai untuk kelompok playlist (legacy `new Map(...)`), sedangkan [DownloadGroups.singles] tetap
 * memuat semua entri (legacy `items.filter`).
 */
fun groupDownloads(
    items: List<Download>,
    playlists: List<UserPlaylist>,
): DownloadGroups {
    val byKey = LinkedHashMap<String, Download>()
    for (item in items) byKey[item.key] = item
    val inPlaylist = HashSet<String>()
    val built = ArrayList<DownloadGroup>()
    for (playlist in playlists) {
        val seen = HashSet<String>()
        val rows = ArrayList<Download>()
        for (track in playlist.tracks) {
            val key = downloadKeyOf(track)
            val item = byKey[key] ?: continue
            if (!seen.add(key)) continue
            inPlaylist.add(key)
            rows.add(item)
        }
        if (rows.isNotEmpty()) built.add(DownloadGroup(playlist.id, playlist.name, rows))
    }
    return DownloadGroups(built, items.filter { it.key !in inPlaylist })
}

/**
 * Daftar terunduh dibagi dua bagian di layar Unduhan: [playlists] (playlist biasa + lagu satuan) dan [podcasts]
 * (playlist yang ditandai podcast + episode satuan). Kelompok tidak berubah isinya, hanya ditempatkan.
 */
data class DownloadSections(
    val playlists: DownloadGroups,
    val podcasts: DownloadGroups,
)

/** Episode podcast hasil cari (`ytpod:<videoId>`), dikenali dari id lagunya. */
fun Download.isPodcastEpisode(episodeIdentities: Set<String> = emptySet()): Boolean =
    track.id.value.startsWith(PODCAST_TRACK_PREFIX) || (episodeIdentities.isNotEmpty() && trackIdentity(track) in episodeIdentities)

/**
 * Membagi [groups] menurut [podcastIds] (id playlist yang ditandai podcast, `mv:podcastPlaylists:v1`). Lagu satuan
 * (tidak ada di playlist mana pun) masuk Podcast bila berupa episode `ytpod:`, selain itu tetap di Playlist.
 * Urutan di dalam tiap bagian = urutan [groups].
 */
fun splitDownloadGroups(
    groups: DownloadGroups,
    podcastIds: Set<String>,
    /** Identitas episode yang diketahui: episode terunduh (id sudah bukan `ytpod:`) tetap masuk Podcast. */
    episodeIdentities: Set<String> = emptySet(),
): DownloadSections {
    val (podGroups, plainGroups) = groups.groups.partition { it.id in podcastIds }
    val (podSingles, plainSingles) = groups.singles.partition { it.isPodcastEpisode(episodeIdentities) }
    return DownloadSections(
        playlists = DownloadGroups(plainGroups, plainSingles),
        podcasts = DownloadGroups(podGroups, podSingles),
    )
}

/** Ringkasan di bawah judul halaman. [count] 0 = teks kosong ("Lagu yang disimpan untuk diputar offline"). */
data class DownloadsSummary(
    val count: Int,
    val bytes: Long,
)

fun downloadsSummaryOf(items: List<Download>): DownloadsSummary = DownloadsSummary(items.size, items.sumOf { it.bytes })

// ------------------------------------------------------------------------------------------------ hapus kelompok

/**
 * Isi konfirmasi hapus satu kelompok (`renderRemoveConfirm`). [count] = jumlah BARIS (bukan kunci unik, seperti
 * legacy "Hapus {rows.length} lagu"). [sharedWithOthers] = kunci yang juga ada di kelompok lain: berkas dipakai
 * bersama, jadi lagu itu ikut hilang dari sana. [isSingles] menyembunyikan kalimat "Playlist ... tetap ada".
 */
data class RemoveConfirm(
    val groupId: String,
    val name: String,
    val count: Int,
    val bytes: Long,
    val sharedWithOthers: Int,
    val keys: Set<String>,
    /** Kelompok dari bagian Podcast (teks konfirmasi berkata "podcast/episode", bukan "playlist/lagu"). */
    val podcast: Boolean = false,
) {
    val isSingles: Boolean get() = groupId == SINGLES_GROUP_ID || groupId == PODCAST_SINGLES_GROUP_ID
}

fun removeConfirmFor(
    groupId: String,
    name: String,
    rows: List<Download>,
    groups: List<DownloadGroup>,
    podcast: Boolean = false,
): RemoveConfirm {
    val keys = LinkedHashSet<String>()
    for (row in rows) keys.add(row.key)
    val shared = HashSet<String>()
    for (other in groups) {
        if (other.id == groupId) continue
        for (row in other.rows) if (row.key in keys) shared.add(row.key)
    }
    return RemoveConfirm(groupId, name, rows.size, rows.sumOf { it.bytes }, shared.size, keys, podcast)
}

// ------------------------------------------------------------------------------------------------ antrean

/**
 * Teks status satu lagu di antrean (`transferLabel`). [heldBy] = syarat Wi-Fi/cas yang sedang menahan antrean
 * (`QueueState.unmetCondition`), null bila tak ada.
 *
 * Urutan cabang = legacy: ditahan satu per satu menang atas semuanya; lalu per status. "Dijeda" memakai
 * `paused && !forced` (lagu "unduh sekarang" tetap jalan walau antrean dijeda).
 */
sealed interface TransferLabel {
    /** Ditahan pengguna dan masih mengantre. */
    data object Held : TransferLabel

    /** Ditahan pengguna, tetapi persiapannya sudah jalan. */
    data object HeldPreparing : TransferLabel

    /** Antrean dijeda. */
    data object Paused : TransferLabel

    /** Menunggu syarat ([what] = "Wi-Fi", "cas", atau "Wi-Fi dan cas"). */
    data class WaitingFor(
        val what: String,
    ) : TransferLabel

    data object WaitingQueue : TransferLabel

    data object PreparingThenPaused : TransferLabel

    /** [message] null = tanpa keterangan (pesan kosong juga dianggap tidak ada, seperti truthiness JS). */
    data class Preparing(
        val message: String?,
    ) : TransferLabel

    data class Downloading(
        val percent: Int,
        val pausedAfterThis: Boolean,
    ) : TransferLabel

    data class DownloadingBytes(
        val bytes: Long,
        val pausedAfterThis: Boolean,
    ) : TransferLabel

    data class DownloadingPlain(
        val pausedAfterThis: Boolean,
    ) : TransferLabel

    /** [message] null = pakai teks bawaan "Unduhan gagal". String kosong tetap kosong (`??` JS, bukan `||`). */
    data class Failed(
        val message: String?,
    ) : TransferLabel
}

fun transferLabelOf(
    transfer: Transfer,
    paused: Boolean,
    heldBy: HeldReason?,
): TransferLabel {
    // Lagu yang sedang mengunduh lalu ditahan: tampil "Ditahan" sampai pengunduhnya benar-benar berhenti.
    if (transfer.held && (transfer.status == TransferStatus.Queued || transfer.status == TransferStatus.Downloading)) return TransferLabel.Held
    if (transfer.held && transfer.status == TransferStatus.Resolving) return TransferLabel.HeldPreparing
    val pausedAfterThis = paused && !transfer.forced
    return when (transfer.status) {
        TransferStatus.Queued ->
            when {
                paused -> TransferLabel.Paused
                heldBy != null -> TransferLabel.WaitingFor(heldBy.text)
                else -> TransferLabel.WaitingQueue
            }
        TransferStatus.Resolving ->
            when {
                pausedAfterThis -> TransferLabel.PreparingThenPaused
                else -> TransferLabel.Preparing(transfer.message?.takeIf { it.isNotEmpty() })
            }
        TransferStatus.Downloading ->
            when {
                transfer.percent != null -> TransferLabel.Downloading(transfer.percent, pausedAfterThis)
                transfer.bytes != null && transfer.bytes != 0L -> TransferLabel.DownloadingBytes(transfer.bytes, pausedAfterThis)
                else -> TransferLabel.DownloadingPlain(pausedAfterThis)
            }
        TransferStatus.Error -> TransferLabel.Failed(transfer.message)
    }
}

/** Ikon kiri satu baris antrean. Pada [Resume], [Paused], [NoWifi], [NoCharge], [Working] ikon itu juga tombol tahan/lanjut. */
enum class TransferLeading { Error, Resume, Paused, NoWifi, NoCharge, Working, Spinner }

fun transferLeadingOf(
    transfer: Transfer,
    paused: Boolean,
    heldBy: HeldReason?,
): TransferLeading =
    when {
        transfer.status == TransferStatus.Error -> TransferLeading.Error
        transfer.status == TransferStatus.Queued ||
            transfer.status == TransferStatus.Resolving ||
            transfer.status == TransferStatus.Downloading ->
            when {
                transfer.held -> TransferLeading.Resume
                transfer.status == TransferStatus.Queued && paused -> TransferLeading.Paused
                transfer.status == TransferStatus.Queued && heldBy != null ->
                    if (heldBy == HeldReason.Charging) TransferLeading.NoCharge else TransferLeading.NoWifi
                else -> TransferLeading.Working
            }
        else -> TransferLeading.Spinner
    }

/** Tombol/penunjuk yang dimiliki satu baris antrean (legacy: progres hanya saat aktif; "Cari manual" + "Coba lagi" hanya saat gagal). */
data class TransferAffordances(
    val showProgress: Boolean,
    val determinate: Boolean,
    val canToggleHold: Boolean,
    val showManualSearch: Boolean,
    val showRetry: Boolean,
    /** Menunggu atau sedang berjalan = batalkan; gagal = buang dari daftar. */
    val showClose: Boolean,
)

fun transferAffordancesOf(transfer: Transfer): TransferAffordances {
    val active = transfer.status == TransferStatus.Downloading || transfer.status == TransferStatus.Resolving
    val failed = transfer.status == TransferStatus.Error
    return TransferAffordances(
        showProgress = active,
        determinate = transfer.percent != null,
        canToggleHold = transfer.status != TransferStatus.Error,
        showManualSearch = failed,
        showRetry = failed,
        showClose = true,
    )
}

/** Baris tombol di atas antrean. [visible] = ada yang menunggu atau gagal (`waiting > 0 || failed > 0`). */
data class TransferToolbar(
    val waiting: Int,
    val failed: Int,
    val working: Boolean,
) {
    val visible: Boolean get() = waiting > 0 || failed > 0
    val showPauseResume: Boolean get() = waiting > 0
    val showRetryAll: Boolean get() = failed > 0
}

fun transferToolbarOf(transfers: Collection<Transfer>): TransferToolbar =
    TransferToolbar(
        waiting = transfers.count { it.status == TransferStatus.Queued && !it.held },
        failed = transfers.count { it.status == TransferStatus.Error },
        working = transfers.any { it.status == TransferStatus.Resolving || it.status == TransferStatus.Downloading },
    )

/** Keterangan kecil di samping tombol toolbar. */
sealed interface ToolbarNote {
    data class Restored(
        val count: Int,
    ) : ToolbarNote

    data object PausedAfterCurrent : ToolbarNote

    data object Paused : ToolbarNote

    data class WaitingFor(
        val what: String,
    ) : ToolbarNote

    data object None : ToolbarNote
}

fun toolbarNoteOf(
    paused: Boolean,
    restored: Int,
    working: Boolean,
    heldBy: HeldReason?,
): ToolbarNote =
    when {
        paused && restored > 0 -> ToolbarNote.Restored(restored)
        paused && working -> ToolbarNote.PausedAfterCurrent
        paused -> ToolbarNote.Paused
        heldBy != null -> ToolbarNote.WaitingFor(heldBy.text)
        else -> ToolbarNote.None
    }

/**
 * Kunci yang BARU muncul sejak daftar sebelumnya ([known]); null = daftar pertama kali dibaca, jadi tidak ada yang
 * "baru" (legacy `knownKeys.current === null`). Sampul baris itu membal sekali sebagai tanda berhasil.
 */
fun freshKeysOf(
    known: Set<String>?,
    now: Set<String>,
): Set<String> = if (known == null) emptySet() else now - known

// ------------------------------------------------------------------------------------------------ baris aktif

/**
 * Apakah baris unduhan [rowTrack] (kunci [rowKey]) adalah lagu yang sedang diputar: kunci sama dengan lagu aktif
 * (juga bila diputar dari playlist lain), atau lagu yang sama menurut `isSameSong`. Padanan ekspresi
 * `currentKey === item.key || isSameSong(...)` di `DownloadsSection`/`LocalFolder`.
 */
fun isCurrentRow(
    rowTrack: Track,
    rowKey: String,
    current: Track?,
): Boolean {
    if (current == null) return false
    if (downloadKeyOf(current) == rowKey) return true
    return isSameSong(rowTrack.songRef(), current.songRef())
}

// ------------------------------------------------------------------------------------------------ folder Lokal

/** Ringkasan di bawah judul folder "Lokal" (`summary` di `LocalFolder`). */
sealed interface LocalSummary {
    data class Tracks(
        val count: Int,
        val bytes: Long,
        val updating: Boolean,
    ) : LocalSummary

    data object NeedsPermission : LocalSummary

    data object Unsupported : LocalSummary

    data object Failed : LocalSummary

    data object Scanning : LocalSummary

    /** Ready + kosong (atau belum ada status lain): keterangan bawaan "Audio di HP, di luar unduhan MusicVerse". */
    data object Default : LocalSummary
}

fun localSummaryOf(state: LocalMediaState): LocalSummary {
    val scanning = state.status == LocalScanStatus.Scanning || state.status == LocalScanStatus.Idle
    return when {
        state.tracks.isNotEmpty() ->
            LocalSummary.Tracks(state.tracks.size, state.tracks.sumOf { it.bytes }, updating = state.status == LocalScanStatus.Scanning)
        state.status == LocalScanStatus.Denied -> LocalSummary.NeedsPermission
        state.status == LocalScanStatus.Unsupported -> LocalSummary.Unsupported
        state.status == LocalScanStatus.Error -> LocalSummary.Failed
        scanning -> LocalSummary.Scanning
        else -> LocalSummary.Default
    }
}

/** Isi tubuh folder Lokal saat dibuka (urutan cabang `LocalFolder`; beberapa bisa tampil bersamaan, mis. galat + daftar lama). */
data class LocalBody(
    val permission: Boolean,
    val unsupported: Boolean,
    val failed: Boolean,
    val scanningEmpty: Boolean,
    val readyEmpty: Boolean,
    val list: Boolean,
)

fun localBodyOf(state: LocalMediaState): LocalBody {
    val scanning = state.status == LocalScanStatus.Scanning || state.status == LocalScanStatus.Idle
    val empty = state.tracks.isEmpty()
    return LocalBody(
        permission = state.status == LocalScanStatus.Denied,
        unsupported = state.status == LocalScanStatus.Unsupported,
        failed = state.status == LocalScanStatus.Error,
        scanningEmpty = scanning && empty,
        readyEmpty = state.status == LocalScanStatus.Ready && empty,
        list = !empty,
    )
}

/** Tombol "Tampilkan N lagu lagi (M tersisa)": null bila semua sudah tampil. */
data class LocalMore(
    val next: Int,
    val remaining: Int,
)

fun localMoreOf(
    total: Int,
    shown: Int,
): LocalMore? = if (shown < total) LocalMore(minOf(LOCAL_PAGE_SIZE, total - shown), total - shown) else null

/** Tombol pindai ulang nonaktif saat izin ditolak atau platform tak mendukung. */
fun localRescanEnabled(status: LocalScanStatus): Boolean = status != LocalScanStatus.Denied && status != LocalScanStatus.Unsupported
