package com.musicverse.app.ui.image

import com.musicverse.app.MusicVerseApp
import com.musicverse.app.firebase.AvatarCloudDownload
import com.musicverse.app.firebase.AvatarMetaResult
import com.musicverse.app.firebase.pushLocal
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Penanda "tawaran upgrade Guest sudah dijawab" per akun. Awalan `mv2:` = tidak ikut cadangan. */
private fun answeredKey(userId: String) = "mv2:guest-upgrade:$userId"

private const val PHOTO_CHECK_TIMEOUT_MS = 8_000L

/**
 * Guest yang lalu masuk dengan Google: memindahkan nama dan foto ke akun HANYA atas pilihan pengguna.
 * Data Guest sendiri (nama dan foto lokal) tidak diubah atau dihapus, jadi kembali utuh sesudah logout.
 */
class GuestUpgrade(
    private val app: MusicVerseApp,
    private val scope: CoroutineScope,
) {
    /** true setelah tombol "Sambungkan ke Google": tanya lagi walau akun ini pernah menjawab. */
    private var askRequested = false

    fun askAgain() {
        askRequested = true
    }

    /** Nama Guest bila akun [userId] perlu ditawari, selain itu null. */
    suspend fun pendingName(userId: String): String? {
        if (!askRequested && app.keyValueStore.get(answeredKey(userId)) != null) return null
        app.guestProfileStore.load()
        return app.guestProfileStore.name.value
    }

    suspend fun markAnswered(userId: String) {
        askRequested = false
        app.keyValueStore.set(answeredKey(userId), "1")
    }

    suspend fun hasGuestPhoto(): Boolean = app.profileAvatarStore.localCopy(GUEST_AVATAR_ID) != null

    /** Apakah akun sudah punya foto kustom? null = tidak bisa dipastikan (mis. offline). */
    suspend fun accountHasPhoto(userId: String): Boolean? {
        if (app.profileAvatarStore.localCopy(userId) != null) return true
        val cloud = app.profileAvatarCloud
        if (!cloud.configured) return false
        return withTimeoutOrNull(PHOTO_CHECK_TIMEOUT_MS) {
            when (val meta = cloud.readMeta()) {
                is AvatarMetaResult.Found -> meta.meta.has
                AvatarMetaResult.Failed -> null
                AvatarMetaResult.Absent ->
                    when (cloud.download()) {
                        is AvatarCloudDownload.Ok -> true
                        AvatarCloudDownload.None -> false
                        else -> null
                    }
            }
        }
    }

    /**
     * Salin foto Guest ke akun lalu unggah. Gagal unggah = penanda tertunda tetap ada dan dicoba lagi oleh
     * rekonsiliasi foto yang sudah ada. Berjalan di scope aplikasi supaya tidak terpotong saat dialog ditutup.
     */
    fun adoptPhoto(userId: String) {
        scope.launch {
            try {
                val store = app.profileAvatarStore
                val (bytes, mime) = store.localCopy(GUEST_AVATAR_ID) ?: return@launch
                if (store.importBytes(bytes, mime, userId) !is AvatarImportResult.Ok) return@launch
                store.markChanged(userId)
                store.markPendingCloud(userId, ProfileAvatarStore.PENDING_PUT)
                if (app.profileAvatarCloud.configured) app.profileAvatarCloud.pushLocal(store, userId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                app.logger.warn("Guest photo upgrade failed")
            }
        }
    }
}
