package com.musicverse.app.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import com.musicverse.app.ui.home.MvHeroPlaylistCard
import com.musicverse.app.ui.home.MvMoodTile
import com.musicverse.app.ui.home.MvShelfCard
import com.musicverse.app.ui.player.MvMiniBubble
import com.musicverse.app.ui.player.MvMiniPlayer
import com.musicverse.app.ui.player.MvPlayerControls
import com.musicverse.app.ui.player.MvSeekBar
import com.musicverse.app.ui.player.PlayerControlSize
import com.musicverse.shared.designsystem.GlowLevel
import com.musicverse.shared.designsystem.RadiusStyle
import com.musicverse.shared.designsystem.ResolvedMode
import com.musicverse.shared.designsystem.Rgb8
import com.musicverse.shared.designsystem.SurfaceStyle
import com.musicverse.shared.designsystem.TextScale
import com.musicverse.shared.designsystem.ThemeMode
import com.musicverse.shared.designsystem.ThemePresets
import com.musicverse.shared.designsystem.ThemeSettings
import com.musicverse.shared.designsystem.contrastRatio
import com.musicverse.shared.domain.player.RepeatMode

/**
 * Galeri design system (Fase 19.3): semua token dan komponen dalam satu layar, dengan kontrol untuk mengganti tema,
 * permukaan, sudut, skala UI, cahaya latar, dan kurangi-gerakan. Dipakai sebagai alat uji visual di perangkat
 * (tiga skala, gelap/terang, 16 preset) dan sebagai contoh pemakaian. Pasang di puncak pohon; ia memasang
 * [MvTheme]-nya sendiri.
 */
@Composable
fun DesignSystemGallery() {
    var settings by remember { mutableStateOf(ThemeSettings()) }
    var reduceMotion by remember { mutableStateOf(false) }
    val systemReduce = rememberSystemReduceMotion()
    val fonts = rememberMvFonts()
    MvTheme(settings = settings, reduceMotion = reduceMotion || systemReduce, fonts = fonts) {
        MvOverlayHost { GalleryBody(settings, { settings = it }, reduceMotion, { reduceMotion = it }) }
    }
}

@Composable
private fun GalleryBody(
    settings: ThemeSettings,
    onSettings: (ThemeSettings) -> Unit,
    reduceMotion: Boolean,
    onReduceMotion: (Boolean) -> Unit,
) {
    val c = MvTheme.colors
    val mode = if (c.isDark) ResolvedMode.Dark else ResolvedMode.Light
    val glowModifier = if (settings.glow) Modifier.mvGlow(settings.glowLevel.alpha(mode)) else Modifier
    Box(Modifier.fillMaxSize().background(c.bg).then(glowModifier)) {
        Column(
            modifier =
                Modifier
                    .systemBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = MvTheme.dims.gutter, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            BasicText("Design system", style = MvTheme.type.pageTitle.copy(color = c.ink))
            ThemeControls(settings, onSettings, reduceMotion, onReduceMotion)
            ColorSection()
            TypographySection()
            ButtonSection()
            RowSection()
            StateSection()
            FeatureSection()
            OverlaySection()
            DarkScopeSection()
        }
    }
}

@Composable
private fun <T> ChipGroup(label: String, options: List<T>, selected: T, text: (T) -> String, onSelect: (T) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        BasicText(label, style = MvTheme.type.label.copy(color = MvTheme.colors.inkMuted))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { option ->
                MvChip(text(option), selected = option == selected, onClick = { onSelect(option) })
            }
        }
    }
}

