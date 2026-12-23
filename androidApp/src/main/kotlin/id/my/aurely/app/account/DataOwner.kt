package id.my.aurely.app.account

import android.content.Context
import android.content.Intent
import android.widget.Toast
import id.my.aurely.app.AurelyApp
import id.my.aurely.app.R
import id.my.aurely.shared.account.sync.AccountCloudSyncEngine
import id.my.aurely.shared.data.storage.isBackupKey
import kotlinx.coroutines.runBlocking

private const val PREFS = "mv_data_owner"
private const val KEY_OWNER = "owner"
private const val KEY_WIPE_FOR = "wipe_for"
private const val SNAPSHOT_PREFIX = "mv:account-sync:snapshot:v1:"

/**
 * Data di HP milik siapa. owner "" = tamu (digabung ke akun yang login), null = belum tercatat
 * (pasang lama). Logout atau login akun lain: tandai, mulai ulang app, lalu hapus sebelum apa pun dimuat.
 */
class DataOwner(private val app: AurelyApp) {
    private val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun allows(uid: String): Boolean = prefs.getString(KEY_WIPE_FOR, null) == null && prefs.getString(KEY_OWNER, "").let { it.isNullOrEmpty() || it == uid }

    /** true = data milik akun lain; pemanggil harus [restartForWipe] dan tidak boleh menyinkronkan. */
    suspend fun claim(uid: String): Boolean {
        val owner = prefs.getString(KEY_OWNER, null)
        val other =
            if (owner == null) {
                val seen = app.keyValueStore.keys(SNAPSHOT_PREFIX).map { it.removePrefix(SNAPSHOT_PREFIX) }
                seen.isNotEmpty() && uid !in seen
            } else {
                owner.isNotEmpty() && owner != uid
            }
        if (other) {
            prefs.edit().putString(KEY_WIPE_FOR, uid).commit()
        } else {
            prefs.edit().putString(KEY_OWNER, uid).apply()
        }
        return other
    }

    /** Logout: hapus data akun di HP, sesudahnya milik tamu. Server dan cadangan tidak disentuh. */
    fun markLogoutWipe() {
        prefs.edit().putString(KEY_WIPE_FOR, "").commit()
    }

    /** Akun dihapus: data yang tertinggal dianggap data tamu. */
    fun release() {
        prefs.edit().putString(KEY_OWNER, "").apply()
    }

    fun restartForWipe() {
        val component = app.packageManager.getLaunchIntentForPackage(app.packageName)?.component ?: return
        app.startActivity(Intent.makeRestartActivityTask(component))
        android.os.Process.killProcess(android.os.Process.myPid())
    }

    /** Dipanggil paling awal di onCreate, sebelum store mana pun membaca data. */
    fun wipeIfPending() {
        val next = prefs.getString(KEY_WIPE_FOR, null) ?: return
        runBlocking { wipe() }
        prefs.edit().putString(KEY_OWNER, next).remove(KEY_WIPE_FOR).commit()
        val message = if (next.isEmpty()) R.string.logout_cleared else R.string.account_switch_replacing
        Toast.makeText(app, message, Toast.LENGTH_LONG).show()
    }

    private suspend fun wipe() {
        val db = app.database
        db.transaction {
            db.libraryQueries.deleteAllTracks()
            db.libraryQueries.deleteAllPlaylists()
            db.userPlaylistQueries.deleteAllTracks()
            db.userPlaylistQueries.deleteAllPlaylists()
            db.historyQueries.deleteAllRecent()
            db.historyQueries.deleteAllLog()
            db.sessionQueries.deleteSession()
            db.sessionQueries.deleteQueue()
            db.sessionQueries.deletePosition()
        }
        // Pengaturan tampilan dan suara milik HP, jadi dipertahankan.
        val keep = AccountCloudSyncEngine.ALLOWED_SETTINGS.toSet() + DEVICE_KEYS
        for (key in app.keyValueStore.keys()) {
            val personal = PERSONAL_PREFIXES.any { key.startsWith(it) } || (isBackupKey(key) && key !in keep && !key.startsWith("mv:tour:"))
            if (personal) app.keyValueStore.remove(key)
        }
        val names = java.io.File(app.applicationInfo.dataDir, "shared_prefs").list().orEmpty().map { it.removeSuffix(".xml") }
        for (name in names.filter { it == "mv_friends" || it.startsWith("mv_mirror_") || it == "mv_login_sync" }) {
            app.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit()
        }
    }

    private companion object {
        val DEVICE_KEYS = setOf("aurely:boost:v1", "aurely:miniPlayerMode", "aurely:lyricProviders", "mv2:sponsorblock:v1", "mv2:skip-silence:v1")

        // Catatan sinkron wajib ikut hilang, kalau tidak data kosong dibaca sebagai "dihapus pengguna".
        val PERSONAL_PREFIXES =
            listOf(
                "mv:account-sync:", "mv2:account-marks-base:", "mv2:shareReceipts:", "mv2:scrobble:",
                "mv2:guest-profile", "mv2:podcastEpisodes:", "mv2:together:name:", "mv2:together:face:", "mv2:together:pchatBlocked:",
            )
    }
}
