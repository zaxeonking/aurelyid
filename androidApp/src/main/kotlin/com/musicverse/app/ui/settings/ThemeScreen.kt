package com.musicverse.app.ui.settings

import com.musicverse.app.designsystem.MvFade
import com.musicverse.app.designsystem.mvIn
import com.musicverse.app.designsystem.mvAnimatedFloat
import android.content.ClipData
import com.musicverse.app.designsystem.mvAnimatedDp
import com.musicverse.app.designsystem.mvAnimatedColor
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.musicverse.app.R
import com.musicverse.app.designsystem.FONT_PRESETS
import com.musicverse.app.designsystem.FontPreset
import com.musicverse.app.designsystem.MvButton
import com.musicverse.app.designsystem.MvChip
import com.musicverse.app.designsystem.MvButtonVariant
import com.musicverse.app.designsystem.MvIcon
import com.musicverse.app.designsystem.MvNoticePopup
import com.musicverse.app.designsystem.MvBlurQuality
import com.musicverse.app.designsystem.MvPerf
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvSurface
import com.musicverse.app.designsystem.MvSurfaceRole
import com.musicverse.app.designsystem.mvFocusRing
import com.musicverse.app.designsystem.mvPressScale
import com.musicverse.app.designsystem.mvClickable
import com.musicverse.app.shell.ShellIcons
import com.musicverse.shared.theme.CUSTOM_PRESET_ID
import com.musicverse.shared.theme.GlowLevel
import com.musicverse.shared.theme.Hsl
import com.musicverse.shared.theme.MAX_SAVED_THEMES
import com.musicverse.shared.theme.QuickAccents
import com.musicverse.shared.theme.RadiusStyle
import com.musicverse.shared.theme.ResolvedMode
import com.musicverse.shared.theme.SurfaceStyle
import com.musicverse.shared.theme.TextScale
import com.musicverse.shared.theme.ThemeMode
import com.musicverse.shared.theme.ThemePresets
import com.musicverse.shared.theme.ThemeState
import com.musicverse.shared.theme.ThemeTokens
import com.musicverse.shared.theme.bgLimits
import com.musicverse.shared.theme.clampBg
import com.musicverse.shared.theme.deriveTokens
import com.musicverse.shared.theme.encodeTheme
import com.musicverse.shared.theme.hexToRgb
import com.musicverse.shared.theme.hslToRgb
import com.musicverse.shared.theme.pack
import com.musicverse.shared.theme.resolveColors
import com.musicverse.shared.theme.resolveMode
import com.musicverse.shared.theme.rgbToHex
import com.musicverse.shared.theme.rgbToHsl

private fun Int.rgb(): Color = Color(0xFF000000.toInt() or this)

private fun Int.rgb(alpha: Float): Color = rgb().copy(alpha = alpha)

private fun hslColor(
    h: Double,
    s: Double,
    l: Double,
): Color = pack(hslToRgb(Hsl(h, s, l))).rgb()

private val HexPattern = Regex("^#[0-9a-fA-F]{6}$")

private fun readClipboard(context: Context): String? =
    runCatching {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
    }.getOrNull()

private fun writeClipboard(
    context: Context,
    text: String,
): Boolean =
    runCatching {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Aurely", text))
    }.isSuccess