@Composable
private fun ThemeControls(
    s: ThemeSettings,
    set: (ThemeSettings) -> Unit,
    reduceMotion: Boolean,
    onReduceMotion: (Boolean) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        MvSectionHeader("Theme", subtitle = "Change it here; every section below follows.", withAccentLine = true)
        val modeText = mapOf(ThemeMode.Dark to "Dark", ThemeMode.Light to "Light", ThemeMode.Auto to "Auto")
        ChipGroup("Mode", ThemeMode.entries, s.mode, { modeText.getValue(it) }) { set(s.copy(mode = it)) }
        val presetIds = ThemePresets.map { it.id }
        ChipGroup("Preset", presetIds, s.preset, { id -> ThemePresets.first { it.id == id }.label }) {
            set(s.copy(preset = it))
        }
        val surfaceText =
            mapOf(SurfaceStyle.Solid to "Solid", SurfaceStyle.Glass to "Glass", SurfaceStyle.Outline to "Outline")
        ChipGroup("Surface", SurfaceStyle.entries, s.surface, { surfaceText.getValue(it) }) {
            set(s.copy(surface = it))
        }
        val radiusText =
            mapOf(RadiusStyle.Sharp to "Sharp", RadiusStyle.Normal to "Normal", RadiusStyle.Round to "Round")
        ChipGroup("Corners", RadiusStyle.entries, s.radius, { radiusText.getValue(it) }) { set(s.copy(radius = it)) }
        val scaleText = mapOf(TextScale.Small to "Small", TextScale.Normal to "Normal", TextScale.Large to "Large")
        ChipGroup("UI size", TextScale.entries, s.textScale, { scaleText.getValue(it) }) {
            set(s.copy(textScale = it))
        }
        val glowOptions = listOf<GlowLevel?>(null) + GlowLevel.entries
        val glowText = mapOf(GlowLevel.Soft to "Soft", GlowLevel.Medium to "Medium", GlowLevel.Strong to "Strong")
        ChipGroup(
            label = "Glow",
            options = glowOptions,
            selected = if (s.glow) s.glowLevel else null,
            text = { if (it == null) "Off" else glowText.getValue(it) },
        ) { choice -> set(if (choice == null) s.copy(glow = false) else s.copy(glow = true, glowLevel = choice)) }
        ChipGroup("Reduce motion", listOf(false, true), reduceMotion, { if (it) "On" else "Off" }, onReduceMotion)
        val touch = MvTheme.dims.touch.value
        val physical = touch * s.textScale.factor
        BasicText(
            "Touch target: ${"%.1f".format(touch)} dp scaled = ${"%.1f".format(physical)} dp physical (must be ≥ 44).",
            style = MvTheme.type.caption.copy(color = MvTheme.colors.inkFaint),
        )
    }
}

private fun Color.toRgb8(): Rgb8 {
    val argb = toArgb()
    return Rgb8((argb shr 16) and 255, (argb shr 8) and 255, argb and 255)
}

@Composable
private fun ColorSection() {
    val c = MvTheme.colors
    val bg = c.bg.toRgb8()
    val swatches =
        listOf(
            Triple("bg", c.bg, null),
            Triple("card", c.card, null),
            Triple("raised", c.raised, null),
            Triple("raised-hover", c.raisedHover, null),
            Triple("ink", c.ink, contrastRatio(c.ink.toRgb8(), bg)),
            Triple("ink-muted", c.inkMuted, contrastRatio(c.inkMuted.toRgb8(), bg)),
            Triple("ink-faint", c.inkFaint, contrastRatio(c.inkFaint.toRgb8(), bg)),
            Triple("accent", c.accent, contrastRatio(c.accent.toRgb8(), bg)),
            Triple("accent-soft", c.accentSoft, null),
            Triple("accent-deep", c.accentDeep, null),
            Triple("coral", c.coral, contrastRatio(c.coral.toRgb8(), bg)),
            Triple("danger", c.danger, contrastRatio(c.danger.toRgb8(), bg)),
        )
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        MvSectionHeader("Colors")
        swatches.chunked(3).forEach { rowItems ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                rowItems.forEach { (name, color, ratio) ->
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(40.dp)
                                .clip(MvTheme.shapes.thumb)
                                .background(color)
                                .mvSurface(MvSurfaceRole.Raised, MvTheme.shapes.thumb),
                        )
                        BasicText(name, style = MvTheme.type.label.copy(color = c.ink))
                        val note = if (ratio == null) "" else " · ${"%.1f".format(ratio)}:1"
                        BasicText(color.toRgb8().toHex() + note, style = MvTheme.type.caption.copy(color = c.inkMuted))
                    }
                }
            }
        }
    }
}

