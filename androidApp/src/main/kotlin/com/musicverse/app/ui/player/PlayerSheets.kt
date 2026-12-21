package com.musicverse.app.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.designsystem.LocalMvOverlays
import com.musicverse.app.designsystem.MvButton
import com.musicverse.app.designsystem.MvIcons
import com.musicverse.app.designsystem.MvOverlayController
import com.musicverse.app.designsystem.MvSheetAction
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvSurface
import com.musicverse.app.designsystem.MvSurfaceRole
import com.musicverse.app.playback.PlaybackHost
import com.musicverse.app.ui.library.LibraryIcons
import com.musicverse.shared.domain.player.CROSSFADE_OPTIONS_S
import com.musicverse.shared.domain.player.SPEED_NORMAL
import com.musicverse.shared.domain.player.SPEED_OPTIONS
import com.musicverse.shared.domain.player.UserAction
import com.musicverse.shared.domain.player.sleep.SLEEP_CUSTOM_MAX
import com.musicverse.shared.domain.player.sleep.SLEEP_CUSTOM_MIN
import com.musicverse.shared.domain.player.sleep.SLEEP_OPTIONS_MINUTES
import com.musicverse.shared.domain.player.sleep.SLEEP_SHAKE_EXTEND_MIN
import com.musicverse.shared.domain.player.sleep.SleepMinutesInput
import com.musicverse.shared.domain.player.sleep.parseSleepMinutes
import com.musicverse.shared.domain.player.sleep.sleepRemainingSeconds
import com.musicverse.shared.domain.player.speedLabel
import com.musicverse.shared.domain.track.formatDuration
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Sheet sekunder pemutar (Fase 23.1): Sleep timer, Kecepatan putar, Crossfade. Padanan `SleepTimerSheet.tsx`,
 * `SpeedSheet.tsx`, `CrossfadeSheet.tsx`. Dipanggil dari mana saja (kepala Beranda sekarang; pemutar penuh 23.x).
 * Pilihan menutup sheet; Kembali dan scrim menutup lewat `MvOverlayHost`.
 */
class PlayerSheets internal constructor(
    private val overlays: MvOverlayController,
    private val host: PlaybackHost,
    private val titles: Titles,
    /** Malas: model Listen Together baru dibuat saat lembarnya pertama kali dibuka. */
    private val togetherModel: () -> com.musicverse.app.together.TogetherModel,
) {
    internal class Titles(
        val sleep: String,
        val speed: String,
        val crossfade: String,
        val sound: String,
        val cast: String,
        val streamInfo: String,
    )

    fun sleepTimer() {
        overlays.showSheet(titles.sleep) { dismiss -> SleepTimerContent(host, dismiss) }
    }

    fun speed() {
        overlays.showSheet(titles.speed) { dismiss -> SpeedContent(host, dismiss) }
    }

    /**
     * Sheet "Pengaturan suara" (tombol garis tiga pemutar penuh): Crossfade, Equalizer, Mode ambient, Kecepatan putar.
     * [openEqualizer] menutup pemutar penuh lalu membuka Pengaturan > Equalizer (disambung di AppRoot).
     * Entri ketiga (Kecepatan) adalah tebakan; ganti bila rancangan menyebut yang lain. Belum dikompilasi.
     */
    fun sound(openEqualizer: () -> Unit) {
        overlays.showSheet(titles.sound) { dismiss ->
            SoundContent(host, this, openEqualizer, dismiss)
        }
    }

    /** Sheet "Putar di perangkat lain" (tombol Cast pemutar penuh): cari, pilih, atau kembali ke ponsel. */
    fun streamInfo() {
        overlays.showSheet(titles.streamInfo) { dismiss -> StreamInfoContent(host, dismiss) }
    }

    fun castDevice() {
        overlays.showSheet(titles.cast) { dismiss -> CastDeviceContent(host.castSettingsModel, togetherModel().inSession, dismiss) }
    }

    /** Kontrol sekunder yang dipindahkan dari toolbar agar area pemutar tetap ringkas. */
    fun moreControls(openEqualizer: () -> Unit, openAmbient: () -> Unit = {}) {
        overlays.showSheet(titles.sound) { dismiss ->
            MorePlayerControlsContent(host, this, openEqualizer, openAmbient, dismiss)
        }
    }

    /** Hanya bila perangkat mendukung (legacy menyembunyikan tombolnya bila tidak). */
    fun crossfade() {
        overlays.showSheet(titles.crossfade) { dismiss -> CrossfadeContent(host, dismiss) }
    }
}

