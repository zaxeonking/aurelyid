package com.musicverse.shared.share

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Tautan siap dibagikan. */
data class SharedLink(
    val code: String,
    val webUrl: String,
    val appLink: String,
    val mode: ShareMode,
)

/**
 * SATU pintu untuk tombol "Bagikan tautan" (logika dua mode, bukan dua tombol): sudah login = database login, belum
 * login = database tanpa akun. Pembaca tautan memilih database dari awalan kode ([ShareMode.fromCode]), jadi tautan
 * lama tetap terbuka walau pembuatnya login/keluar kemudian.
 *
 * Tautan mode akun terikat ke akun: pembuatnya bisa memperbarui/mencabutnya dari perangkat mana pun yang login ke akun yang
 * sama (tanpa token kelola per perangkat; server memeriksa pemilik lewat indeks milik akun). Perangkat baru menemukan
 * tautan lama lewat [pullOwned], jadi membuka sheet Bagikan di playlist yang sama memakai tautan yang ada, bukan membuat
 * baru. [account] null = semua pembagian memakai database tanpa akun. [anonymous] null (URL/kunci belum
 * diisi) = bagikan mengembalikan [MvError.Unsupported].
 */
class ShareService(
    private val anonymous: ShareBackend?,
    private val account: ShareBackend?,
    private val isLoggedIn: () -> Boolean,
    private val receipts: ShareReceiptStore,
    private val nowMs: () -> Long,
) {
    /** Mode yang dipakai tombol bagikan saat ini. */
    fun activeMode(): ShareMode = if (isLoggedIn() && account != null) ShareMode.Account else ShareMode.Anonymous

    private fun backendFor(mode: ShareMode): ShareBackend? = if (mode == ShareMode.Account) account else anonymous

    /** [playlistId] dicatat supaya tautan ini bisa diperbarui lagi dari playlist yang sama ([recordFor]). */
    suspend fun share(
        playlist: SharedPlaylist,
        playlistId: String = "",
    ): AppResult<SharedLink> {
        val mode = activeMode()
        val backend = backendFor(mode) ?: return Outcome.Err(MvError.Unsupported)
        if (mode == ShareMode.Account && playlistId.isNotEmpty()) {
            // Satu playlist = satu tautan akun: bila akun ini sudah punya (dibuat di perangkat lain), pakai itu.
            val existing = recordForOrPull(playlistId)
            if (existing != null && ShareMode.fromCode(existing.code) == ShareMode.Account) {
                when (val updated = update(existing.code, playlist)) {
                    is Outcome.Ok -> return Outcome.Ok(linkOf(existing.code))
                    is Outcome.Err ->
                        // Mati / bukan milik akun ini: lanjut membuat baru. Galat lain (mis. jaringan): berhenti, jangan buat kembar.
                        if (ShareErrors.codeOf(updated.error) !in setOf(ShareErrors.FORBIDDEN, ShareErrors.NOT_FOUND)) return updated
                }
            }
        }
        return when (val result = backend.create(playlist, playlistId)) {
            is Outcome.Err -> result
            is Outcome.Ok -> {
                val receipt = result.value
                receipts.put(ShareRecord(receipt.code, receipt.manageToken, playlist.title, nowMs(), playlistId))
                Outcome.Ok(SharedLink(receipt.code, shareWebUrl(receipt.code), shareAppLink(receipt.code), mode))
            }
        }
    }

    /** Membuka tautan dari mode mana pun: database dipilih dari awalan kode. */
    suspend fun open(code: String): AppResult<SharedPlaylist> {
        val mode = ShareMode.fromCode(code)?.takeIf { isValidShareCode(code) } ?: return Outcome.Err(MvError.BadResponse(ShareErrors.INVALID))
        val backend = backendFor(mode) ?: return Outcome.Err(MvError.Unsupported)
        return backend.fetch(code)
    }

    /** Tautan terbaru dari playlist lokal ini, atau null (belum pernah dibagikan, atau dicatat sebelum id disimpan). */
    suspend fun recordFor(playlistId: String): ShareRecord? =
        if (playlistId.isEmpty()) null else receipts.all().firstOrNull { it.playlistId == playlistId }

    private val pullLock = Mutex()
    private var ownedPulled = false

    /** Dipanggil saat status login berubah (masuk, keluar, ganti akun): daftar tautan akun harus ditarik ulang. */
    fun onAccountChanged() {
        ownedPulled = false
    }

    /**
     * Tarik daftar tautan milik akun yang sedang login dari server ke catatan perangkat (sekali per sesi login; gagal =
     * dicoba lagi pada pemanggilan berikutnya). Inilah yang membuat HP baru mengenali tautan yang dibuat di HP lama.
     * Mengembalikan true bila daftar sudah ada di perangkat (baru ditarik atau sudah pernah), false bila tidak login /
     * tidak ada database akun / jaringan gagal.
     */
    suspend fun pullOwned(): Boolean {
        val backend = account ?: return false
        if (!isLoggedIn()) return false
        return pullLock.withLock {
            if (ownedPulled) return@withLock true
            when (val result = backend.listOwned()) {
                is Outcome.Err -> false
                is Outcome.Ok -> {
                    receipts.mergeOwned(result.value, prune = result.value.size < OWNED_LIST_LIMIT)
                    ownedPulled = true
                    true
                }
            }
        }
    }

    /** Seperti [recordFor], tetapi bila belum ada di perangkat ini, tanya akun (lihat [pullOwned]) sebelum menyerah. */
    suspend fun recordForOrPull(playlistId: String): ShareRecord? {
        recordFor(playlistId)?.let { return it }
        if (playlistId.isEmpty() || !pullOwned()) return null
        return recordFor(playlistId)
    }

    /** Tautan siap pakai dari kode yang tercatat di perangkat ini (tanpa jaringan). */
    fun linkOf(code: String): SharedLink =
        SharedLink(code, shareWebUrl(code), shareAppLink(code), ShareMode.fromCode(code) ?: ShareMode.Anonymous)

    /**
     * Tautan tanpa akun: hanya yang dibuat di perangkat ini (punya token). Tautan akun: catatan di perangkat ini, atau
     * sedang login (pemilik sebenarnya diperiksa server; bukan pemilik = ditolak saat dipanggil).
     */
    suspend fun canManage(code: String): Boolean = receipts.find(code) != null || (isAccountCode(code) && isLoggedIn())

    private fun isAccountCode(code: String): Boolean = ShareMode.fromCode(code) == ShareMode.Account

    /** Token kelola: dari catatan perangkat; tautan akun tanpa catatan (perangkat lain) tetap boleh asal login. Null = ditolak. */
    private suspend fun manageTokenFor(code: String): Pair<ShareRecord?, String>? {
        val record = receipts.find(code)
        if (record != null) return record to record.manageToken
        return if (isAccountCode(code) && isLoggedIn()) null to ACCOUNT_TOKEN else null
    }

    suspend fun update(
        code: String,
        playlist: SharedPlaylist,
    ): AppResult<Unit> {
        val (record, token) = manageTokenFor(code) ?: return Outcome.Err(MvError.BadResponse(ShareErrors.FORBIDDEN))
        val backend = ShareMode.fromCode(code)?.let { backendFor(it) } ?: return Outcome.Err(MvError.Unsupported)
        val result = backend.update(code, token, playlist)
        // Tautan sudah mati / bukan milik token ini: catatannya tidak berguna lagi (sama dengan revoke).
        if (result is Outcome.Err && ShareErrors.codeOf(result.error) in setOf(ShareErrors.FORBIDDEN, ShareErrors.NOT_FOUND)) {
            receipts.remove(code)
        } else if (result is Outcome.Ok && record != null && (record.title != playlist.title || record.pulled)) {
            // Berhasil diperbarui dari perangkat ini = sudah "dipakai" di sini, jadi penyinkron otomatis boleh mengurusnya.
            receipts.put(record.copy(title = playlist.title, pulled = false))
        }
        return result
    }

    /**
     * Playlist lokal dihapus = data bagikannya di database ikut dihapus (tanpa tombol; pengguna tidak perlu mematikan
     * tautan sendiri). Upaya terbaik: gagal (mis. offline) berarti catatan tetap ada dan dicoba lagi lewat [sweepOrphans].
     * Tautan lagu tunggal (`song:`) bukan playlist, jadi tidak ikut.
     */
    suspend fun removeForPlaylists(playlistIds: Collection<String>) {
        val wanted = playlistIds.filter { it.isNotEmpty() && !it.startsWith(SONG_KEY_PREFIX) }.toSet()
        if (wanted.isEmpty()) return
        for (record in receipts.all().filter { it.playlistId in wanted }) revoke(record.code)
    }

    /**
     * Sapu tautan yatim: playlist asalnya sudah tidak ada di perangkat (dihapus saat offline, atau pustaka dipulihkan)
     * maka datanya di database dihapus. [existingPlaylistIds] kosong = tidak berbuat apa-apa (jaga-jaga pustaka belum
     * terbaca; jangan sampai menghapus semua tautan karena daftar kosong sesaat). Catatan [ShareRecord.pulled] dilewati:
     * playlistnya mungkin belum sampai di perangkat ini lewat sinkron akun.
     */
    suspend fun sweepOrphans(existingPlaylistIds: Set<String>) {
        if (existingPlaylistIds.isEmpty()) return
        val orphans =
            receipts.all().filter {
                !it.pulled &&
                    it.playlistId.isNotEmpty() && !it.playlistId.startsWith(SONG_KEY_PREFIX) && it.playlistId !in existingPlaylistIds
            }
        for (record in orphans) revoke(record.code)
    }

    /** Cabut tautan. Catatan lokal dihapus bila server menjawab berhasil atau tautannya sudah tidak ada/bukan milik token ini. */
    suspend fun revoke(code: String): AppResult<Unit> {
        val (_, token) = manageTokenFor(code) ?: return Outcome.Err(MvError.BadResponse(ShareErrors.FORBIDDEN))
        val backend = ShareMode.fromCode(code)?.let { backendFor(it) } ?: return Outcome.Err(MvError.Unsupported)
        val result = backend.revoke(code, token)
        val gone = result is Outcome.Ok || (result is Outcome.Err && ShareErrors.codeOf(result.error) in setOf(ShareErrors.FORBIDDEN, ShareErrors.NOT_FOUND))
        if (gone) receipts.remove(code)
        return result
    }
}

private const val SONG_KEY_PREFIX = "song:"

/** Pengganti token untuk tautan akun: server memeriksa pemilik lewat login, token tidak dipakai. */
const val ACCOUNT_TOKEN: String = "account"
