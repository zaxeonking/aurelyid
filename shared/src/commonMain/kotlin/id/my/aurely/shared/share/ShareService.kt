package id.my.aurely.shared.share

import id.my.aurely.shared.core.error.MvError
import id.my.aurely.shared.core.result.AppResult
import id.my.aurely.shared.core.result.Outcome
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class SharedLink(
    val code: String,
    val webUrl: String,
    val appLink: String,
    val mode: ShareMode,
)

class ShareService(
    private val anonymous: ShareBackend?,
    private val account: ShareBackend?,
    private val isLoggedIn: () -> Boolean,
    private val receipts: ShareReceiptStore,
    private val nowMs: () -> Long,
) {
    fun activeMode(): ShareMode = if (isLoggedIn() && account != null) ShareMode.Account else ShareMode.Anonymous

    private fun backendFor(mode: ShareMode): ShareBackend? = if (mode == ShareMode.Account) account else anonymous

    suspend fun share(
        playlist: SharedPlaylist,
        playlistId: String = "",
    ): AppResult<SharedLink> {
        val mode = activeMode()
        val backend = backendFor(mode) ?: return Outcome.Err(MvError.Unsupported)
        if (mode == ShareMode.Account && playlistId.isNotEmpty()) {
            val existing = recordForOrPull(playlistId)
            if (existing != null && ShareMode.fromCode(existing.code) == ShareMode.Account) {
                when (val updated = update(existing.code, playlist)) {
                    is Outcome.Ok -> return Outcome.Ok(linkOf(existing.code))
                    is Outcome.Err ->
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

    suspend fun open(code: String): AppResult<SharedPlaylist> {
        val mode = ShareMode.fromCode(code)?.takeIf { isValidShareCode(code) } ?: return Outcome.Err(MvError.BadResponse(ShareErrors.INVALID))
        val backend = backendFor(mode) ?: return Outcome.Err(MvError.Unsupported)
        return backend.fetch(code)
    }

    suspend fun recordFor(playlistId: String): ShareRecord? =
        if (playlistId.isEmpty()) null else receipts.all().firstOrNull { it.playlistId == playlistId }

    private val pullLock = Mutex()
    private var ownedPulled = false

    fun onAccountChanged() {
        ownedPulled = false
    }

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

    suspend fun recordForOrPull(playlistId: String): ShareRecord? {
        recordFor(playlistId)?.let { return it }
        if (playlistId.isEmpty() || !pullOwned()) return null
        return recordFor(playlistId)
    }

    fun linkOf(code: String): SharedLink =
        SharedLink(code, shareWebUrl(code), shareAppLink(code), ShareMode.fromCode(code) ?: ShareMode.Anonymous)

    suspend fun canManage(code: String): Boolean = receipts.find(code) != null || (isAccountCode(code) && isLoggedIn())

    private fun isAccountCode(code: String): Boolean = ShareMode.fromCode(code) == ShareMode.Account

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
        if (result is Outcome.Err && ShareErrors.codeOf(result.error) in setOf(ShareErrors.FORBIDDEN, ShareErrors.NOT_FOUND)) {
            receipts.remove(code)
        } else if (result is Outcome.Ok && record != null && (record.title != playlist.title || record.pulled)) {
            receipts.put(record.copy(title = playlist.title, pulled = false))
        }
        return result
    }

    suspend fun removeForPlaylists(playlistIds: Collection<String>) {
        val wanted = playlistIds.filter { it.isNotEmpty() && !it.startsWith(SONG_KEY_PREFIX) }.toSet()
        if (wanted.isEmpty()) return
        for (record in receipts.all().filter { it.playlistId in wanted }) revoke(record.code)
    }

    suspend fun sweepOrphans(existingPlaylistIds: Set<String>) {
        if (existingPlaylistIds.isEmpty()) return
        val orphans =
            receipts.all().filter {
                !it.pulled &&
                    it.playlistId.isNotEmpty() && !it.playlistId.startsWith(SONG_KEY_PREFIX) && it.playlistId !in existingPlaylistIds
            }
        for (record in orphans) revoke(record.code)
    }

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

const val ACCOUNT_TOKEN: String = "account"