/** Layar `/settings/theme` (legacy `ThemeSettingsPage`): mode, tema siap pakai/kustom, gaya, aksen dinamis, gerakan, tema tersimpan, bagikan. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ThemeScreen(
    model: ThemeModel,
    fontModel: CustomFontModel,
    contentPadding: PaddingValues,
    onUp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ui by model.state.collectAsState()
    val fontUi by fontModel.state.collectAsState()
    // Pemilih berkas sistem (SAF): isi dibaca langsung lalu disalin, jadi izin baca tidak perlu dipertahankan.
    val fontPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) fontModel.pick(uri) }
    val theme = ui.theme
    val context = LocalContext.current
    val c = MvTheme.colors
    val systemLight = !isSystemInDarkTheme()
    val mode = resolveMode(theme, systemLight)
    val base = resolveColors(theme, mode)
    var codeInput by remember { mutableStateOf("") }
    val customLabel = stringResource(R.string.theme_preset_custom)

    LaunchedEffect(model) { model.refreshSystem() }

    MvNoticePopup(
        value = ui.notice,
        ok = { it.ok },
        text = {
            stringResource(
                when (it) {
                    ThemeNotice.Copied -> R.string.theme_notice_copied
                    ThemeNotice.CopyFailed -> R.string.theme_notice_copy_failed
                    ThemeNotice.Applied -> R.string.theme_notice_applied
                    ThemeNotice.InvalidCode -> R.string.theme_notice_invalid
                    ThemeNotice.ClipboardEmpty -> R.string.theme_notice_clipboard_empty
                    ThemeNotice.Saved -> R.string.theme_notice_saved
                },
            )
        },
        onDismiss = model::dismissNotice,
    )
    MvNoticePopup(
        value = fontUi.notice,
        ok = { it.ok },
        text = { stringResource(fontNoticeText(it)) },
        onDismiss = fontModel::dismissNotice,
    )

    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    // Kepala (tombol kembali + judul) sudah tergulir keluar: tombol kembali ikut menempel di atas pratinjau.
    val headerGone by remember { androidx.compose.runtime.derivedStateOf { listState.firstVisibleItemIndex >= 1 } }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding =
            PaddingValues(
                start = contentPadding.calculateStartPadding(LayoutDirection.Ltr),
                end = contentPadding.calculateEndPadding(LayoutDirection.Ltr),
                top = contentPadding.calculateTopPadding() + 8.dp,
                bottom = contentPadding.calculateBottomPadding() + 32.dp,
            ),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item { SettingsHeader(stringResource(R.string.nav_settings), onUp, stringResource(R.string.nav_theme)) }
        // Pratinjau menempel di atas area gulir: perubahan terlihat langsung tanpa naik-turun layar.
        stickyHeader {
            val tokens = deriveTokens(base.accent, base.bg, mode)
            Box(Modifier.fillMaxWidth().background(tokens.bg.rgb()).padding(vertical = 4.dp)) {
                // Tombol kembali masuk ke dalam pratinjau (bukan ditumpuk di atasnya) supaya tidak menabrak.
                LivePreview(tokens = tokens, glow = theme.glow, showBack = headerGone, onBack = onUp)
            }
        }

        item { SectionTitle(stringResource(R.string.theme_mode)) }
        item {
            Segmented(
                value = theme.mode,
                options =
                    listOf(
                        Triple(ThemeMode.Dark, stringResource(R.string.theme_mode_dark), ThemeIcons.Moon),
                        Triple(ThemeMode.Light, stringResource(R.string.theme_mode_light), ThemeIcons.Sun),
                        Triple(ThemeMode.Auto, stringResource(R.string.theme_mode_auto), ThemeIcons.Smartphone),
                    ),
                onChange = { m -> model.update { it.copy(mode = m) } },
                label = stringResource(R.string.theme_mode_label),
            )
        }
        if (theme.mode == ThemeMode.Auto) {
            animatedItem {
                Hint(
                    stringResource(
                        R.string.theme_mode_auto_hint,
                        stringResource(if (mode == ResolvedMode.Dark) R.string.theme_now_dark else R.string.theme_now_light),
                    ),
                )
            }
        }

        item { SectionTitle(stringResource(R.string.theme_presets), topGap = true) }
        val cards =
            ThemePresets.map { p ->
                val col = resolveColors(ThemeState(preset = p.id), mode)
                PresetItem(p.id, p.label, deriveTokens(col.accent, col.bg, mode))
            } +
                PresetItem(
                    CUSTOM_PRESET_ID,
                    customLabel,
                    deriveTokens(theme.customAccent, if (mode == ResolvedMode.Light) theme.customBgLight else theme.customBgDark, mode),
                )
        cards.chunked(2).forEach { row ->
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { p ->
                        PresetCard(p, active = theme.preset == p.id, modifier = Modifier.weight(1f)) { model.update { it.copy(preset = p.id) } }
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        item {
            MvButton(
                text = stringResource(R.string.theme_random),
                variant = MvButtonVariant.Secondary,
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                onClick = { model.randomize() },
            )
        }

        if (theme.isCustom) {
            animatedItem { SectionTitle(stringResource(R.string.theme_custom_title), topGap = true) }
            animatedItem { QuickAccentCard(theme.customAccent) { hex -> model.update { it.copy(customAccent = hex) } } }
            animatedItem {
                ColorField(
                    label = stringResource(R.string.theme_accent),
                    value = theme.customAccent,
                    minL = 0.15,
                    maxL = 0.85,
                    onChange = { hex -> model.update { it.copy(customAccent = hex) } },
                )
            }
            animatedItem {
                val limits = bgLimits(mode)
                val light = mode == ResolvedMode.Light
                ColorField(
                    label = stringResource(if (light) R.string.theme_bg_light else R.string.theme_bg_dark),
                    value = clampBg(if (light) theme.customBgLight else theme.customBgDark, mode),
                    minL = limits.minL,
                    maxL = limits.maxL,
                    maxS = limits.maxS,
                    onChange = { hex -> model.update { if (light) it.copy(customBgLight = hex) else it.copy(customBgDark = hex) } },
                )
            }
            animatedItem { Hint(stringResource(R.string.theme_custom_hint)) }
        } else {
            item { Hint(stringResource(R.string.theme_current, base.accent.uppercase(), base.bg.uppercase())) }
        }

        item { SectionTitle(stringResource(R.string.theme_style), topGap = true) }
        item {
            OptionCard(stringResource(R.string.theme_surface)) {
                Segmented(
                    value = theme.surface,
                    options =
                        listOf(
                            Triple(SurfaceStyle.Solid, stringResource(R.string.theme_surface_solid), null),
                            Triple(SurfaceStyle.Kaca, stringResource(R.string.theme_surface_glass), null),
                            Triple(SurfaceStyle.Garis, stringResource(R.string.theme_surface_line), null),
                        ),
                    onChange = { s -> model.update { it.copy(surface = s) } },
                    label = stringResource(R.string.theme_surface),
                )
                Hint(
                    stringResource(
                        when (theme.surface) {
                            SurfaceStyle.Solid -> R.string.theme_surface_solid_hint
                            SurfaceStyle.Kaca -> R.string.theme_surface_glass_hint
                            SurfaceStyle.Garis -> R.string.theme_surface_line_hint
                        },
                    ),
                )
            }
        }
        item {
            OptionCard(stringResource(R.string.theme_radius)) {
                Segmented(
                    value = theme.radius,
                    options =
                        listOf(
                            Triple(RadiusStyle.Tajam, stringResource(R.string.theme_radius_sharp), null),
                            Triple(RadiusStyle.Normal, stringResource(R.string.theme_radius_normal), null),
                            Triple(RadiusStyle.Bulat, stringResource(R.string.theme_radius_round), null),
                        ),
                    onChange = { r -> model.update { it.copy(radius = r) } },
                    label = stringResource(R.string.theme_radius),
                )
            }
        }
        item {
            OptionCard(stringResource(R.string.theme_text_size)) {
                Segmented(
                    value = theme.textScale,
                    options =
                        listOf(
                            Triple(TextScale.Kecil, stringResource(R.string.theme_text_small), null),
                            Triple(TextScale.Normal, stringResource(R.string.theme_text_normal), null),
                            Triple(TextScale.Besar, stringResource(R.string.theme_text_large), null),
                        ),
                    onChange = { t -> model.update { it.copy(textScale = t) } },
                    label = stringResource(R.string.theme_text_size),
                )
            }
        }

        item { SectionTitle(stringResource(R.string.theme_dynamic_group), topGap = true) }
        item {
            SwitchRow(
                icon = ThemeIcons.Sparkles,
                label = stringResource(R.string.theme_dynamic),
                hint = stringResource(R.string.theme_dynamic_hint),
                checked = theme.dynamicAccent,
                onChange = { on -> model.update { it.copy(dynamicAccent = on) } },
            )
        }
        item {
            SwitchRow(
                icon = ThemeIcons.Sunrise,
                label = stringResource(R.string.theme_glow),
                hint = stringResource(R.string.theme_glow_hint),
                checked = theme.glow,
                onChange = { on -> model.update { it.copy(glow = on) } },
            )
        }
        if (theme.glow) {
            animatedItem {
                OptionCard(stringResource(R.string.theme_glow_level)) {
                    Segmented(
                        value = theme.glowLevel,
                        options =
                            listOf(
                                Triple(GlowLevel.Lembut, stringResource(R.string.theme_glow_soft), null),
                                Triple(GlowLevel.Sedang, stringResource(R.string.theme_glow_medium), null),
                                Triple(GlowLevel.Kuat, stringResource(R.string.theme_glow_strong), null),
                            ),
                        onChange = { g -> model.update { it.copy(glowLevel = g) } },
                        label = stringResource(R.string.theme_glow_level),
                    )
                }
            }
        }

        item { SectionTitle(stringResource(R.string.theme_font_group), topGap = true) }
        item { FontCard(ui = fontUi, onChoose = { fontPicker.launch(FONT_MIME_TYPES) }, onReset = { fontModel.reset() }, onPreset = { fontModel.pickPreset(it) }) }

        item { SectionTitle(stringResource(R.string.theme_motion_group), topGap = true) }
        item {
            SwitchRow(
                icon = ThemeIcons.Wind,
                label = stringResource(R.string.theme_motion),
                hint = stringResource(if (ui.reduceMotionLocked) R.string.theme_motion_hint_locked else R.string.theme_motion_hint),
                checked = ui.reduceMotion,
                onChange = { on -> if (!ui.reduceMotionLocked) model.setReduceMotion(on) },
            )
        }

        item {
            val ctx = LocalContext.current
            SwitchRow(
                icon = ThemeIcons.Sparkles,
                label = stringResource(R.string.theme_blur),
                hint = stringResource(R.string.theme_blur_hint),
                checked = MvPerf.blurOn,
                onChange = { on -> MvPerf.setBlurOn(ctx, on) },
            )
        }
        if (MvPerf.blurOn) {
            animatedItem {
                val ctx = LocalContext.current
                OptionCard(stringResource(R.string.theme_blur_quality)) {
                    Segmented(
                        value = MvPerf.quality,
                        options =
                            listOf(
                                Triple(MvBlurQuality.Low, stringResource(R.string.theme_blur_low), null),
                                Triple(MvBlurQuality.High, stringResource(R.string.theme_blur_high), null),
                            ),
                        onChange = { q -> MvPerf.setQuality(ctx, q) },
                        label = stringResource(R.string.theme_blur_quality),
                    )
                }
            }
            item { Hint(stringResource(R.string.theme_blur_quality_hint)) }
        }

        item {
            val ctx = LocalContext.current
            SwitchRow(
                icon = ThemeIcons.Sparkles,
                label = stringResource(R.string.theme_moving_covers),
                hint = stringResource(R.string.theme_moving_covers_hint),
                checked = MvPerf.movingCovers,
                onChange = { on -> MvPerf.setMovingCovers(ctx, on) },
            )
        }
        item {
            val ctx = LocalContext.current
            SwitchRow(
                icon = ThemeIcons.Smartphone,
                label = stringResource(R.string.theme_high_refresh),
                hint = stringResource(R.string.theme_high_refresh_hint),
                checked = MvPerf.highRefresh,
                onChange = { on ->
                    MvPerf.setHighRefresh(ctx, on)
                    // Terapkan langsung tanpa menunggu aplikasi dibuka ulang.
                    generateSequence(ctx) { (it as? android.content.ContextWrapper)?.baseContext }
                        .filterIsInstance<android.app.Activity>()
                        .firstOrNull()
                        ?.let { com.musicverse.app.designsystem.MvRefreshRate.request(it) }
                },
            )
        }

        item { SectionTitle(stringResource(R.string.theme_launch_group), topGap = true) }
        item { Hint(stringResource(R.string.theme_launch_note)) }
        item {
            SwitchRow(
                icon = ThemeIcons.Smartphone,
                label = stringResource(R.string.theme_icon_follow),
                hint = stringResource(R.string.theme_icon_follow_hint),
                checked = ui.iconFollowsTheme,
                onChange = { on -> model.setIconFollowsTheme(on) },
            )
        }

        item {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                BasicText(
                    stringResource(R.string.theme_saved),
                    style = MvTheme.type.bodyMedium.copy(color = c.inkMuted),
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                BasicText(
                    stringResource(R.string.theme_save),
                    style = MvTheme.type.caption.copy(color = c.accent),
                    modifier =
                        Modifier
                            .alpha(mvAnimatedFloat(if (ui.canSave) 1f else 0.4f).value)
                            .heightIn(min = 40.dp)
                            .clip(CircleShape)
                            .selectable(selected = false, enabled = ui.canSave, role = Role.Button, onClick = { model.save() })
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                )
            }
        }
        if (ui.saved.isEmpty()) {
            item { Hint(stringResource(R.string.theme_saved_empty, MAX_SAVED_THEMES)) }
        } else {
            ui.saved.withIndex().toList().chunked(3).forEach { row ->
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { (index, item) ->
                            SavedChip(
                                item = item,
                                index = index,
                                active = encodeTheme(item) == encodeTheme(theme),
                                systemLight = systemLight,
                                modifier = Modifier.weight(1f),
                                onUse = { model.use(item) },
                                onDelete = { model.deleteSaved(index) },
                            )
                        }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }

        item { SectionTitle(stringResource(R.string.theme_share), topGap = true) }
        item {
            OptionCard(null) {
                Hint(stringResource(R.string.theme_share_hint))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    MvButton(
                        text = stringResource(R.string.theme_copy),
                        variant = MvButtonVariant.Secondary,
                        modifier = Modifier.weight(1f),
                        onClick = { model.reportCopy(writeClipboard(context, model.currentCode())) },
                    )
                    MvButton(
                        text = stringResource(R.string.theme_paste),
                        variant = MvButtonVariant.Secondary,
                        modifier = Modifier.weight(1f),
                        onClick = { model.applyCode(readClipboard(context)) },
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    CodeField(
                        value = codeInput,
                        onChange = { codeInput = it },
                        description = stringResource(R.string.theme_code_cd),
                        modifier = Modifier.weight(1f),
                    )
                    MvButton(
                        text = stringResource(R.string.theme_apply),
                        enabled = codeInput.isNotBlank(),
                        onClick = {
                            model.applyCode(codeInput)
                            codeInput = ""
                        },
                    )
                }
            }
        }

        item {
            MvButton(
                text = stringResource(R.string.theme_reset),
                variant = MvButtonVariant.Secondary,
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                onClick = { model.reset() },
            )
        }
    }
}

private class PresetItem(val id: String, val label: String, val tokens: ThemeTokens)

/** Pemilih berkas: banyak pengelola berkas melaporkan font sebagai `octet-stream`, jadi itu ikut diterima; isi tetap diperiksa. */
private val FONT_MIME_TYPES =
    arrayOf(
        "font/ttf",
        "font/otf",
        "font/sfnt",
        "application/x-font-ttf",
        "application/x-font-otf",
        "application/vnd.ms-opentype",
        "application/octet-stream",
    )