@Composable
private fun MorePlayerControlsContent(
    host: PlaybackHost,
    sheets: PlayerSheets,
    openEqualizer: () -> Unit,
    openAmbient: () -> Unit,
    dismiss: () -> Unit,
) {
    val snapshot by host.snapshot.collectAsState()
    val castDevice by host.castSettingsModel.ui.collectAsState()
    val shuffleOn = snapshot.queueState.shuffle
    val castOn = castDevice.cast.device != null
    val on = stringResource(R.string.player_state_on)
    val off = stringResource(R.string.player_state_off)
    SheetHeading(stringResource(R.string.player_more), stringResource(R.string.player_more))
    MvSheetAction(
        label = stringResource(R.string.player_shuffle),
        hint = if (shuffleOn) on else off,
        keepHint = true,
        icon = PlayerIcons.Shuffle,
        selected = shuffleOn,
        onClick = { host.dispatch(UserAction.ToggleShuffle); dismiss() },
    )
    MvSheetAction(
        label = stringResource(R.string.player_repeat),
        icon = PlayerIcons.Repeat,
        onClick = { host.dispatch(UserAction.CycleRepeat); dismiss() },
    )
    MvSheetAction(
        label = stringResource(R.string.cast_title),
        hint = if (castOn) on else off,
        keepHint = true,
        icon = PlayerIcons.Cast,
        selected = castOn,
        onClick = { dismiss(); sheets.castDevice() },
    )
    MvSheetAction(
        label = stringResource(R.string.player_equalizer),
        icon = PlayerIcons.AudioLines,
        onClick = { dismiss(); sheets.sound(openEqualizer) },
    )
    MvSheetAction(
        label = stringResource(R.string.player_ambient_open),
        hint = stringResource(R.string.player_ambient_hint),
        icon = AmbientIcons.Disc,
        onClick = { dismiss(); openAmbient() },
    )
}

@Composable
internal fun rememberOutputAudioInfo(): Triple<String, String, String> {
    val context = androidx.compose.ui.platform.LocalContext.current
    return remember(context) {
        runCatching {
            val manager = context.getSystemService(android.content.Context.AUDIO_SERVICE) as android.media.AudioManager
            val device = manager.getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS).firstOrNull()
            val name = device?.productName?.toString()?.takeIf { it.isNotBlank() } ?: "Unknown"
            val route = when (device?.type) {
                android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Built-in speaker"
                android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES, android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Wired headset"
                android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, android.media.AudioDeviceInfo.TYPE_BLE_HEADSET, android.media.AudioDeviceInfo.TYPE_BLE_SPEAKER -> "Bluetooth audio"
                android.media.AudioDeviceInfo.TYPE_USB_DEVICE, android.media.AudioDeviceInfo.TYPE_USB_HEADSET -> "USB audio"
                android.media.AudioDeviceInfo.TYPE_HDMI, android.media.AudioDeviceInfo.TYPE_HDMI_ARC, android.media.AudioDeviceInfo.TYPE_HDMI_EARC -> "HDMI audio"
                null -> "Unknown"
                else -> "Android audio output"
            }
            val rate = manager.getProperty(android.media.AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)?.toIntOrNull()?.let { "$it Hz" } ?: "Unknown"
            Triple(name, route, rate)
        }.getOrDefault(Triple("Unknown", "Unknown", "Unknown"))
    }
}

