package com.musicverse.app.ui.settings

import com.musicverse.app.designsystem.MvReveal
import com.musicverse.app.designsystem.mvAnimatedFloat
import androidx.compose.foundation.background
import com.musicverse.app.designsystem.mvAnimatedColor
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvIcon
import com.musicverse.app.designsystem.MvSettingSwitchRow
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvSurface
import com.musicverse.app.designsystem.MvSurfaceRole
import com.musicverse.app.designsystem.mvFocusRing
import com.musicverse.app.designsystem.mvPressScale
import com.musicverse.shared.domain.lyrics.LyricOrigin
import com.musicverse.shared.domain.lyrics.LyricPrefsEdit
import com.musicverse.shared.domain.lyrics.LyricPriority
import com.musicverse.shared.domain.lyrics.LyricSourceOrder
import com.musicverse.shared.domain.lyrics.WordProviderId

private fun LyricPriority.labelRes(): Int =
    when (this) {
        LyricPriority.YtMusic -> R.string.settings_lyrics_priority_ytmusic
        LyricPriority.Word -> R.string.settings_lyrics_priority_word
        LyricPriority.Lrclib -> R.string.settings_lyrics_priority_lrclib
    }

private fun LyricPriority.hintRes(): Int =
    when (this) {
        LyricPriority.YtMusic -> R.string.settings_lyrics_priority_ytmusic_hint
        LyricPriority.Word -> R.string.settings_lyrics_priority_word_hint
        LyricPriority.Lrclib -> R.string.settings_lyrics_priority_lrclib_hint
    }

private fun WordProviderId.label(): String =
    when (this) {
        WordProviderId.LyricsPlus -> "LyricsPlus"
        WordProviderId.BetterLyrics -> "BetterLyrics"
        WordProviderId.SimpMusic -> "SimpMusic"
        WordProviderId.Kugou -> "Kugou"
        WordProviderId.Unison -> "Unison"
        WordProviderId.QqMusic -> "QQ Music"
        WordProviderId.LrcRed -> "lrc.red"
        WordProviderId.YtSubtitle -> "Subtitle YouTube"
        WordProviderId.YtAutoCaption -> "Teks otomatis YouTube"
    }

private fun LyricOrigin.label(): String =
    when (this) {
        LyricOrigin.YtMusic -> "YouTube Music"
        LyricOrigin.Lrclib -> "LRCLIB"
        LyricOrigin.Netease -> "NetEase"
        LyricOrigin.Ovh -> "lyrics.ovh"
        LyricOrigin.LyricsPlus -> "LyricsPlus"
        LyricOrigin.BetterLyrics -> "BetterLyrics"
        LyricOrigin.SimpMusic -> "SimpMusic"
        LyricOrigin.Kugou -> "Kugou"
        LyricOrigin.Unison -> "Unison"
        LyricOrigin.QqMusic -> "QQ Music"
        LyricOrigin.LrcRed -> "lrc.red"
        LyricOrigin.YtSubtitle -> "Subtitle YouTube"
        LyricOrigin.YtAutoCaption -> "Teks otomatis YouTube"
        LyricOrigin.Embedded -> "Song file tag"
    }

/**
 * Bagian "Lirik" di layar Pemutaran (legacy `LyricProviderSettings`): prioritas sumber, saklar lirik per kata, urutan
 * dan matikan per provider, reset. Belum ada: saklar "Tampilkan terjemahan" dan "romanisasi" (penyimpanannya belum ada).
 */