private fun fontNoticeText(notice: FontNotice): Int =
    when (notice) {
        FontNotice.Applied -> R.string.theme_font_notice_applied
        FontNotice.Reset -> R.string.theme_font_notice_reset
        FontNotice.NotFont -> R.string.theme_font_notice_not_font
        FontNotice.CollectionFile -> R.string.theme_font_notice_collection
        FontNotice.WebFontFile -> R.string.theme_font_notice_webfont
        FontNotice.TooLarge -> R.string.theme_font_notice_too_large
        FontNotice.Unreadable -> R.string.theme_font_notice_unreadable
        FontNotice.Unloadable -> R.string.theme_font_notice_unloadable
        FontNotice.StorageFailed -> R.string.theme_font_notice_storage
    }

/** Kartu Font: font yang dipakai sekarang, tombol pilih berkas TTF/OTF dan atur ulang ke font bawaan. */
@Composable
private fun FontCard(
    ui: CustomFontUiState,
    onChoose: () -> Unit,
    onReset: () -> Unit,
    onPreset: (FontPreset) -> Unit,
) {
    val c = MvTheme.colors
    val choice = ui.choice
    OptionCard(title = null) {
        BasicText(
            if (choice == null) stringResource(R.string.theme_font_default) else stringResource(R.string.theme_font_using, choice.family),
            style = MvTheme.type.bodyMedium.copy(color = c.ink),
        )
        // Font yang disediakan aplikasi (tanpa perlu berkas sendiri).
        BasicText(stringResource(R.string.theme_font_presets), style = MvTheme.type.caption.copy(color = c.inkMuted))
        FONT_PRESETS.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { preset ->
                    MvChip(
                        text = preset.label,
                        selected = choice != null && choice.family.startsWith(preset.family, ignoreCase = true),
                        onClick = { if (!ui.busy) onPreset(preset) },
                    )
                }
            }
        }
        Hint(stringResource(R.string.theme_font_hint))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MvButton(text = stringResource(R.string.theme_font_choose), onClick = onChoose, enabled = !ui.busy, loading = ui.busy)
            MvButton(
                text = stringResource(R.string.theme_font_reset),
                onClick = onReset,
                variant = MvButtonVariant.Secondary,
                enabled = choice != null && !ui.busy,
            )
        }
    }
}

