package com.musicverse.app.ui.settings

import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.data.storage.KeyValueStore
import com.musicverse.shared.sync.AccountSessionStore
import com.musicverse.shared.sync.ProviderSyncStatus
import com.musicverse.shared.sync.SyncCoordinator
import com.musicverse.shared.sync.SyncLinkStore
import com.musicverse.shared.sync.SyncPrefs
import com.musicverse.shared.sync.SyncPrefsStore
import com.musicverse.shared.sync.SyncProvider
import com.musicverse.shared.sync.SkippedTrack
import com.musicverse.shared.sync.SyncRunSummary
import com.musicverse.shared.sync.SyncStatusStore
import com.musicverse.shared.sync.WebLogin
import com.musicverse.shared.sync.remote.SpotifyProfileSource
import com.musicverse.shared.sync.remote.SpotifyWebSession
import com.musicverse.shared.sync.remote.PkceCrypto
import com.musicverse.shared.sync.remote.SPOTIFY_CLIENT_ID_KEY
import com.musicverse.shared.sync.remote.SpotifyAuthRequest
import com.musicverse.shared.sync.remote.SpotifyPkce
import com.musicverse.shared.sync.remote.SpotifyPkceTokenSource
import com.musicverse.shared.sync.remote.AppleMusicAuth
import com.musicverse.shared.sync.remote.YoutubeMusicAuth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private fun profileNameKey(p: SyncProvider) = if (p == SyncProvider.Spotify) "spotify.profile.name" else "${p.key}.profile.name"

private fun profileAvatarKey(p: SyncProvider) = if (p == SyncProvider.Spotify) "spotify.profile.avatar" else "${p.key}.profile.avatar"

/** Satu baris layanan di layar Akun & sinkron. */
data class AccountRow(
    val provider: SyncProvider,
    val signedIn: Boolean,
    /** Sesi pernah ditolak saat sinkron: tampilkan "Masuk lagi". */
    val needsLogin: Boolean,
    /** Sesi Spotify dari jalur web (tanpa Client ID): tombol "Masuk lagi" membuka jalur yang sama. */
    val web: Boolean = false,
    /** Nama dan foto akun (Spotify, dari profil web player); null bila belum terbaca. Bukan rahasia. */
    val name: String? = null,
    val avatarUrl: String? = null,
)

/** Pesan satu kali di layar; teksnya = string resource (domain hanya membawa kode). */
sealed interface AccountMessage {
    data class SignedIn(val provider: SyncProvider) : AccountMessage

    data class SignedOut(val provider: SyncProvider) : AccountMessage

    data class LoginFailed(val provider: SyncProvider) : AccountMessage

    data object BadClientId : AccountMessage

    data object ClientIdSaved : AccountMessage

    data object NothingLinked : AccountMessage

    data class Synced(val addedToLocal: Int, val addedToRemote: Int, val skipped: List<SkippedTrack> = emptyList()) : AccountMessage

    data class SyncNeedsLogin(val providers: List<SyncProvider>) : AccountMessage

    data object SyncNetwork : AccountMessage

    data object SyncFailed : AccountMessage
}

data class AccountSyncUi(
    val rows: List<AccountRow> = emptyList(),
    val prefs: SyncPrefs = SyncPrefs(),
    val spotifyClientId: String = "",
    val linkCount: Int = 0,
    val lastRunAtMs: Long? = null,
    val syncing: Boolean = false,
    val message: AccountMessage? = null,
    /** false sampai pembacaan pertama selesai: layar menampilkan loading, bukan status "belum masuk" palsu. */
    val loaded: Boolean = false,
)

/**
 * Pengaturan > Akun & sinkron (login Spotify / YouTube Music, sinkron sekarang, sinkron periodik). Hidup di scope
 * aplikasi seperti model pengaturan lain. TIDAK pernah menyimpan atau menampilkan cookie/token: hanya "masuk atau
 * belum". Login diselesaikan layar WebView lewat [completeSpotifyLogin] / [completeYoutubeLogin].
 */
