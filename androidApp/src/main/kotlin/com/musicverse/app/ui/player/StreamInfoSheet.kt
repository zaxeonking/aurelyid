package com.musicverse.app.ui.player

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.musicverse.app.designsystem.MvButton
import com.musicverse.app.designsystem.MvSurfaceRole
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvSurface
import com.musicverse.app.playback.PlaybackHost

/**
 * Stream Info bergaya Mochy (`StreamInfoSheet.kt`): judul besar, kepala provider (logo kotak-bulat + nama + pil mutu),
 * pembatas "STATS FOR NERDS" monospace, lalu kartu-kartu besar yang disambung potongan garis pendek seperti jalur sinyal.
 *
 * Gerak yang ditiru dari Mochy: kartu tumbuh dengan pegas (`animateContentSize(spring(stiffness = 500))`) saat baris
 * datang satu per satu dari decoder/track, baris tanpa nilai tidak digambar sama sekali, dan balok abu pengganti
 * ([InfoLoadingBar]) selama provider belum diketahui. Belum dikompilasi.
 */
@Composable
internal fun StreamInfoContent(host: PlaybackHost, dismiss: () -> Unit) {
    val snapshot by host.snapshot.collectAsState()
    val playback = snapshot.state
    val runtimeFormat by com.musicverse.shared.domain.player.engine.PlaybackAudioDiagnostics.format.collectAsState()
    val track = playback.currentTrack
    val audio = playback.resolvedAudio
    val outputInfo = rememberOutputAudioInfo()

    val mime = audio?.formatMime?.trim()
    val codecParams = mime?.substringAfter("codecs=", "")?.trim()?.trim('"', 39.toChar())?.takeIf { it.isNotBlank() }
    val container = when {
        mime == null -> null
        mime.contains("webm", true) -> "WebM"
        mime.contains("mp4", true) -> "MP4 / M4A"
        mime.contains("mpeg", true) -> "MPEG Audio"
        mime.contains("flac", true) -> "FLAC"
        mime.contains("wav", true) || mime.contains("wave", true) -> "WAV"
        mime.contains("ogg", true) -> "Ogg"
        else -> mime.substringBefore(';').substringAfter('/').uppercase()
    }
    val streamHost = runCatching { java.net.URI(audio?.streamUrl).host }.getOrNull()?.takeIf { it.isNotBlank() }
    val badge = audio?.let { audioFormatBadge(it.formatMime, it.bitrate) }
    val sourceDeclaresFlac = mime?.contains("flac", ignoreCase = true) == true
    val decoderReportsFlac = runtimeFormat.sampleMimeType?.contains("flac", ignoreCase = true) == true ||
        runtimeFormat.codecs?.contains("flac", ignoreCase = true) == true
    val sourceBytesFlac = audio?.sourceCodec == "FLAC"
    val lossless = sourceBytesFlac || decoderReportsFlac || sourceDeclaresFlac

    val providerId = audio?.source?.value?.removePrefix("plugin:")
    val providerName = providerDisplayName(audio?.source?.value)

    val formatCard = StreamStatCard(
        title = (audio?.sourceCodec ?: container)?.let(::formatTitle) ?: "Format",
        lines = listOfNotNull(
            audio?.sourceBitDepth?.takeIf { lossless }?.let { "Bit depth" to "$it-bit" },
            audio?.sourceSampleRateHz?.let { "Sample rate" to kHz(it) },
            audio?.bitrate?.takeIf { it > 0 }?.let { "Bitrate" to "${(it + 500) / 1000} kbps" },
            audio?.sourceChannels?.let { "Channel type" to channelName(it) },
            container?.let { "Container" to it },
            mime?.substringBefore(';')?.trim()?.takeIf { it.isNotBlank() }?.let { "MIME type" to it },
            codecParams?.let { "Codec parameters" to it },
            audio?.sourceQuality?.takeIf { it.isNotBlank() }?.let { "Provider quality" to it },
            badge?.takeIf { it.isNotBlank() }?.let { "Format badge" to it },
            audio?.loudnessDb?.let { "Loudness" to "${"%+.1f".format(it)} dB" },
            audio?.probedDurationSeconds?.let { "Probed duration" to "${"%.1f".format(it)} s" },
        ),
    )
    val decoderCard = StreamStatCard(
        title = "Decoder",
        lines = listOfNotNull(
            runtimeFormat.sampleMimeType?.takeIf { it.isNotBlank() }?.let { "Format" to it },
            runtimeFormat.codecs?.takeIf { it.isNotBlank() }?.let { "Codec" to it },
            runtimeFormat.pcmEncoding.takeIf { it > 0 }?.let { "Output" to pcmEncodingLabel(it) },
            runtimeFormat.sampleRateHz.takeIf { it > 0 }?.let { "Output rate" to kHz(it) },
            runtimeFormat.channelCount.takeIf { it > 0 }?.let { "Channels" to channelName(it) },
            when {
                decoderReportsFlac && sourceBytesFlac -> "Lossless" to "FLAC terdeteksi pada byte sumber dan decoder Media3"
                decoderReportsFlac -> "Lossless" to "FLAC terdeteksi pada track decoder Media3"
                sourceBytesFlac -> "Lossless" to "Header FLAC terverifikasi; decoder belum mengonfirmasi"
                sourceDeclaresFlac -> "Lossless" to "Sumber mendeklarasikan FLAC; byte belum terverifikasi"
                else -> null
            },
        ),
    )
    val sourceCard = StreamStatCard(
        title = "Source",
        lines = listOfNotNull(
            audio?.let { "Selection" to if (it.manualPick) "Manual selection" else "Automatic match" },
            streamHost?.let { "Stream host" to it },
            audio?.let { "Direct handoff" to if (it.handoff != null) "Available" else "Not provided" },
            "Playback status" to playback.status.name,
        ),
    )
    val outputCard = StreamStatCard(
        title = "Output",
        lines = listOfNotNull(
            outputInfo.first.takeIf { it != "Unknown" }?.let { "Device" to it },
            outputInfo.second.takeIf { it != "Unknown" }?.let { "Route" to it },
            outputInfo.third.takeIf { it != "Unknown" }?.let { "Mixer rate" to it },
        ),
    )
    val cards = listOf(formatCard, decoderCard, sourceCard, outputCard).filter { it.lines.isNotEmpty() }

    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(
            Modifier
                .widthIn(max = 600.dp)
                .fillMaxWidth()
                .padding(horizontal = InfoSidePadding)
                .padding(top = 8.dp, bottom = 28.dp),
        ) {
            InfoSheetTitle("Stream Info")
            Spacer(Modifier.height(6.dp))
            BasicText(
                track?.title ?: "No active track",
                style = MvTheme.type.bodyMedium.copy(color = MvTheme.colors.inkMuted),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            InfoDivider()
            InfoSectionTitle("Provider")
            Spacer(Modifier.height(12.dp))
            ProviderRow(
                loaded = audio != null,
                providerId = providerId,
                name = providerName,
                quality = audio?.sourceQuality?.takeIf { it.isNotBlank() } ?: badge,
                manual = audio?.manualPick == true,
                hasHandoff = audio?.handoff != null,
            )
            NerdsDivider()
            InfoSectionTitle("Format & about")
            Spacer(Modifier.height(14.dp))
            if (cards.isEmpty()) {
                InfoCard { InfoLoadingBar(width = 140.dp, height = 24.dp); Spacer(Modifier.height(12.dp)); InfoLoadingBar(width = 220.dp) }
            } else {
                cards.forEachIndexed { index, card ->
                    if (index > 0) CardConnector()
                    StatCardView(card)
                }
            }
            BasicText(
                "The header check reads the FLAC signature and STREAMINFO from the byte stream. The decoder check uses the Media3 track format. Neither proves the master is authentic or that nothing was transcoded before serving.",
                style = MvTheme.type.caption.copy(color = MvTheme.colors.inkMuted),
                modifier = Modifier.padding(top = 18.dp, bottom = 14.dp),
            )
            MvButton("Close", onClick = dismiss, modifier = Modifier.fillMaxWidth())
        }
    }
}