@Composable
private fun TypographySection() {
    val c = MvTheme.colors
    val t = MvTheme.type
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        MvSectionHeader("Typography")
        BasicText("Page title", style = t.pageTitle.copy(color = c.ink))
        BasicText("Home section title", style = t.homeSection.copy(color = c.ink))
        BasicText("General section title", style = t.sectionTitle.copy(color = c.ink))
        BasicText("Card title", style = t.cardTitle.copy(color = c.ink))
        BasicText("Song row title", style = t.rowTitle.copy(color = c.ink))
        BasicText("Body text: a sample sentence to check readability.", style = t.body.copy(color = c.ink))
        BasicText("Small caption and secondary text", style = t.caption.copy(color = c.inkMuted))
        BasicText("LABEL 11 SP", style = t.label.copy(color = c.inkFaint))
    }
}

@Composable
private fun ButtonSection() {
    var chip by remember { mutableStateOf(0) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        MvSectionHeader("Buttons and controls")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MvButton("Play", onClick = {}, leadingIcon = MvIcons.Play)
            MvButton("Cancel", onClick = {}, variant = MvButtonVariant.Secondary)
            MvButton("Delete", onClick = {}, variant = MvButtonVariant.Danger)
        }
        MvButton("Search songs", onClick = {}, large = true, modifier = Modifier.fillMaxWidth())
        MvButton("Disabled", onClick = {}, enabled = false)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            MvRoundAction(MvIcons.Heart, "Like", onClick = {})
            MvRoundAction(MvIcons.Trash, "Delete", onClick = {}, danger = true)
            MvRoundAction(MvIcons.Play, "Play", onClick = {}, primary = true)
            MvIconButton(MvIcons.MoreHorizontal, "More options", onClick = {})
            MvIconButton(MvIcons.Close, "Close", onClick = {}, enabled = false)
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Song", "Artist", "Album").forEachIndexed { i, label ->
                MvChip(label, selected = chip == i, onClick = { chip = i })
            }
        }
    }
}

@Composable
private fun RowSection() {
    var selected by remember { mutableStateOf(1) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        MvSectionHeader("Song rows", withAccentLine = true, subtitle = "Tap to select; three-dot icon = actions.")
        Column(Modifier.mvSurface(MvSurfaceRole.Card, MvTheme.shapes.surface).padding(4.dp)) {
            val rows =
                listOf(
                    GalleryRow("Regular title", "Artist A"),
                    GalleryRow("Now playing", "Artist B", active = true),
                    GalleryRow("Playback failed", "Artist C", failed = true),
                    GalleryRow("A very long title that has to be cut off at the end of the line", "Artist with a long name"),
                )
            rows.forEachIndexed { i, row ->
                MvTrackRow(
                    title = row.title,
                    artist = row.artist,
                    onClick = { selected = i },
                    rank = i + 1,
                    durationText = "3:${20 + i}",
                    active = row.active,
                    failed = row.failed,
                    selected = selected == i,
                    trailing = { MvIconButton(MvIcons.MoreHorizontal, "Menu for ${row.title}", onClick = {}) },
                )
            }
        }
    }
}

private data class GalleryRow(
    val title: String,
    val artist: String,
    val active: Boolean = false,
    val failed: Boolean = false,
)