class AccountSyncModel(
    private val scope: CoroutineScope,
    private val sessions: AccountSessionStore,
    private val settings: KeyValueStore,
    private val prefsStore: SyncPrefsStore,
    private val status: SyncStatusStore,
    private val links: SyncLinkStore,
    private val coordinator: SyncCoordinator,
    private val spotifyTokens: SpotifyPkceTokenSource,
    private val pkce: PkceCrypto,
    private val applySchedule: (SyncPrefs) -> Unit,
    private val nowMs: () -> Long,
    /** Pembaca nama/foto akun Spotify (API partner). Null = tanpa profil. */
    private val profileSource: SpotifyProfileSource? = null,
    /** Pembaca nama/foto akun YouTube Music (`account/account_menu`). Null = tanpa profil. */
    private val ytmProfileSource: SpotifyProfileSource? = null,
    /** Pembaca nama/foto akun Apple Music (endpoint sosial tidak resmi, upaya terbaik). Null = tanpa profil. */
    private val appleProfileSource: SpotifyProfileSource? = null,
) {
    private val state = MutableStateFlow(AccountSyncUi())
    private var profileJob: kotlinx.coroutines.Job? = null
    val ui: StateFlow<AccountSyncUi> = state

    init {
        refresh()
    }

    /** Baca ulang semua dari penyimpanan (dipanggil saat layar dibuka dan setelah tiap perubahan). */
    fun refresh() {
        scope.launch {
            val rows = loadRows()
            val prefs = prefsStore.read()
            val clientId = settings.get(SPOTIFY_CLIENT_ID_KEY).orEmpty()
            val linkCount = links.links().size
            val lastRun = status.lastRunAtMs()
            state.update {
                it.copy(rows = rows, prefs = prefs, spotifyClientId = clientId, linkCount = linkCount, lastRunAtMs = lastRun, loaded = true)
            }
            refreshProfile(rows)
        }
    }

    /**
     * Baca nama + foto akun Spotify di latar (jaringan) dan simpan (nama/foto bukan rahasia) supaya langsung tampil
     * pada pembukaan berikutnya. Gagal = diam: baris tetap tampil "Connected" tanpa nama.
     */
    private fun refreshProfile(rows: List<AccountRow> = state.value.rows) {
        if (profileJob?.isActive == true) return
        fun active(p: SyncProvider) = rows.any { it.provider == p && it.signedIn && !it.needsLogin }
        val targets =
            listOfNotNull(
                profileSource?.takeIf { active(SyncProvider.Spotify) }?.let { SyncProvider.Spotify to it },
                ytmProfileSource?.takeIf { active(SyncProvider.YoutubeMusic) }?.let { SyncProvider.YoutubeMusic to it },
                appleProfileSource?.takeIf { active(SyncProvider.AppleMusic) }?.let { SyncProvider.AppleMusic to it },
            )
        if (targets.isEmpty()) return
        profileJob =
            scope.launch {
                var changed = false
                for ((p, source) in targets) {
                    val info = source.profile() ?: continue
                    settings.set(profileNameKey(p), info.name)
                    settings.set(profileAvatarKey(p), info.avatarUrl.orEmpty())
                    changed = true
                }
                if (changed) state.update { it.copy(rows = loadRows()) }
            }
    }

    private suspend fun clearProfile(p: SyncProvider) {
        settings.remove(profileNameKey(p))
        settings.remove(profileAvatarKey(p))
    }

    private suspend fun loadRows(): List<AccountRow> =
        SyncProvider.entries.map { p ->
            val cookie = sessions.cookie(p)
            val webSession = p == SyncProvider.Spotify && cookie != null && SpotifyWebSession.isWebSession(cookie)
            // Token web yang habis disegarkan diam-diam saat sinkron (WebView tersembunyi), jadi habis ≠ "Masuk lagi".
            // "Masuk lagi" muncul hanya bila sinkron menemukan sesinya mati (status.needsLogin).
            val signedIn =
                when (p) {
                    SyncProvider.YoutubeMusic -> cookie != null && YoutubeMusicAuth.isLoggedIn(cookie)
                    SyncProvider.Spotify -> cookie != null
                    SyncProvider.AppleMusic -> AppleMusicAuth.isLoggedIn(cookie)
                }
            val named = signedIn
            AccountRow(
                p,
                signedIn,
                needsLogin = status.needsLogin(p),
                web = webSession,
                name = if (named) settings.get(profileNameKey(p))?.takeIf { it.isNotBlank() } else null,
                avatarUrl = if (named) settings.get(profileAvatarKey(p))?.takeIf { it.isNotBlank() } else null,
            )
        }

    fun consumeMessage() = state.update { it.copy(message = null) }

    // --- Spotify ---

    /** Simpan Client ID. Salah bentuk = [AccountMessage.BadClientId] dan tidak tersimpan. */
    fun saveClientId(raw: String) {
        val id = raw.trim().lowercase()
        scope.launch {
            if (!SpotifyPkce.isValidClientId(id)) {
                state.update { it.copy(message = AccountMessage.BadClientId) }
                return@launch
            }
            settings.set(SPOTIFY_CLIENT_ID_KEY, id)
            state.update { it.copy(spotifyClientId = id, message = AccountMessage.ClientIdSaved) }
        }
    }

    /** Percobaan login baru, atau null bila Client ID belum valid (pesan diset). Verifier hanya hidup di memori layar. */
    fun beginSpotifyLogin(): SpotifyAuthRequest? {
        val id = state.value.spotifyClientId
        if (!SpotifyPkce.isValidClientId(id)) {
            state.update { it.copy(message = AccountMessage.BadClientId) }
            return null
        }
        return SpotifyPkce.begin(id, pkce)
    }

    fun completeSpotifyLogin(
        code: String,
        verifier: String,
    ) {
        scope.launch {
            when (spotifyTokens.exchange(code, verifier)) {
                is Outcome.Ok -> {
                    status.clearNeedsLogin(SyncProvider.Spotify)
                    state.update { it.copy(rows = loadRows(), message = AccountMessage.SignedIn(SyncProvider.Spotify)) }
                }
                is Outcome.Err -> state.update { it.copy(message = AccountMessage.LoginFailed(SyncProvider.Spotify)) }
            }
        }
    }

    /**
     * Selesaikan login Spotify jalur web: [payload] = isi respons `/api/token` yang ditangkap layar login. Isi yang
     * bukan token layak simpan (anonim, rusak, kedaluwarsa) = [AccountMessage.LoginFailed], tidak disimpan.
     */
    fun completeSpotifyWebLogin(payload: String) {
        scope.launch {
            val token = SpotifyWebSession.parseTokenPayload(payload, nowMs())
            if (token == null) {
                state.update { it.copy(message = AccountMessage.LoginFailed(SyncProvider.Spotify)) }
                return@launch
            }
            SpotifyWebSession.save(sessions, token)
            status.clearNeedsLogin(SyncProvider.Spotify)
            clearProfile(SyncProvider.Spotify)
            val rows = loadRows()
            state.update { it.copy(rows = rows, message = AccountMessage.SignedIn(SyncProvider.Spotify)) }
            refreshProfile(rows)
        }
    }

    // --- YouTube Music ---

    /** [cookie] = header `Cookie` dari WebView. Tanpa SAPISID dianggap gagal (tidak disimpan). */
    fun completeYoutubeLogin(cookie: String) {
        scope.launch {
            if (!YoutubeMusicAuth.isLoggedIn(cookie)) {
                state.update { it.copy(message = AccountMessage.LoginFailed(SyncProvider.YoutubeMusic)) }
                return@launch
            }
            sessions.save(SyncProvider.YoutubeMusic, cookie)
            status.clearNeedsLogin(SyncProvider.YoutubeMusic)
            clearProfile(SyncProvider.YoutubeMusic)
            val rows = loadRows()
            state.update { it.copy(rows = rows, message = AccountMessage.SignedIn(SyncProvider.YoutubeMusic)) }
            refreshProfile(rows)
        }
    }

    // --- Apple Music ---

    /**
     * [cookie] = header `Cookie` music.apple.com dari WebView. Hanya `media-user-token` yang disimpan (terenkripsi);
     * tanpa itu dianggap gagal. Nama/foto akun tidak ada (Apple tidak memberinya lewat jalur ini).
     */
    fun completeAppleLogin(cookie: String) {
        scope.launch {
            val session = AppleMusicAuth.sessionOf(cookie)
            if (session == null) {
                state.update { it.copy(message = AccountMessage.LoginFailed(SyncProvider.AppleMusic)) }
                return@launch
            }
            sessions.save(SyncProvider.AppleMusic, session)
            status.clearNeedsLogin(SyncProvider.AppleMusic)
            clearProfile(SyncProvider.AppleMusic)
            state.update { it.copy(rows = loadRows(), message = AccountMessage.SignedIn(SyncProvider.AppleMusic)) }
        }
    }

    fun loginFailed(provider: SyncProvider) = state.update { it.copy(message = AccountMessage.LoginFailed(provider)) }

    fun signOut(provider: SyncProvider) {
        scope.launch {
            sessions.clear(provider)
            status.clearNeedsLogin(provider)
            // Jalur web meninggalkan sesi login di WebView; keluar berarti hapus juga.
            if (provider == SyncProvider.Spotify) WebLogin.Spotify.wipeWebViewCookies()
            clearProfile(provider)
            state.update { it.copy(rows = loadRows(), message = AccountMessage.SignedOut(provider)) }
        }
    }

    // --- Sinkron ---

    fun syncNow() {
        if (state.value.syncing) return
        state.update { it.copy(syncing = true, message = null) }
        scope.launch {
            val summary = coordinator.syncAll()
            status.record(summary)
            state.update {
                it.copy(
                    syncing = false,
                    rows = loadRows(),
                    lastRunAtMs = summary.finishedAtMs,
                    message = summary.toMessage(),
                )
            }
        }
    }

    private fun SyncRunSummary.toMessage(): AccountMessage {
        val needs = needsLogin
        return when {
            results.all { it.status == ProviderSyncStatus.NothingToDo } -> AccountMessage.NothingLinked
            needs.isNotEmpty() -> AccountMessage.SyncNeedsLogin(needs)
            results.any { it.status == ProviderSyncStatus.NetworkError } -> AccountMessage.SyncNetwork
            results.any { it.status == ProviderSyncStatus.Failed } -> AccountMessage.SyncFailed
            else -> AccountMessage.Synced(addedToLocal, addedToRemote, skipped)
        }
    }

    // --- Periodik ---

    fun setPeriodic(on: Boolean) = changePrefs { it.copy(periodic = on) }

    fun setIntervalHours(hours: Int) = changePrefs { it.copy(intervalHours = hours) }

    fun setWifiOnly(on: Boolean) = changePrefs { it.copy(wifiOnly = on) }

    private fun changePrefs(edit: (SyncPrefs) -> SyncPrefs) {
        scope.launch {
            val next = edit(prefsStore.read()).normalized()
            prefsStore.write(next)
            val saved = prefsStore.read() // tampilkan yang benar-benar tersimpan
            applySchedule(saved)
            state.update { it.copy(prefs = saved) }
        }
    }
}