internal data class StreamStatCard(val title: String, val lines: List<Pair<String, String>>)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProviderRow(
    loaded: Boolean,
    providerId: String?,
    name: String,
    quality: String?,
    manual: Boolean,
    hasHandoff: Boolean,
) {
    val c = MvTheme.colors
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        if (!loaded) {
            InfoLoadingBar(width = 64.dp, height = 64.dp)
            Spacer(Modifier.width(14.dp))
            Column {
                InfoLoadingBar(width = 120.dp)
                Spacer(Modifier.height(10.dp))
                InfoLoadingBar(width = 160.dp, height = 24.dp)
            }
            return@Row
        }
        ProviderMonogram(name = name, size = 64.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                BasicText(
                    name,
                    style = MvTheme.type.sectionTitle.copy(color = c.ink, fontSize = 18.sp, lineHeight = 22.sp, letterSpacing = (-0.02).em),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (!quality.isNullOrBlank()) {
                    Spacer(Modifier.width(8.dp))
                    Box(
                        Modifier
                            .clip(CircleShape)
                            .background(c.veil(0.14f))
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        BasicText(
                            quality,
                            style = MvTheme.type.label.copy(color = c.ink.copy(alpha = 0.85f), lineHeight = 14.sp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                InfoPill(if (manual) "Manual" else "Auto match", filled = manual)
                if (hasHandoff) InfoPill("Direct handoff", filled = false)
            }
        }
    }
}

/** Logo provider sederhana: kotak-bulat dengan huruf pertama (Mochy memakai ikon asli provider; MusicVerse belum punya set ikonnya). */
@Composable
private fun ProviderMonogram(name: String, size: Dp) {
    val c = MvTheme.colors
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(size).clip(RoundedCornerShape(size * 0.28f)).background(c.veil(0.16f)),
    ) {
        BasicText(
            name.take(1).uppercase(),
            style = MvTheme.type.sectionTitle.copy(color = c.ink, fontSize = (size.value * 0.42f).sp, fontWeight = FontWeight.Bold),
        )
    }
}

@Composable
private fun StatCardView(card: StreamStatCard) {
    val c = MvTheme.colors
    // baris datang bersama decoder dan track; kartu tumbuh ke dalamnya dengan pegas, bukan melompat
    InfoCard(Modifier.animateContentSize(spring(stiffness = 500f))) {
        BasicText(
            card.title,
            style = MvTheme.type.sectionTitle.copy(color = c.ink, fontSize = 24.sp, lineHeight = 28.sp, letterSpacing = (-0.02).em),
            modifier = Modifier.semantics { heading() },
        )
        Spacer(Modifier.height(8.dp))
        card.lines.forEach { (label, value) -> StatLine(label, value) }
    }
}

private val InfoSidePadding = 20.dp

@Composable
private fun InfoSheetTitle(text: String) {
    BasicText(
        text,
        style = MvTheme.type.pageTitle.copy(color = MvTheme.colors.ink, fontSize = 28.sp, lineHeight = 32.sp, letterSpacing = (-0.03).em),
        modifier = Modifier.semantics { heading() },
    )
}

@Composable
private fun InfoSectionTitle(text: String) {
    BasicText(
        text,
        style = MvTheme.type.sectionTitle.copy(color = MvTheme.colors.ink, fontSize = 21.sp, lineHeight = 25.sp, letterSpacing = (-0.02).em),
        modifier = Modifier.semantics { heading() },
    )
}

@Composable
private fun InfoDivider() {
    Box(Modifier.fillMaxWidth().padding(vertical = 18.dp).height(1.dp).background(MvTheme.colors.veil(0.12f)))
}

/** Garis renggang "STATS FOR NERDS" antara provider dan kartu format. */
@Composable
private fun NerdsDivider() {
    val c = MvTheme.colors
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 22.dp)) {
        Box(Modifier.weight(1f).height(1.dp).background(c.veil(0.12f)))
        BasicText(
            "STATS FOR NERDS",
            style = MvTheme.type.micro.copy(color = c.inkMuted, fontSize = 10.sp, fontFamily = FontFamily.Monospace, letterSpacing = 0.55.em),
            modifier = Modifier.padding(horizontal = 14.dp),
        )
        Box(Modifier.weight(1f).height(1.dp).background(c.veil(0.12f)))
    }
}