@Composable
private fun SectionTitle(
    text: String,
    topGap: Boolean = false,
) {
    BasicText(
        text,
        style = MvTheme.type.bodyMedium.copy(color = MvTheme.colors.inkMuted),
        modifier = Modifier.padding(top = if (topGap) 12.dp else 0.dp).semantics { heading() },
    )
}

@Composable
private fun Hint(text: String) {
    BasicText(text, style = MvTheme.type.caption.copy(color = MvTheme.colors.inkMuted), modifier = Modifier.padding(horizontal = 4.dp))
}

@Composable
private fun OptionCard(
    title: String?,
    content: @Composable () -> Unit,
) {
    val c = MvTheme.colors
    val shape = MvTheme.shapes.rowLarge
    Column(
        modifier = Modifier.fillMaxWidth().clip(shape).mvSurface(MvSurfaceRole.Raised, shape).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (title != null) BasicText(title, style = MvTheme.type.body.copy(color = c.ink))
        content()
    }
}

/** Pilihan tunggal berbentuk pil (legacy `Segmented`). */
@Composable
private fun <T> Segmented(
    value: T,
    options: List<Triple<T, String, ImageVector?>>,
    onChange: (T) -> Unit,
    label: String,
) {
    val c = MvTheme.colors
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(CircleShape)
                .background(c.inkMuted.copy(alpha = 0.14f), CircleShape)
                .padding(4.dp)
                .semantics { contentDescription = label },
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEach { (id, text, icon) ->
            val active = value == id
            val source = remember { MutableInteractionSource() }
            val onAccent = if (c.accent.luminance() > 0.5f) Color.Black else Color.White
            Row(
                modifier =
                    Modifier
                        .weight(1f)
                        .heightIn(min = 36.dp)
                        .mvPressScale(source)
                        .clip(CircleShape)
                        .background(mvAnimatedColor(if (active) c.accent else c.accent.copy(alpha = 0f)).value, CircleShape)
                        .mvFocusRing(source, CircleShape)
                        .selectable(selected = active, interactionSource = source, indication = null, role = Role.RadioButton, onClick = { onChange(id) })
                        .padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (icon != null) {
                    MvIcon(icon, contentDescription = null, tint = mvAnimatedColor(if (active) onAccent else c.inkMuted).value, size = 16.dp)
                    Spacer(Modifier.width(6.dp))
                }
                BasicText(
                    text,
                    style = MvTheme.type.caption.copy(color = if (active) onAccent else c.inkMuted),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun SwitchRow(
    icon: ImageVector,
    label: String,
    hint: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    val c = MvTheme.colors
    val shape = MvTheme.shapes.rowLarge
    val source = remember { MutableInteractionSource() }
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .mvPressScale(source)
                .heightIn(min = MvTheme.dims.touch)
                .clip(shape)
                .mvSurface(MvSurfaceRole.Raised, shape)
                .mvFocusRing(source, shape)
                .toggleable(value = checked, interactionSource = source, indication = null, role = Role.Switch, onValueChange = onChange)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MvIcon(icon, contentDescription = null, tint = c.accent, size = MvTheme.dims.iconLarge)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            BasicText(label, style = MvTheme.type.bodyMedium.copy(color = c.ink))
            BasicText(hint, style = MvTheme.type.caption.copy(color = c.inkMuted))
        }
        val onAccent = if (c.accent.luminance() > 0.5f) Color.Black else Color.White
        Box(
            Modifier
                .size(width = 40.dp, height = 24.dp)
                .clip(CircleShape)
                .background(mvAnimatedColor(if (checked) c.accent else c.inkMuted.copy(alpha = 0.3f)).value, CircleShape),
            contentAlignment = Alignment.CenterStart,
        ) {
            // Kenop menggeser (40 - 2*2 - 20 = 16 dp) dan warnanya berganti halus.
            val thumbX by mvAnimatedDp(if (checked) 16.dp else 0.dp, "toggle-thumb", durationMs = 180)
            Box(
                Modifier
                    .padding(2.dp)
                    .offset(x = thumbX)
                    .size(20.dp)
                    .background(mvAnimatedColor(if (checked) onAccent else c.inkMuted).value, CircleShape),
            )
        }
    }
}

/** Kartu tema: layar mini berwarna dari token tema itu sendiri (bukan tema yang sedang aktif). */
@Composable
private fun PresetCard(
    item: PresetItem,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val t = item.tokens
    val shape = RoundedCornerShape(12.dp)
    val source = remember { MutableInteractionSource() }
    Column(
        modifier =
            modifier
                .mvPressScale(source)
                .clip(shape)
                .background(t.bg.rgb(), shape)
                .border(BorderStroke(2.dp, if (active) t.accent.rgb() else t.veil.rgb(0.14f)), shape)
                .mvFocusRing(source, shape)
                .selectable(selected = active, interactionSource = source, indication = null, role = Role.RadioButton, onClick = onClick)
                .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(16.dp).background(t.accent.rgb(), RoundedCornerShape(5.dp)))
            Box(Modifier.weight(1f).height(6.dp).background(t.inkMuted.rgb(), CircleShape))
            Box(Modifier.width(16.dp).height(6.dp).background(t.inkFaint.rgb(), CircleShape))
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(Modifier.fillMaxWidth().height(20.dp).background(t.card.rgb(), RoundedCornerShape(6.dp)))
            Box(Modifier.fillMaxWidth().height(20.dp).background(t.raised.rgb(), RoundedCornerShape(6.dp)))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(item.label, style = MvTheme.type.caption.copy(color = t.ink.rgb()), modifier = Modifier.weight(1f), maxLines = 1)
            MvFade(visible = active) {
                Box(Modifier.size(16.dp).background(t.accent.rgb(), CircleShape), contentAlignment = Alignment.Center) {
                    MvIcon(ThemeIcons.Check, contentDescription = null, tint = t.onAccent.rgb(), size = 12.dp)
                }
            }
            MvFade(visible = !active) {
                Box(Modifier.width(24.dp).height(8.dp).background(t.accent.rgb(), CircleShape))
            }
        }
    }
}