@Composable
private fun StateSection() {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        MvSectionHeader("Status")
        MvEmptyState(
            icon = MvIcons.Music,
            title = "No songs yet",
            description = "Add songs from Search and they will show up here.",
            action = { MvButton("Search songs", onClick = {}, leadingIcon = MvIcons.Search) },
        )
        MvEmptyState(
            icon = MvIcons.Close,
            title = "Failed to load",
            description = "Check your connection and try again.",
            isError = true,
            compact = true,
            action = { MvButton("Try again", onClick = {}, variant = MvButtonVariant.Secondary) },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            MvSkeleton(Modifier.size(48.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MvSkeleton(Modifier.fillMaxWidth(0.6f).height(12.dp), shape = MvTheme.shapes.control)
                MvSkeleton(Modifier.fillMaxWidth(0.4f).height(12.dp), shape = MvTheme.shapes.control)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MvCoverArt(size = 72.dp)
            MvCoverArt(size = 72.dp, round = true)
            MvCoverArt(size = 72.dp, shape = MvTheme.shapes.leaf(24.dp, 6.dp))
        }
    }
}

@Composable
private fun OverlaySection() {
    var dialog by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        MvSectionHeader("Sheets and dialogs")
        MvSheetSurface {
            MvSheetAction("Play next", onClick = {}, icon = MvIcons.Play, hint = "Add to queue")
            MvSheetAction("Like", onClick = {}, icon = MvIcons.Heart)
            MvSheetAction("Remove from playlist", onClick = {}, icon = MvIcons.Trash, danger = true)
            MvSheetAction("Unavailable", onClick = {}, icon = MvIcons.Close, enabled = false)
        }
        MvButton("Show confirmation dialog", onClick = { dialog = true }, variant = MvButtonVariant.Secondary)
        val overlays = LocalMvOverlays.current
        MvButton(
            "Open sheet (overlay host)",
            onClick = {
                overlays.showSheet(title = "Song menu") { dismiss ->
                    MvSheetAction("Restart from the beginning", onClick = dismiss, icon = MvIcons.Play)
                    MvSheetAction("Like", onClick = dismiss, icon = MvIcons.Heart)
                    MvSheetAction(
                        "Second sheet (stacked)",
                        onClick = {
                            overlays.showSheet(title = "Second sheet") { inner ->
                                MvSheetAction("Close", onClick = inner, icon = MvIcons.Close)
                            }
                        },
                        icon = MvIcons.MoreHorizontal,
                    )
                }
            },
            variant = MvButtonVariant.Secondary,
        )
    }
    if (dialog) {
        MvConfirmDialog(
            title = "Delete playlist?",
            message = "The playlist and its contents will be removed from this device.",
            confirmText = "Delete",
            dismissText = "Cancel",
            onConfirm = { dialog = false },
            onDismiss = { dialog = false },
        )
    }
}

@Composable
private fun FeatureSection() {
    var playing by remember { mutableStateOf(true) }
    var shuffle by remember { mutableStateOf(false) }
    var repeat by remember { mutableStateOf(RepeatMode.Off) }
    var positionMs by remember { mutableLongStateOf(101_000L) }
    val durationMs = 245_000L
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        MvSectionHeader(
            "Feature components",
            subtitle = "Home cards, player controls, mini player.",
            withAccentLine = true,
        )
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MvShelfCard("A playlist title long enough to wrap onto two lines", "Subtitle", onClick = {})
            MvShelfCard("Artist name", "Artist", onClick = {}, round = true)
        }
        MvHeroPlaylistCard("Trending community playlists", "From the community", "Play", onClick = {}, onPlay = {})
        MvMoodTile("Chill", "Calm music", Color(0xFF3B82F6), Color(0xFF8B5CF6), onClick = {})
        MvPlayerControls(
            isPlaying = playing,
            isLoading = false,
            shuffle = shuffle,
            repeat = repeat,
            onPrevious = { positionMs = 0L },
            onPlayPause = { playing = !playing },
            onNext = { positionMs = 0L },
            onShuffle = { shuffle = !shuffle },
            onRepeat = { repeat = repeat.next() },
            size = PlayerControlSize.Lg,
        )
        MvSeekBar(positionMs, durationMs, onSeek = { positionMs = it })
        MvMiniPlayer(
            title = "Song title",
            artist = "Artist",
            isPlaying = playing,
            isLoading = false,
            onOpen = {},
            onPlayPause = { playing = !playing },
            onNext = {},
            lyricLine = com.musicverse.app.ui.player.MiniLyric.Text("The lyric line currently playing"),
        )
        MvMiniBubble(progress = positionMs.toFloat() / durationMs, title = "Song title", onExpandClick = {})
    }
}

@Composable
private fun DarkScopeSection() {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        MvSectionHeader("Always-dark area", subtitle = "Used by the full player; the surface stays solid.")
        MvDarkScope {
            val c = MvTheme.colors
            Column(
                Modifier.fillMaxWidth().clip(MvTheme.shapes.card).background(c.bg).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                BasicText("Song title in the player", style = MvTheme.type.pageTitle.copy(color = c.ink))
                BasicText("Artist", style = MvTheme.type.body.copy(color = c.inkMuted))
                MvRoundAction(MvIcons.Play, "Play", onClick = {}, primary = true)
            }
        }
    }
}