@Composable
private fun InfoCard(modifier: Modifier = Modifier, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(MvTheme.shapes.card)
            .mvSurface(MvSurfaceRole.Card, MvTheme.shapes.card)
            .padding(horizontal = 22.dp, vertical = 20.dp),
        content = content,
    )
}

/** Potongan pendek yang menyambung satu kartu ke kartu berikutnya, seperti jalur sinyal. */
@Composable
private fun CardConnector() {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(Modifier.width(4.dp).height(22.dp).background(MvTheme.colors.card))
    }
}

@Composable
private fun StatLine(label: String, value: String) {
    val c = MvTheme.colors
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        BasicText(
            label,
            style = MvTheme.type.caption.copy(color = c.inkMuted, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium),
            modifier = Modifier.weight(0.4f).padding(end = 10.dp),
        )
        BasicText(
            value,
            style = MvTheme.type.caption.copy(color = c.ink, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold),
            modifier = Modifier.weight(0.6f),
        )
    }
}

/** Pil bulat di bawah nama provider: berisi (terisi) atau bergaris tepi. Hanya informasi, tidak bisa diketuk. */
@Composable
private fun InfoPill(text: String, filled: Boolean) {
    val c = MvTheme.colors
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .height(30.dp)
            .clip(CircleShape)
            .then(if (filled) Modifier.background(c.veil(0.28f)) else Modifier.border(1.dp, c.veil(0.3f), CircleShape))
            .padding(horizontal = 14.dp),
    ) {
        BasicText(
            text,
            style = MvTheme.type.label.copy(color = c.ink.copy(alpha = if (filled) 1f else 0.75f), fontSize = 12.sp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Balok abu lembut pengganti teks yang masih di jalan. */
@Composable
private fun InfoLoadingBar(width: Dp, height: Dp = 12.dp) {
    Box(Modifier.width(width).height(height).clip(CircleShape).background(MvTheme.colors.veil(0.10f)))
}

private fun formatTitle(codec: String): String {
    val c = codec.trim()
    return if (c.uppercase() in setOf("FLAC", "OPUS", "VORBIS", "ALAC")) ".${c.lowercase().replaceFirstChar { it.uppercase() }}" else ".$c"
}

private fun kHz(rate: Int): String {
    val khz = rate / 1000.0
    return if (khz % 1.0 == 0.0) "${khz.toInt()} kHz" else "%.${if (rate % 100 == 0) 1 else 2}f kHz".format(java.util.Locale.US, khz)
}

private fun channelName(count: Int): String = when (count) {
    1 -> "Mono"
    2 -> "Stereo"
    else -> "$count channels"
}