@Composable
private fun SavedChip(
    item: ThemeState,
    index: Int,
    active: Boolean,
    systemLight: Boolean,
    modifier: Modifier = Modifier,
    onUse: () -> Unit,
    onDelete: () -> Unit,
) {
    val c = MvTheme.colors
    val m = resolveMode(item, systemLight)
    val col = resolveColors(item, m)
    val t = deriveTokens(col.accent, col.bg, m)
    val shape = RoundedCornerShape(12.dp)
    val use = stringResource(R.string.theme_saved_use, index + 1)
    val delete = stringResource(R.string.theme_saved_delete, index + 1)
    Box(modifier) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .clip(shape)
                    .background(t.bg.rgb(), shape)
                    .border(BorderStroke(2.dp, if (active) t.accent.rgb() else t.veil.rgb(0.14f)), shape)
                    .selectable(selected = active, role = Role.Button, onClick = onUse)
                    .semantics { contentDescription = use }
                    .padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Box(Modifier.size(12.dp).background(t.accent.rgb(), CircleShape))
            Box(Modifier.weight(1f).height(8.dp).background(t.raised.rgb(), CircleShape))
        }
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .size(32.dp)
                .selectable(selected = false, role = Role.Button, onClick = onDelete)
                .semantics { contentDescription = delete },
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(20.dp).background(c.raised, CircleShape), contentAlignment = Alignment.Center) {
                MvIcon(ThemeIcons.X, contentDescription = null, tint = c.inkMuted, size = 12.dp)
            }
        }
    }
}

