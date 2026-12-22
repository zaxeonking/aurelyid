package id.my.aurely.shared.data.storage

import id.my.aurely.shared.core.result.AppResult
import id.my.aurely.shared.core.time.Clock
import id.my.aurely.shared.data.stored.LyricSettingKeys
import id.my.aurely.shared.data.stored.encodeLyricPins
import id.my.aurely.shared.data.stored.encodeLyricProviderPrefs
import id.my.aurely.shared.data.stored.parseLyricOffset
import id.my.aurely.shared.data.stored.parseLyricPins
import id.my.aurely.shared.data.stored.parseLyricProviderPrefs
import id.my.aurely.shared.data.stored.withLyricPin
import id.my.aurely.shared.domain.lyrics.LyricOffset
import id.my.aurely.shared.domain.lyrics.LyricProviderPrefs
import id.my.aurely.shared.domain.lyrics.LyricSettings
import id.my.aurely.shared.domain.lyrics.LyricSettingsChange
import id.my.aurely.shared.domain.lyrics.LyricSourceId
import id.my.aurely.shared.domain.lyrics.lyricPinKey
import id.my.aurely.shared.domain.track.Track
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onSubscription
import kotlinx.serialization.json.JsonPrimitive

class KvLyricSettings(
    private val store: KeyValueStore,
    private val clock: Clock,
) : LyricSettings {
    private val events = MutableSharedFlow<LyricSettingsChange>(extraBufferCapacity = 16)
    private val offsetEvents = MutableSharedFlow<String>(extraBufferCapacity = 64)

    override val changes: Flow<LyricSettingsChange> = events.asSharedFlow()

    override suspend fun providerPrefs(): LyricProviderPrefs =
        parseLyricProviderPrefs(store.get(LyricSettingKeys.PROVIDERS), bestMatchDefault = true)

    suspend fun savePrefs(prefs: LyricProviderPrefs): AppResult<Unit> {
        val result = store.set(LyricSettingKeys.PROVIDERS, encodeLyricProviderPrefs(prefs))
        events.emit(LyricSettingsChange.Prefs)
        return result
    }

    override suspend fun sourcePin(track: Track): LyricSourceId? =
        parseLyricPins(store.get(LyricSettingKeys.PINS))[lyricPinKey(track.title, track.artistText)]?.source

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

    fun offsetKey(track: Track): String = lyricPinKey(track.title, track.artistText)

    suspend fun offset(trackKey: String?): Double {
        if (IGNORE_STORED_OFFSET) return 0.0
        val key = LyricOffset.storageKey(trackKey) ?: return 0.0
        return parseLyricOffset(store.get(key))
    }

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

    fun offsetFlow(trackKey: String?): Flow<Double> {
        if (IGNORE_STORED_OFFSET) return flowOf(0.0)
        val key = LyricOffset.storageKey(trackKey) ?: return flowOf(0.0)
        return offsetEvents.onSubscription { emit(key) }.filter { it == key }.map { offset(trackKey) }
    }
}

private const val IGNORE_STORED_OFFSET = true
