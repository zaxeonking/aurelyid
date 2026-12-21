package com.musicverse.shared.data.storage

import com.musicverse.shared.core.dispatch.AppDispatchers
import com.musicverse.shared.db.MusicVerseDb
import com.musicverse.shared.sync.SyncDirection
import com.musicverse.shared.sync.SyncLink
import com.musicverse.shared.sync.SyncLinkStore
import com.musicverse.shared.sync.SyncProvider
import kotlinx.coroutines.withContext

/** [SyncLinkStore] di atas tabel `remote_link` (RemoteLink.sq). Baris dengan provider/arah tak dikenal dilewati. */
class SqlSyncLinkStore(
    private val db: MusicVerseDb,
    private val dispatchers: AppDispatchers,
) : SyncLinkStore {
    private val q get() = db.remoteLinkQueries

    private fun row(
        localId: String,
        provider: String,
        remoteId: String,
        remoteName: String,
        direction: String,
        baseKeys: String,
        lastSyncedAt: Long,
    ): SyncLink? {
        val p = SyncProvider.fromKey(provider) ?: return null
        val d = SyncDirection.entries.firstOrNull { it.name == direction } ?: return null
        val keys = if (baseKeys.isEmpty()) emptySet() else baseKeys.split('\n').toSet()
        return SyncLink(localId, p, remoteId, remoteName, d, keys, lastSyncedAt)
    }

    /** SQLDelight membatasi tipe hasil `Query<T : Any>`; baris tak dikenal dibungkus supaya `T` tetap non-null. */
    private class Parsed(
        val link: SyncLink?,
    )

    private fun parsed(
        localId: String,
        provider: String,
        remoteId: String,
        remoteName: String,
        direction: String,
        baseKeys: String,
        lastSyncedAt: Long,
    ): Parsed = Parsed(row(localId, provider, remoteId, remoteName, direction, baseKeys, lastSyncedAt))

    override suspend fun links(): List<SyncLink> =
        withContext(dispatchers.io) { q.selectAllLinks(::parsed).executeAsList().mapNotNull { it.link } }

    override suspend fun link(
        localId: String,
        provider: SyncProvider,
    ): SyncLink? =
        withContext(dispatchers.io) { q.selectLink(localId, provider.key, ::parsed).executeAsOneOrNull()?.link }

    override suspend fun save(link: SyncLink) {
        withContext(dispatchers.io) {
            q.upsertLink(
                link.localId,
                link.provider.key,
                link.remoteId,
                link.remoteName,
                link.direction.name,
                link.baseKeys.joinToString("\n"),
                link.lastSyncedAt,
            )
        }
    }

    override suspend fun delete(
        localId: String,
        provider: SyncProvider,
    ) {
        withContext(dispatchers.io) { q.deleteLink(localId, provider.key) }
    }
}