internal fun providerDisplayName(source: String?): String {
    val id = source?.removePrefix("plugin:")?.takeIf { it.isNotBlank() } ?: return "Unknown"
    return when (id.lowercase()) {
        "ytmusic" -> "YouTube Music"
        "ytvideo" -> "YouTube"
        "jiosaavn" -> "JioSaavn"
        "apple-podcasts" -> "Apple Podcasts"
        else -> id.replace('-', ' ').replace('_', ' ').replaceFirstChar { it.uppercase() }
    }
}

internal fun pcmEncodingLabel(value: Int): String = when (value) {
    android.media.AudioFormat.ENCODING_PCM_8BIT -> "PCM 8-bit"
    android.media.AudioFormat.ENCODING_PCM_16BIT -> "PCM 16-bit"
    android.media.AudioFormat.ENCODING_PCM_24BIT_PACKED -> "PCM 24-bit packed"
    android.media.AudioFormat.ENCODING_PCM_32BIT -> "PCM 32-bit"
    android.media.AudioFormat.ENCODING_PCM_FLOAT -> "PCM float"
    else -> "Encoding $value"
}

@Composable
fun rememberPlayerSheets(host: PlaybackHost): PlayerSheets {
    val overlays = LocalMvOverlays.current
    val titles =
        PlayerSheets.Titles(
            sleep = stringResource(R.string.sleep_title),
            speed = stringResource(R.string.speed_title),
            crossfade = stringResource(R.string.crossfade_title),
            sound = stringResource(R.string.player_equalizer),
            cast = stringResource(R.string.cast_title),
            streamInfo = "Stream Info",
        )
    val app = androidx.compose.ui.platform.LocalContext.current.applicationContext as com.musicverse.app.MusicVerseApp
    return remember(overlays, host, titles.sleep, titles.speed, titles.crossfade, titles.sound, titles.cast, titles.streamInfo) {
        PlayerSheets(overlays, host, titles) { app.togetherModel }
    }
}

@Composable
private fun SheetHeading(
    title: String,
    status: String,
) {
    val c = MvTheme.colors
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 4.dp, bottom = 12.dp)) {
        BasicText(title, style = MvTheme.type.sectionTitle.copy(color = c.ink), modifier = Modifier.semantics { heading() })
        BasicText(status, style = MvTheme.type.caption.copy(color = c.inkMuted), modifier = Modifier.padding(top = 2.dp))
    }
}

/** `mm:ss` dari sisa detik; sama dengan `formatTime` legacy. */
private fun clock(seconds: Int): String = formatDuration(seconds.toDouble())