@Composable
fun LyricProviderSection(model: LyricProviderModel) {
    val prefs by model.prefs.collectAsState()
    val c = MvTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BasicText(
            stringResource(R.string.settings_lyrics_title),
            style = MvTheme.type.sectionTitle.copy(color = c.ink),
            modifier = Modifier.padding(top = 12.dp).semantics { heading() },
        )
        MvSettingSwitchRow(
            checked = prefs.bestMatch,
            onCheckedChange = model::setBestMatch,
            icon = SettingsIcons.Mic,
            label = stringResource(R.string.settings_lyrics_best_match),
            hint = stringResource(R.string.settings_lyrics_best_match_hint),
        )
        MvReveal(visible = prefs.bestMatch) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MvSettingSwitchRow(
                    checked = prefs.wordFirst,
                    onCheckedChange = model::setWordFirst,
                    icon = SettingsIcons.Mic,
                    label = stringResource(R.string.settings_lyrics_word_first),
                    hint = stringResource(R.string.settings_lyrics_word_first_hint),
                )
                BasicText(stringResource(R.string.settings_lyrics_sources_title), style = MvTheme.type.bodyMedium.copy(color = c.ink))
                BasicText(stringResource(R.string.settings_lyrics_sources_note), style = MvTheme.type.caption.copy(color = c.inkMuted))
                val sources = LyricSourceOrder.normalize(prefs.sourceOrder)
                sources.forEachIndexed { index, origin ->
                    SourceRow(
                        label = origin.label(),
                        off = LyricPrefsEdit.isSourceOff(prefs, origin),
                        rank = LyricPrefsEdit.sourceRank(prefs, origin),
                        canUp = index > 0,
                        canDown = index < sources.lastIndex,
                        onToggle = { model.toggleSource(origin) },
                        onMove = { delta -> model.moveSource(index, delta) },
                    )
                }
            }
        }
        MvReveal(visible = !prefs.bestMatch) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BasicText(stringResource(R.string.settings_lyrics_priority_label), style = MvTheme.type.bodyMedium.copy(color = c.ink))
                PriorityChips(selected = prefs.priority, onSelect = model::setPriority)
                BasicText(
                    stringResource(R.string.settings_lyrics_priority_note, stringResource(prefs.priority.hintRes())),
                    style = MvTheme.type.caption.copy(color = c.inkMuted),
                )
            }
        }
        MvSettingSwitchRow(
            checked = prefs.wordSync,
            onCheckedChange = model::setWordSync,
            icon = SettingsIcons.Mic,
            label = stringResource(R.string.settings_lyrics_word_sync),
            hint = stringResource(R.string.settings_lyrics_word_sync_hint),
        )
        MvReveal(visible = prefs.wordSync && !prefs.bestMatch) {
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            prefs.order.forEachIndexed { index, id ->
                ProviderRow(
                    id = id,
                    off = id in prefs.disabled,
                    attempt = LyricPrefsEdit.attemptNumber(prefs, id),
                    canUp = index > 0,
                    canDown = index < prefs.order.lastIndex,
                    onToggle = { model.toggle(id) },
                    onMove = { delta -> model.move(index, delta) },
                )
            }
          }
        }
        MvReveal(visible = !LyricPrefsEdit.isAppDefault(prefs)) {
            val source = remember { MutableInteractionSource() }
            Row(
                modifier =
                    Modifier
                        .mvPressScale(source)
                        .heightIn(min = MvTheme.dims.touch)
                        .clip(CircleShape)
                        .mvFocusRing(source, CircleShape)
                        .clickable(interactionSource = source, indication = null, role = Role.Button, onClick = model::reset)
                        .padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MvIcon(ThemeIcons.RotateCcw, contentDescription = null, tint = c.accent, size = 16.dp)
                BasicText(stringResource(R.string.settings_lyrics_reset), style = MvTheme.type.caption.copy(color = c.accent))
            }
        }
    }
}

