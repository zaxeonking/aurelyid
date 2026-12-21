package com.musicverse.shared.data.storage

import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.data.stored.LyricSettingKeys
import com.musicverse.shared.data.stored.encodeLyricPins
import com.musicverse.shared.data.stored.encodeLyricProviderPrefs
import com.musicverse.shared.data.stored.parseLyricOffset
import com.musicverse.shared.data.stored.parseLyricPins
import com.musicverse.shared.data.stored.parseLyricProviderPrefs
import com.musicverse.shared.data.stored.withLyricPin
import com.musicverse.shared.domain.lyrics.LyricOffset
import com.musicverse.shared.domain.lyrics.LyricProviderPrefs
import com.musicverse.shared.domain.lyrics.LyricSettings
import com.musicverse.shared.domain.lyrics.LyricSettingsChange
import com.musicverse.shared.domain.lyrics.LyricSourceId
import com.musicverse.shared.domain.lyrics.lyricPinKey
import com.musicverse.shared.domain.track.Track
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onSubscription
import kotlinx.serialization.json.JsonPrimitive

/**
 * Pengaturan lirik di atas [KeyValueStore] dengan kunci dan format legacy (`musicverse:lyricProviders`,
 * `mv:lyricSource:v1`, `musicverse:lyricsOffset:<judul|artis>`): data hasil impor langsung terbaca dan cadangan tetap
 * kompatibel. Perubahan diumumkan lewat [changes] (preferensi/pin) dan [offsetFlow].
 */
class KvLyricSettings(
    private val store: KeyValueStore,
    private val clock: Clock,
) : LyricSettings {
    private val events = MutableSharedFlow<LyricSettingsChange>(extraBufferCapacity = 16)
    private val offsetEvents = MutableSharedFlow<String>(extraBufferCapacity = 64)

    override val changes: Flow<LyricSettingsChange> = events.asSharedFlow()

    override suspend fun providerPrefs(): LyricProviderPrefs =
        // Data yang belum menyimpan `bestMatch` (pemasangan baru / versi lama) memakai mode baru "cari di semua sumber dulu".
        parseLyricProviderPrefs(store.get(LyricSettingKeys.PROVIDERS), bestMatchDefault = true)

    /** `saveProviderPrefs`: pendengar diberi tahu walau tulis gagal (legacy mengabaikan hasil tulis). */
    suspend fun savePrefs(prefs: LyricProviderPrefs): AppResult<Unit> {
        val result = store.set(LyricSettingKeys.PROVIDERS, encodeLyricProviderPrefs(prefs))
        events.emit(LyricSettingsChange.Prefs)
        return result
    }

    override suspend fun sourcePin(track: Track): LyricSourceId? =
        parseLyricPins(store.get(LyricSettingKeys.PINS))[lyricPinKey(track.title, track.artistText)]?.source

    /** `setLyricSourcePin`: [source] `null` = kembali otomatis. */
    suspend fun setSourcePin(
        track: Track,
        source: LyricSourceId?,
    ): AppResult<Unit> {
        val pins = parseLyricPins(store.get(LyricSettingKeys.PINS))
        val next = withLyricPin(pins, lyricPinKey(track.title, track.artistText), source, clock.nowMs())
        val result = store.set(LyricSettingKeys.PINS, encodeLyricPins(next))
        events.emit(LyricSettingsChange.Pins)
        return result
    }

    /** Kunci penyelarasan per lagu (`trackKey` legacy): judul + artis huruf kecil, sama dengan kunci pilihan sumber. */
    fun offsetKey(track: Track): String = lyricPinKey(track.title, track.artistText)

    /** `getLyricOffset`: 0 untuk kunci kosong atau data rusak. */
    suspend fun offset(trackKey: String?): Double {
        // DIAGNOSA lirik telat: offset tersimpan diabaikan (tak ada UI untuk melihat/meresetnya). Hapus baris ini untuk mengaktifkan lagi.
        if (IGNORE_STORED_OFFSET) return 0.0
        val key = LyricOffset.storageKey(trackKey) ?: return 0.0
        return parseLyricOffset(store.get(key))
    }

    /** `setLyricOffset`: dibulatkan 0,1 dan dibatasi +-30 dtk; 0 menghapus kuncinya. */
    suspend fun setOffset(
        trackKey: String?,
        value: Double,
    ): AppResult<Unit>? {
        val key = LyricOffset.storageKey(trackKey) ?: return null
        val next = LyricOffset.clamp(value)
        val result = if (next == 0.0) store.remove(key) else store.set(key, JsonPrimitive(next).toString())
        offsetEvents.emit(key)
        return result
    }

    /** Penyelarasan lagu ini: nilai sekarang, lalu setiap kali berubah (panel, strip mini, tombol +/- sama). */
    fun offsetFlow(trackKey: String?): Flow<Double> {
        if (IGNORE_STORED_OFFSET) return flowOf(0.0)
        val key = LyricOffset.storageKey(trackKey) ?: return flowOf(0.0)
        // `onSubscription` memberi nilai awal SETELAH berlangganan, jadi perubahan di sela-sela tidak terlewat.
        return offsetEvents.onSubscription { emit(key) }.filter { it == key }.map { offset(trackKey) }
    }
}

private const val IGNORE_STORED_OFFSET = true