@Composable
private fun QuickAccentCard(
    current: String,
    onPick: (String) -> Unit,
) {
    val c = MvTheme.colors
    OptionCard(stringResource(R.string.theme_quick_accent)) {
        QuickAccents.chunked(6).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                row.forEach { hex ->
                    val selected = current.equals(hex, ignoreCase = true)
                    val label = stringResource(R.string.theme_quick_accent_cd, hex)
                    Box(
                        Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .selectable(selected = selected, role = Role.RadioButton, onClick = { onPick(hex) })
                            .semantics { contentDescription = label }
                            .padding(3.dp)
                            .border(BorderStroke(2.dp, mvAnimatedColor(if (selected) c.ink else c.inkMuted.copy(alpha = 0.3f)).value), CircleShape)
                            .padding(3.dp)
                            .background(pack(hexToRgb(hex)).rgb(), CircleShape),
                    )
                }
            }
        }
    }
}

/** Pemilih warna sendiri: tiga slider HSL + kode hex (legacy `ColorField`; `input type=color` tidak dipakai). */
@Composable
private fun ColorField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    minL: Double = 0.0,
    maxL: Double = 1.0,
    maxS: Double = 1.0,
) {
    val c = MvTheme.colors
    val hsl = rgbToHsl(hexToRgb(value))
    // Warna tak berkromatik (abu-abu) kehilangan hue; jaga hue terakhir supaya slider tidak melompat ke merah.
    var hue by remember { mutableStateOf(hsl.h) }
    val chromatic = hsl.s > 0.02 && hsl.l > 0.02 && hsl.l < 0.98
    LaunchedEffect(hsl.h, chromatic) { if (chromatic) hue = hsl.h }
    fun commit(
        h: Double,
        s: Double,
        l: Double,
    ) = onChange(rgbToHex(hslToRgb(Hsl(h, s.coerceIn(0.0, maxS), l.coerceIn(minL, maxL)))).uppercase())

    OptionCard(null) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(36.dp).clip(CircleShape).background(pack(hexToRgb(value)).rgb(), CircleShape).border(BorderStroke(1.dp, c.inkMuted.copy(alpha = 0.3f)), CircleShape))
            BasicText(label, style = MvTheme.type.bodyMedium.copy(color = c.ink), modifier = Modifier.weight(1f))
            HexField(value = value, description = stringResource(R.string.theme_hex_cd, label), onCommit = onChange)
        }
        ThemeSlider(
            name = stringResource(R.string.theme_hue),
            value = hue,
            min = 0.0,
            max = 1.0,
            track = (0..6).map { hslColor(it / 6.0, 1.0, 0.5) },
            onChange = {
                hue = it
                commit(it, hsl.s, hsl.l)
            },
        )
        ThemeSlider(
            name = stringResource(R.string.theme_saturation),
            value = hsl.s,
            min = 0.0,
            max = maxS,
            track = listOf(hslColor(hue, 0.0, hsl.l), hslColor(hue, maxS, hsl.l)),
            onChange = { commit(hue, it, hsl.l) },
        )
        ThemeSlider(
            name = stringResource(R.string.theme_lightness),
            value = hsl.l,
            min = minL,
            max = maxL,
            track = listOf(hslColor(hue, hsl.s, minL), hslColor(hue, hsl.s, maxL)),
            onChange = { commit(hue, hsl.s, it) },
        )
    }
}