@Composable
private fun SleepTimerContent(
    host: PlaybackHost,
    dismiss: () -> Unit,
) {
    val c = MvTheme.colors
    val timer = host.sleepTimer
    val endsAt by timer.endsAtMs.collectAsState()
    val snapshot by host.snapshot.collectAsState()
    val atTrackEnd = snapshot.queueState.stopAfterTrack
    val active = endsAt != null || atTrackEnd

    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(endsAt) {
        while (endsAt != null) {
            now = System.currentTimeMillis()
            delay(1_000)
        }
    }
    val remaining = sleepRemainingSeconds(endsAt, now)

    var custom by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }

    val status =
        when {
            remaining != null -> stringResource(R.string.sleep_status_running, clock(remaining))
            atTrackEnd -> stringResource(R.string.sleep_status_track_end)
            else -> stringResource(R.string.sleep_status_idle)
        }

    fun choose(action: () -> Unit) {
        action()
        dismiss()
    }

    SheetHeading(stringResource(R.string.sleep_title), status)
    SLEEP_OPTIONS_MINUTES.forEach { minutes ->
        MvSheetAction(
            label = stringResource(R.string.sleep_minutes, minutes),
            icon = PlayerIcons.Moon,
            onClick = { choose { timer.startMinutes(minutes) } },
        )
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .weight(1f)
                .clip(MvTheme.shapes.control)
                .mvSurface(MvSurfaceRole.Raised, MvTheme.shapes.control)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            if (custom.isEmpty()) {
                BasicText(stringResource(R.string.sleep_custom_placeholder), style = MvTheme.type.body.copy(color = c.inkMuted))
            }
            BasicTextField(
                value = custom,
                onValueChange = {
                    custom = it.filter(Char::isDigit).take(3)
                    error = false
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                textStyle = MvTheme.type.body.copy(color = c.ink),
                cursorBrush = SolidColor(c.accent),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        MvButton(
            stringResource(R.string.sleep_custom_start),
            onClick = {
                when (val input = parseSleepMinutes(custom)) {
                    is SleepMinutesInput.Valid -> choose { timer.startMinutes(input.minutes) }
                    SleepMinutesInput.Invalid -> error = true
                }
            },
        )
    }
    if (error) {
        BasicText(
            stringResource(R.string.sleep_custom_error, SLEEP_CUSTOM_MIN, SLEEP_CUSTOM_MAX),
            style = MvTheme.type.caption.copy(color = c.danger),
            modifier = Modifier.padding(start = 28.dp, bottom = 4.dp),
        )
    }
    MvSheetAction(
        label = stringResource(R.string.sleep_track_end),
        hint = stringResource(R.string.sleep_track_end_hint),
        icon = MvIcons.Music,
        onClick = { choose(timer::startAtTrackEnd) },
    )
    if (endsAt != null) {
        MvSheetAction(
            label = stringResource(R.string.sleep_extend, SLEEP_SHAKE_EXTEND_MIN),
            hint = stringResource(R.string.sleep_shake_hint, SLEEP_SHAKE_EXTEND_MIN),
            icon = PlayerIcons.TimerOff,
            onClick = { choose { timer.extend(SLEEP_SHAKE_EXTEND_MIN) } },
        )
    }
    if (active) {
        MvSheetAction(
            label = stringResource(R.string.sleep_cancel),
            icon = PlayerIcons.TimerOff,
            danger = true,
            onClick = { choose(timer::cancel) },
        )
    }
}

@Composable
private fun SpeedContent(
    host: PlaybackHost,
    dismiss: () -> Unit,
) {
    val speed by host.speed.speed.collectAsState()
    val scope = rememberCoroutineScope()
    SheetHeading(stringResource(R.string.speed_title), stringResource(R.string.speed_status))
    SPEED_OPTIONS.forEach { option ->
        MvSheetAction(
            label = if (option == SPEED_NORMAL) stringResource(R.string.speed_normal) else speedLabel(option),
            icon = if (option == speed) LibraryIcons.Check else PlayerIcons.Gauge,
            onClick = {
                scope.launch { host.speed.set(option) }
                dismiss()
            },
        )
    }
}

@Composable
private fun CrossfadeContent(
    host: PlaybackHost,
    dismiss: () -> Unit,
) {
    val snapshot by host.snapshot.collectAsState()
    val current = snapshot.queueState.crossfadeSeconds
    SheetHeading(
        stringResource(R.string.crossfade_title),
        if (current > 0) stringResource(R.string.crossfade_status_on, current) else stringResource(R.string.crossfade_status_off),
    )
    CROSSFADE_OPTIONS_S.forEach { seconds ->
        MvSheetAction(
            label = if (seconds == 0) stringResource(R.string.crossfade_off) else stringResource(R.string.crossfade_seconds, seconds),
            icon =
                when {
                    seconds == current -> LibraryIcons.Check
                    seconds == 0 -> PlayerIcons.VolumeX
                    else -> PlayerIcons.Waves
                },
            onClick = {
                host.dispatch(UserAction.SetCrossfade(seconds))
                dismiss()
            },
        )
    }
}

@Composable
private fun CastDeviceContent(
    model: com.musicverse.app.cast.CastSettingsModel,
    /** Selama Dengar bareng, memilih perangkat lain dikunci (v1 tidak mendukung keduanya bersamaan). */
    togetherActive: Boolean,
    dismiss: () -> Unit,
) {
    val c = MvTheme.colors
    val ui by model.ui.collectAsState()
    val active = ui.cast.device
    // Cari otomatis saat sheet dibuka pertama kali (4 dtk); pilihan tersimpan sudah tampil di daftar.
    LaunchedEffect(Unit) { if (!ui.scannedOnce) model.search() }
    SheetHeading(
        stringResource(R.string.cast_title),
        if (active != null) stringResource(R.string.cast_playing_on, active.name) else stringResource(R.string.cast_sheet_status),
    )
    ui.cast.fellBackFrom?.let {
        BasicText(
            stringResource(R.string.cast_fell_back, it),
            style = MvTheme.type.caption.copy(color = c.inkMuted),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )
    }
    if (active != null && !ui.cast.trackOnDevice) {
        BasicText(
            stringResource(R.string.cast_track_local),
            style = MvTheme.type.caption.copy(color = c.inkMuted),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )
    }
    if (active != null) {
        MvSheetAction(
            label = stringResource(R.string.cast_disconnect),
            icon = MvIcons.Music,
            onClick = {
                model.disconnect()
                dismiss()
            },
        )
    }
    if (togetherActive) {
        BasicText(
            stringResource(R.string.together_cast_locked),
            style = MvTheme.type.caption.copy(color = c.inkMuted),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )
    }
    ui.devices.forEach { device ->
        val isActive = device.id == active?.id
        MvSheetAction(
            label = device.name,
            icon = if (isActive) LibraryIcons.Check else PlayerIcons.Cast,
            enabled = isActive || !togetherActive,
            onClick = {
                if (!isActive) model.select(device)
                dismiss()
            },
        )
    }
    if (ui.scannedOnce && ui.devices.isEmpty() && !ui.scanning) {
        BasicText(
            stringResource(R.string.cast_none),
            style = MvTheme.type.caption.copy(color = c.inkMuted),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )
    }
    MvSheetAction(
        label = stringResource(if (ui.scanning) R.string.cast_scanning else R.string.cast_search),
        icon = PlayerIcons.Radio,
        enabled = !ui.scanning,
        loading = ui.scanning,
        onClick = model::search,
    )
}

@Composable
private fun SoundContent(
    host: PlaybackHost,
    sheets: PlayerSheets,
    openEqualizer: () -> Unit,
    dismiss: () -> Unit,
) {
    val snapshot by host.snapshot.collectAsState()
    val speed by host.speed.speed.collectAsState()
    val cf = snapshot.queueState.crossfadeSeconds
    VolumeOutputSection()
    if (snapshot.queueState.crossfadeSupported) {
        MvSheetAction(
            label = stringResource(R.string.crossfade_title),
            hint = if (cf > 0) stringResource(R.string.crossfade_status_on, cf) else stringResource(R.string.crossfade_status_off),
            icon = PlayerIcons.Waves,
            onClick = {
                dismiss()
                sheets.crossfade()
            },
        )
    }
    MvSheetAction(
        label = stringResource(R.string.sound_equalizer),
        hint = stringResource(R.string.sound_equalizer_hint),
        icon = PlayerIcons.AudioLines,
        onClick = {
            dismiss()
            openEqualizer()
        },
    )
    MvSheetAction(
        label = stringResource(R.string.player_menu_speed, speedLabel(speed)),
        hint = stringResource(R.string.player_menu_speed_hint),
        icon = PlayerIcons.Gauge,
        onClick = {
            dismiss()
            sheets.speed()
        },
    )
}
