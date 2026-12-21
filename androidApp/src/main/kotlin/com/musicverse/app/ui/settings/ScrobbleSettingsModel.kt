package com.musicverse.app.ui.settings

import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.data.remote.ApiHttp
import com.musicverse.shared.scrobble.LastFmClient
import com.musicverse.shared.scrobble.ListenBrainzClient
import com.musicverse.shared.scrobble.ScrobbleConfig
import com.musicverse.shared.scrobble.ScrobbleConfigStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Hasil aksi terakhir untuk ditampilkan sebagai teks di bagian Scrobbling. */
enum class ScrobbleMessage {
    LastFmConnected,
    LastFmFailed,
    ListenBrainzConnected,
    ListenBrainzInvalid,
    NeedKeys,
}

data class ScrobbleUi(
    val config: ScrobbleConfig = ScrobbleConfig(),
    val busy: Boolean = false,
    val message: ScrobbleMessage? = null,
)

/**
 * Pengaturan > Pemutaran > Scrobbling (Last.fm + ListenBrainz). Setiap perubahan disimpan lalu dikirim ke
 * [onChanged] (layanan scrobble membaca konfigurasi terbaru dari sana). Kata sandi Last.fm hanya dipakai sekali
 * untuk menukar sesi dan TIDAK disimpan.
 */
class ScrobbleSettingsModel(
    private val scope: CoroutineScope,
    private val store: ScrobbleConfigStore,
    private val http: ApiHttp,
    private val onChanged: (ScrobbleConfig) -> Unit,
) {
    private val state = MutableStateFlow(ScrobbleUi())
    val ui: StateFlow<ScrobbleUi> = state

    /** Buang pesan yang sudah ditampilkan (popup ditutup). */
    fun dismissMessage() {
        state.value = state.value.copy(message = null)
    }

    init {
        scope.launch {
            val loaded = store.load()
            state.value = state.value.copy(config = loaded)
            onChanged(loaded)
        }
    }

    fun setLastFmEnabled(on: Boolean) = edit { it.copy(lastFmEnabled = on) }

    fun setLastFmNowPlaying(on: Boolean) = edit { it.copy(lastFmNowPlaying = on) }

    fun setListenBrainzEnabled(on: Boolean) = edit { it.copy(listenBrainzEnabled = on) }

    fun setListenBrainzNowPlaying(on: Boolean) = edit { it.copy(listenBrainzNowPlaying = on) }

    fun loginLastFm(
        apiKey: String,
        apiSecret: String,
        username: String,
        password: String,
    ) {
        if (apiKey.isBlank() || apiSecret.isBlank() || username.isBlank() || password.isEmpty()) {
            state.value = state.value.copy(message = ScrobbleMessage.NeedKeys)
            return
        }
        scope.launch {
            state.value = state.value.copy(busy = true, message = null)
            val result = LastFmClient(http, apiKey.trim(), apiSecret.trim(), null).login(username.trim(), password)
            when (result) {
                is Outcome.Ok ->
                    commit(
                        state.value.config.copy(
                            lastFmEnabled = true,
                            lastFmApiKey = apiKey.trim(),
                            lastFmApiSecret = apiSecret.trim(),
                            lastFmUsername = result.value.username,
                            lastFmSessionKey = result.value.sessionKey,
                        ),
                        ScrobbleMessage.LastFmConnected,
                    )
                is Outcome.Err -> state.value = state.value.copy(busy = false, message = ScrobbleMessage.LastFmFailed)
            }
        }
    }

    fun logoutLastFm() = edit { it.copy(lastFmEnabled = false, lastFmUsername = "", lastFmSessionKey = "") }

    fun connectListenBrainz(
        token: String,
        baseUrl: String,
    ) {
        val clean = token.trim()
        if (clean.isEmpty()) {
            state.value = state.value.copy(message = ScrobbleMessage.ListenBrainzInvalid)
            return
        }
        scope.launch {
            state.value = state.value.copy(busy = true, message = null)
            val base = baseUrl.trim().ifBlank { ListenBrainzClient.LISTENBRAINZ_BASE }
            when (val result = ListenBrainzClient(http, clean, base).validateToken()) {
                is Outcome.Ok ->
                    commit(
                        state.value.config.copy(
                            listenBrainzEnabled = true,
                            listenBrainzToken = clean,
                            listenBrainzUsername = result.value,
                            listenBrainzBaseUrl = base,
                        ),
                        ScrobbleMessage.ListenBrainzConnected,
                    )
                is Outcome.Err -> state.value = state.value.copy(busy = false, message = ScrobbleMessage.ListenBrainzInvalid)
            }
        }
    }

    fun disconnectListenBrainz() = edit { it.copy(listenBrainzEnabled = false, listenBrainzToken = "", listenBrainzUsername = "") }

    private fun edit(change: (ScrobbleConfig) -> ScrobbleConfig) {
        scope.launch { commit(change(state.value.config), null) }
    }

    private suspend fun commit(
        config: ScrobbleConfig,
        message: ScrobbleMessage?,
    ) {
        store.save(config)
        state.value = ScrobbleUi(config = config, busy = false, message = message)
        onChanged(config)
    }
}
