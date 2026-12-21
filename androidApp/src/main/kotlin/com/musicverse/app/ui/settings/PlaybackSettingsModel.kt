package com.musicverse.app.ui.settings

import com.musicverse.shared.data.storage.FeatureFlagKeys
import com.musicverse.shared.data.storage.KeyValueStore
import com.musicverse.shared.data.storage.StoredFlag
import com.musicverse.shared.data.stored.ENGINE_SETTINGS_KEY
import com.musicverse.shared.data.stored.RADIO_SETTINGS_KEY
import com.musicverse.shared.data.stored.SMART_SHUFFLE_KEY
import com.musicverse.shared.data.stored.engineSettingsWithAutoResume
import com.musicverse.shared.data.stored.radioAutoText
import com.musicverse.shared.data.stored.readAutoResume
import com.musicverse.shared.data.stored.readRadioAuto
import com.musicverse.shared.data.stored.readSmartShuffle
import com.musicverse.shared.data.stored.smartShuffleText
import com.musicverse.shared.domain.player.SKIP_SILENCE_KEY
import com.musicverse.shared.domain.player.readSkipSilence
import com.musicverse.shared.domain.player.skipSilenceText
import com.musicverse.shared.sponsorblock.SPONSORBLOCK_KEY
import com.musicverse.shared.sponsorblock.readSponsorBlock
import com.musicverse.shared.sponsorblock.sponsorBlockText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Nilai bawaan = bawaan legacy: putar-otomatis MENYALA, radio MENYALA, acak cerdas MENYALA. */
data class PlaybackPrefs(
    val autoResume: Boolean = true,
    val radioAuto: Boolean = true,
    val smartShuffle: Boolean = true,
    val skipSilence: Boolean = false,
    val sponsorBlock: Boolean = false,
    /** Indeks lirik diisi otomatis di latar belakang (Disukai, unduhan, playlist). Menyala secara bawaan. */
    val lyricIndexAuto: Boolean = true,
    /** Playlist "Baru kutemukan" bulan lalu dibuat otomatis tiap awal bulan. Menyala secara bawaan. */
    val discoveryAuto: Boolean = true,
)

/** Penerima nilai yang berlaku langsung di mesin pemutar (tanpa buka ulang aplikasi). */
class PlaybackSettingsSink(
    val autoResume: (Boolean) -> Unit,
    val radioAuto: (Boolean) -> Unit,
    val smartShuffle: (Boolean) -> Unit,
    val skipSilence: (Boolean) -> Unit = {},
    val sponsorBlock: (Boolean) -> Unit = {},
    val lyricIndexAuto: (Boolean) -> Unit = {},
    val discoveryAuto: (Boolean) -> Unit = {},
)

/**
 * Pengaturan > Pemutaran (legacy `PlaybackSettingsPage`): tiga saklar yang sudah dibaca mesin KMP. Kunci dan bentuk
 * JSON = legacy, jadi data hasil impor tetap terbaca. Setelah setiap tulis nilai DIBACA ULANG dari penyimpanan, lalu
 * nilai tersimpan itulah yang dikirim ke mesin: tulis gagal = saklar kembali dan mesin tidak berubah.
 *
 * Belum ada di sini (mesin KMP belum membacanya): "Normalisasi volume", "Mode langsung (eksperimen)". Penyedia lirik: `LyricProviderModel`.
 */
class PlaybackSettingsModel(
    private val scope: CoroutineScope,
    private val store: KeyValueStore,
    private val sink: PlaybackSettingsSink,
) {
    private val state = MutableStateFlow(PlaybackPrefs())
    val prefs: StateFlow<PlaybackPrefs> = state

    init {
        scope.launch { state.value = read() }
    }

    fun setAutoResume(enabled: Boolean) =
        change(sink.autoResume, { it.autoResume }) {
            store.set(ENGINE_SETTINGS_KEY, engineSettingsWithAutoResume(store.get(ENGINE_SETTINGS_KEY), enabled))
        }

    fun setRadioAuto(enabled: Boolean) =
        change(sink.radioAuto, { it.radioAuto }) { store.set(RADIO_SETTINGS_KEY, radioAutoText(enabled)) }

    fun setSmartShuffle(enabled: Boolean) =
        change(sink.smartShuffle, { it.smartShuffle }) { store.set(SMART_SHUFFLE_KEY, smartShuffleText(enabled)) }

    fun setSkipSilence(enabled: Boolean) =
        change(sink.skipSilence, { it.skipSilence }) { store.set(SKIP_SILENCE_KEY, skipSilenceText(enabled)) }

    fun setSponsorBlock(enabled: Boolean) =
        change(sink.sponsorBlock, { it.sponsorBlock }) { store.set(SPONSORBLOCK_KEY, sponsorBlockText(enabled)) }

    fun setLyricIndexAuto(enabled: Boolean) =
        change(sink.lyricIndexAuto, { it.lyricIndexAuto }) { StoredFlag(store, FeatureFlagKeys.LYRIC_INDEX_AUTO, true).set(enabled) }

    fun setDiscoveryAuto(enabled: Boolean) =
        change(sink.discoveryAuto, { it.discoveryAuto }) { StoredFlag(store, FeatureFlagKeys.DISCOVERY_AUTO, true).set(enabled) }

    private fun change(
        apply: (Boolean) -> Unit,
        pick: (PlaybackPrefs) -> Boolean,
        write: suspend () -> Any?,
    ) {
        scope.launch {
            write()
            val fresh = read()
            state.value = fresh
            apply(pick(fresh))
        }
    }

    private suspend fun read(): PlaybackPrefs =
        PlaybackPrefs(
            autoResume = readAutoResume(store.get(ENGINE_SETTINGS_KEY)),
            radioAuto = readRadioAuto(store.get(RADIO_SETTINGS_KEY)),
            smartShuffle = readSmartShuffle(store.get(SMART_SHUFFLE_KEY)),
            skipSilence = readSkipSilence(store.get(SKIP_SILENCE_KEY)),
            sponsorBlock = readSponsorBlock(store.get(SPONSORBLOCK_KEY)),
            lyricIndexAuto = StoredFlag(store, FeatureFlagKeys.LYRIC_INDEX_AUTO, true).get(),
            discoveryAuto = StoredFlag(store, FeatureFlagKeys.DISCOVERY_AUTO, true).get(),
        )
}