@Composable
private fun PriorityChips(
    selected: LyricPriority,
    onSelect: (LyricPriority) -> Unit,
) {
    val c = MvTheme.colors
    val group = stringResource(R.string.settings_lyrics_priority_label)
    Row(
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = group },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        LyricPriority.entries.forEach { item ->
            val active = item == selected
            val source = remember { MutableInteractionSource() }
            // Tiga segmen berlebar sama (weight) dengan teks di tengah, satu baris, dipotong "…" bila font sistem besar.
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .weight(1f)
                        .mvPressScale(source)
                        .heightIn(min = MvTheme.dims.touch)
                        .clip(CircleShape)
                        .background(mvAnimatedColor(if (active) c.accent else c.raised).value, CircleShape)
                        .mvFocusRing(source, CircleShape)
                        .selectable(selected = active, interactionSource = source, indication = null, role = Role.RadioButton, onClick = { onSelect(item) })
                        .padding(horizontal = 8.dp, vertical = 10.dp),
            ) {
                BasicText(
                    stringResource(item.labelRes()),
                    style =
                        MvTheme.type.caption.copy(
                            color = mvAnimatedColor(if (active) c.onAccent else c.ink).value,
                            textAlign = TextAlign.Center,
                        ),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ProviderRow(
    id: WordProviderId,
    off: Boolean,
    attempt: Int?,
    canUp: Boolean,
    canDown: Boolean,
    onToggle: () -> Unit,
    onMove: (Int) -> Unit,
) {
    val c = MvTheme.colors
    val shape = MvTheme.shapes.rowLarge
    Row(
        modifier = Modifier.fillMaxWidth().clip(shape).mvSurface(MvSurfaceRole.Card, shape).padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            BasicText(
                id.label(),
                style = MvTheme.type.bodyMedium.copy(color = mvAnimatedColor(if (off) c.inkMuted else c.ink).value, textDecoration = if (off) TextDecoration.LineThrough else null),
            )
            BasicText(
                if (attempt == null) stringResource(R.string.settings_lyrics_provider_off) else stringResource(R.string.settings_lyrics_provider_attempt, attempt),
                style = MvTheme.type.caption.copy(color = c.inkMuted),
            )
        }
        val toggleLabel = stringResource(if (off) R.string.settings_lyrics_provider_enable_cd else R.string.settings_lyrics_provider_disable_cd, id.label())
        RowButton(text = stringResource(if (off) R.string.settings_lyrics_provider_enable else R.string.settings_lyrics_provider_disable), cd = toggleLabel, onClick = onToggle)
        RowButton(icon = SettingsIcons.ArrowUp, cd = stringResource(R.string.settings_lyrics_provider_up_cd, id.label()), enabled = canUp, onClick = { onMove(-1) })
        RowButton(icon = SettingsIcons.ArrowDown, cd = stringResource(R.string.settings_lyrics_provider_down_cd, id.label()), enabled = canDown, onClick = { onMove(1) })
    }
}

/** Satu baris daftar prioritas SEMUA sumber (mode "cari di semua sumber dulu"): nomor prioritas, nyala/mati, naik/turun. */
@Composable
private fun SourceRow(
    label: String,
    off: Boolean,
    rank: Int?,
    canUp: Boolean,
    canDown: Boolean,
    onToggle: () -> Unit,
    onMove: (Int) -> Unit,
) {
    val c = MvTheme.colors
    val shape = MvTheme.shapes.rowLarge
    Row(
        modifier = Modifier.fillMaxWidth().clip(shape).mvSurface(MvSurfaceRole.Card, shape).padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            BasicText(
                label,
                style = MvTheme.type.bodyMedium.copy(color = mvAnimatedColor(if (off) c.inkMuted else c.ink).value, textDecoration = if (off) TextDecoration.LineThrough else null),
            )
            BasicText(
                if (rank == null) stringResource(R.string.settings_lyrics_provider_off) else stringResource(R.string.settings_lyrics_source_rank, rank),
                style = MvTheme.type.caption.copy(color = c.inkMuted),
            )
        }
        val toggleLabel = stringResource(if (off) R.string.settings_lyrics_provider_enable_cd else R.string.settings_lyrics_provider_disable_cd, label)
        RowButton(text = stringResource(if (off) R.string.settings_lyrics_provider_enable else R.string.settings_lyrics_provider_disable), cd = toggleLabel, onClick = onToggle)
        RowButton(icon = SettingsIcons.ArrowUp, cd = stringResource(R.string.settings_lyrics_provider_up_cd, label), enabled = canUp, onClick = { onMove(-1) })
        RowButton(icon = SettingsIcons.ArrowDown, cd = stringResource(R.string.settings_lyrics_provider_down_cd, label), enabled = canDown, onClick = { onMove(1) })
    }
}

@Composable
private fun RowButton(
    cd: String,
    onClick: () -> Unit,
    text: String? = null,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val c = MvTheme.colors
    val source = remember { MutableInteractionSource() }
    Row(
        modifier =
            Modifier
                .alpha(mvAnimatedFloat(if (enabled) 1f else 0.3f).value)
                .mvPressScale(source)
                .heightIn(min = MvTheme.dims.touch)
                .widthIn(min = MvTheme.dims.touch)
                .clip(CircleShape)
                .mvFocusRing(source, CircleShape)
                .clickable(interactionSource = source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
                .semantics { contentDescription = cd }
                .padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (text != null) BasicText(text, style = MvTheme.type.caption.copy(color = c.accent))
        if (icon != null) MvIcon(icon, contentDescription = null, tint = c.inkMuted, size = 18.dp)
    }
}