@Composable
private fun HexField(
    value: String,
    description: String,
    onCommit: (String) -> Unit,
) {
    val c = MvTheme.colors
    var text by remember(value) { mutableStateOf(value.uppercase()) }
    BasicTextField(
        value = text,
        onValueChange = { raw ->
            val withHash = if (raw.startsWith("#")) raw else "#$raw"
            text = withHash.take(7).uppercase()
            if (HexPattern.matches(withHash)) onCommit(withHash.uppercase())
        },
        singleLine = true,
        textStyle = MvTheme.type.caption.copy(color = c.ink, fontFamily = FontFamily.Monospace, textAlign = TextAlign.Center),
        cursorBrush = SolidColor(c.accent),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
        modifier =
            Modifier
                .width(96.dp)
                .heightIn(min = 40.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(c.inkMuted.copy(alpha = 0.14f), RoundedCornerShape(8.dp))
                .padding(horizontal = 8.dp, vertical = 10.dp)
                .semantics { contentDescription = description },
    )
}

@Composable
private fun CodeField(
    value: String,
    onChange: (String) -> Unit,
    description: String,
    modifier: Modifier = Modifier,
) {
    val c = MvTheme.colors
    Box(
        modifier =
            modifier
                .heightIn(min = 44.dp)
                .clip(CircleShape)
                .background(c.inkMuted.copy(alpha = 0.14f), CircleShape)
                .padding(horizontal = 16.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.isEmpty()) BasicText("MVT1....", style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = c.inkMuted.copy(alpha = 0.6f)))
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = c.ink),
            cursorBrush = SolidColor(c.accent),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = description },
        )
    }
}

/** Slider horizontal: ketuk atau seret; dapat dioperasikan aksesibilitas (`setProgress`). Nilai [min]..[max]. */
@Composable
private fun ThemeSlider(
    name: String,
    value: Double,
    min: Double,
    max: Double,
    track: List<Color>,
    onChange: (Double) -> Unit,
) {
    val c = MvTheme.colors
    val span = (max - min).coerceAtLeast(1e-6)
    val fraction = ((value - min) / span).coerceIn(0.0, 1.0).toFloat()
    val latest by rememberUpdatedState(onChange)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        BasicText(name, style = MvTheme.type.caption.copy(color = c.inkMuted), modifier = Modifier.width(72.dp))
        BoxWithConstraints(
            Modifier
                .weight(1f)
                .height(40.dp)
                .semantics {
                    contentDescription = name
                    role = Role.Button
                    progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
                    setProgress { target ->
                        latest(min + span * target.coerceIn(0f, 1f))
                        true
                    }
                }.pointerInput(min, max) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        fun at(x: Float) = min + span * (x / w).coerceIn(0f, 1f)
                        latest(at(down.position.x))
                        drag(down.id) { change ->
                            latest(at(change.position.x))
                            change.consume()
                        }
                    }
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            val thumb = 24.dp
            Box(Modifier.fillMaxWidth().height(12.dp).clip(CircleShape).background(Brush.horizontalGradient(if (track.size >= 2) track else listOf(track.first(), track.first()))))
            Box(
                Modifier
                    .offset { IntOffset(((maxWidth - thumb).toPx() * fraction).toInt(), 0) }
                    .size(thumb)
                    .background(Color.White, CircleShape)
                    .border(BorderStroke(2.dp, Color.Black.copy(alpha = 0.35f)), CircleShape),
            )
        }
    }
}

/** Pratinjau langsung (ringkas): layar mini yang dicat dari token tema yang SEDANG diatur, bukan tema aktif aplikasi. */
@Composable
private fun LivePreview(
    tokens: ThemeTokens,
    glow: Boolean,
    showBack: Boolean = false,
    onBack: () -> Unit = {},
) {
    val t = tokens
    val shape = RoundedCornerShape(14.dp)
    val backLabel = stringResource(R.string.nav_back_to, stringResource(R.string.nav_settings))
    val description = stringResource(R.string.theme_preview_cd)
    val rows =
        listOf(
            Triple(stringResource(R.string.theme_preview_now), stringResource(R.string.theme_preview_artist_a), true),
            Triple(stringResource(R.string.theme_preview_second), stringResource(R.string.theme_preview_artist_b), false),
        )
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(t.bg.rgb(), shape)
                .then(if (glow) Modifier.background(Brush.verticalGradient(listOf(t.accent.rgb(0.24f), Color.Transparent), endY = 160f), shape) else Modifier)
                .border(BorderStroke(1.dp, t.veil.rgb(0.1f)), shape)
                .padding(8.dp)
                .semantics { contentDescription = description },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.animation.AnimatedVisibility(
                visible = showBack,
                enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.expandHorizontally(),
                exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.shrinkHorizontally(),
            ) {
                val source = remember { MutableInteractionSource() }
                Box(
                    Modifier
                        .mvPressScale(source)
                        .size(28.dp)
                        .background(t.raised.rgb(), CircleShape)
                        .mvClickable(source, true, onBack)
                        .semantics { contentDescription = backLabel },
                    contentAlignment = Alignment.Center,
                ) {
                    MvIcon(com.musicverse.app.ui.search.SearchIcons.ArrowLeft, contentDescription = null, tint = t.ink.rgb(), size = 16.dp)
                }
            }
            BasicText(stringResource(R.string.theme_preview_title), style = TextStyle(color = t.ink.rgb(), fontSize = 14.sp), modifier = Modifier.padding(end = 4.dp))
            PreviewChip(stringResource(R.string.theme_preview_chip_all), t.accent.rgb(), t.onAccent.rgb())
            PreviewChip(stringResource(R.string.theme_preview_chip_liked), t.raised.rgb(), t.ink.rgb())
        }
        rows.forEach { (title, artist, now) ->
            Row(
                Modifier.fillMaxWidth().background(t.card.rgb(), RoundedCornerShape(8.dp)).padding(6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(24.dp)
                        .background(if (now) Brush.linearGradient(listOf(t.accent.rgb(), t.accentDeep.rgb())) else SolidColor(t.raised.rgb()), RoundedCornerShape(6.dp)),
                )
                Column(Modifier.weight(1f)) {
                    BasicText(title, style = TextStyle(color = if (now) t.accent.rgb() else t.ink.rgb(), fontSize = 11.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    BasicText(artist, style = TextStyle(color = t.inkMuted.rgb(), fontSize = 10.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                BasicText("3:24", style = TextStyle(color = t.inkFaint.rgb(), fontSize = 10.sp))
            }
        }
        Column(Modifier.fillMaxWidth().background(t.raised.rgb(), RoundedCornerShape(8.dp)).padding(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(24.dp).background(t.accent.rgb(0.3f), RoundedCornerShape(6.dp)))
                BasicText(stringResource(R.string.theme_preview_now), style = TextStyle(color = t.ink.rgb(), fontSize = 11.sp), modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Box(Modifier.size(24.dp).background(t.ink.rgb(), CircleShape))
            }
            Box(Modifier.fillMaxWidth().height(2.dp).background(t.veil.rgb(0.15f), CircleShape)) {
                Box(Modifier.fillMaxWidth(0.4f).height(2.dp).background(t.accent.rgb(), CircleShape))
            }
        }
        Row(
            Modifier.fillMaxWidth().background(t.card.rgb(), CircleShape).border(BorderStroke(1.dp, t.veil.rgb(0.1f)), CircleShape).padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceAround,
        ) {
            listOf(ShellIcons.Download, ShellIcons.ListMusic, ShellIcons.Palette).forEachIndexed { i, icon ->
                MvIcon(icon, contentDescription = null, tint = if (i == 0) t.accent.rgb() else t.inkMuted.rgb(), size = 14.dp)
            }
        }
    }
}

@Composable
private fun PreviewChip(
    text: String,
    bg: Color,
    fg: Color,
) {
    BasicText(
        text,
        style = TextStyle(color = fg, fontSize = 10.sp),
        modifier = Modifier.background(bg, CircleShape).padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

/** Item daftar yang muncul karena kondisi (mis. pilihan kustom): memudar masuk + naik tipis, dimainkan sekali saat dipasang. */
private fun androidx.compose.foundation.lazy.LazyListScope.animatedItem(content: @Composable () -> Unit) {
    item { androidx.compose.foundation.layout.Box(Modifier.mvIn(0)) { content() } }
}
