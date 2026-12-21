@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.musicverse.app.ui.recap

import com.musicverse.app.designsystem.collectAsStateCached
import kotlinx.coroutines.launch
import com.musicverse.app.designsystem.mvAnimatedColor
import android.content.Intent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvButton
import com.musicverse.app.designsystem.MvButtonVariant
import com.musicverse.app.designsystem.MvChip
import com.musicverse.app.designsystem.MvCoverArt
import com.musicverse.app.designsystem.MvEmptyState
import com.musicverse.app.designsystem.MvIcons
import com.musicverse.app.designsystem.MvSectionHeader
import com.musicverse.app.designsystem.MvSurfaceRole
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.MvTrackRow
import com.musicverse.app.designsystem.mvClickable
import com.musicverse.app.designsystem.mvItem
import com.musicverse.app.designsystem.mvSurface
import com.musicverse.app.shell.MvBackGlass
import com.musicverse.app.shell.titleRes
import com.musicverse.app.ui.image.CoverImage
import com.musicverse.app.ui.player.PlayerIcons
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.history.RECAP_HEATMAP_WEEKS
import com.musicverse.shared.history.RecapPeriod
import com.musicverse.shared.history.RecapPersona
import com.musicverse.shared.history.RecapStats
import com.musicverse.shared.history.computeRecap
import com.musicverse.shared.navigation.AppRoute
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Aksi yang dibutuhkan halaman Rekap dari shell/pemutar. */
class RecapActions(
    val up: () -> Unit,
    val playTracks: (List<Track>, Int) -> Unit,
    /** Simpan "baru kutemukan" jadi playlist (nama, lagu); bawaan = gagal. */
    val saveDiscoveries: suspend (String, List<Track>) -> com.musicverse.shared.history.DiscoverySaveResult =
        { _, _ -> com.musicverse.shared.history.DiscoverySaveResult.Failed },
)

private const val DAY_MS = 86_400_000L

/**
 * Rekap dengar (`/history/recap`): ringkasan kebiasaan mendengar dari log pemutaran, bisa dipilih per rentang
 * (7 hari, 30 hari, 1 tahun, semua). Isi: kartu utama (total putaran, perbandingan dengan rentang sebelumnya, waktu
 * dengar, hari aktif, beruntun), tipe pendengar, empat angka ringkas, artis dan lagu teratas, jam dan hari favorit,
 * peta panas 12 minggu, sorotan (lagu diputar berulang, penemuan baru), dan tombol bagikan.
 */
@Composable
fun RecapScreen(
    model: RecapModel,
    contentPadding: PaddingValues,
    actions: RecapActions,
    modifier: Modifier = Modifier,
) {
    val gutter = contentPadding.calculateStartPadding(LayoutDirection.Ltr)
    val listState = remember { LazyListState() }
    val log by model.entries.collectAsStateCached("recap.entries", emptyList())
    var periodName by com.musicverse.app.session.rememberPersistedText("recap.period") { RecapPeriod.Month.name }
    val period = RecapPeriod.entries.firstOrNull { it.name == periodName } ?: RecapPeriod.Month

    val zone = remember { TimeZone.getDefault() }
    val stats =
        remember(log, period) {
            computeRecap(log, period, System.currentTimeMillis()) { t -> zone.getOffset(t).toLong() }
        }
    // "Baru kutemukan bulan ini": jendela = awal bulan setempat sampai hari ini, tidak tergantung rentang yang dipilih.
    val monthDays = remember { java.util.Calendar.getInstance().get(java.util.Calendar.DAY_OF_MONTH) }
    val discoveries =
        remember(log) {
            com.musicverse.shared.history.recentDiscoveries(log, monthDays, System.currentTimeMillis(), offsetMs = { t -> zone.getOffset(t).toLong() })
        }
    val monthLabel =
        remember {
            SimpleDateFormat("MMMM yyyy", Locale.ENGLISH).format(Date()).replaceFirstChar { it.uppercase() }
        }
    val sleepStats by androidx.compose.runtime.produceState<com.musicverse.shared.domain.player.sleep.SleepStats?>(null, log) {
        value = model.sleepStats(System.currentTimeMillis()) { t -> zone.getOffset(t).toLong() }
    }
    val longDay = remember { SimpleDateFormat("EEEE, d MMMM", Locale.ENGLISH).apply { timeZone = TimeZone.getTimeZone("UTC") } }
    val shortDay = remember { SimpleDateFormat("d MMM", Locale.ENGLISH).apply { timeZone = TimeZone.getTimeZone("UTC") } }
    val weekdayShort =
        listOf(
            R.string.recap_wd_short_0,
            R.string.recap_wd_short_1,
            R.string.recap_wd_short_2,
            R.string.recap_wd_short_3,
            R.string.recap_wd_short_4,
            R.string.recap_wd_short_5,
            R.string.recap_wd_short_6,
        ).map { stringResource(it) }
    val weekdayLong =
        listOf(
            R.string.recap_wd_long_0,
            R.string.recap_wd_long_1,
            R.string.recap_wd_long_2,
            R.string.recap_wd_long_3,
            R.string.recap_wd_long_4,
            R.string.recap_wd_long_5,
            R.string.recap_wd_long_6,
        ).map { stringResource(it) }
    val rangeLabel = stringResource(period.rangeRes())
    val pad = Modifier.padding(horizontal = gutter)

    Box(modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding =
                PaddingValues(
                    top = contentPadding.calculateTopPadding() + 8.dp,
                    bottom = contentPadding.calculateBottomPadding() + 72.dp,
                ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            stickyHeader(key = "back") {
                MvBackGlass(
                    label = stringResource(AppRoute.History.titleRes()),
                    onClick = actions.up,
                    modifier = Modifier.padding(horizontal = gutter).padding(top = 8.dp, bottom = 4.dp),
                )
            }
            section("header") { RecapHeader(rangeLabel, pad) }

            if (log.isEmpty()) {
                section("empty") {
                    MvEmptyState(
                        MvIcons.Music,
                        stringResource(R.string.recap_empty),
                        pad,
                        description = stringResource(R.string.recap_empty_hint),
                    )
                }
            } else {
                section("chips") { PeriodChips(period, gutter) { periodName = it.name } }
                if (stats.plays == 0) {
                    section("empty-period") {
                        MvEmptyState(
                            MvIcons.Music,
                            stringResource(R.string.recap_empty_period),
                            pad,
                            description = stringResource(R.string.recap_empty_period_hint),
                            compact = true,
                        )
                    }
                } else {
                    section("hero") { RecapHero(stats, rangeLabel, pad) }
                    section("persona") { PersonaCard(stats.persona, pad) }
                    section("tiles") {
                        StatTiles(
                            stats = stats,
                            busiestText = stats.busiestDay?.let { shortDay.format(Date(it.dayIndex * DAY_MS)) },
                            modifier = pad,
                        )
                    }
                    if (stats.topArtists.isNotEmpty()) section("artists") { ArtistsSection(stats, pad) }
                    section("tracks-head") { TracksHeader(stats, actions, pad) }
                    stats.topTracks.forEachIndexed { i, top ->
                        section("track-$i-${top.track.id.value}") { TopTrackRow(i, top.track, top.count, stats.topTracks.first().count, actions, pad) }
                    }
                    section("when") { WhenSection(stats, weekdayShort, weekdayLong, pad) }
                    section("heat") { HeatmapSection(stats, pad) }
                    sleepStats?.let { sleep -> section("sleep") { SleepTrackerCard(sleep, actions, pad) } }
                    if (discoveries.isNotEmpty()) {
                        section("discover") { NewDiscoveriesCard(discoveries, monthLabel, actions, pad) }
                    }
                    if (stats.replay != null || stats.discoveries.isNotEmpty()) {
                        section("highlights") {
                            HighlightsSection(stats, { d: Long -> longDay.format(Date(d * DAY_MS)) }, actions, pad)
                        }
                    }
                    section("footer") { FooterActions(stats, rangeLabel, actions, pad) }
                }
            }
        }
    }
}

private fun LazyListScope.section(
    key: String,
    content: @Composable () -> Unit,
) {
    item(key = key) { Box(mvItem()) { content() } }
}

private fun RecapPeriod.rangeRes(): Int =
    when (this) {
        RecapPeriod.Week -> R.string.recap_range_week
        RecapPeriod.Month -> R.string.recap_range_month
        RecapPeriod.Year -> R.string.recap_range_year
        RecapPeriod.All -> R.string.recap_range_all
    }

private fun RecapPeriod.chipRes(): Int =
    when (this) {
        RecapPeriod.Week -> R.string.recap_period_week
        RecapPeriod.Month -> R.string.recap_period_month
        RecapPeriod.Year -> R.string.recap_period_year
        RecapPeriod.All -> R.string.recap_period_all
    }

// ---------------------------------------------------------------------------------------------------------------
// Gerak kecil: angka naik dan batang tumbuh. Kurangi-gerakan (ms = 0) langsung ke nilai akhir.
// ---------------------------------------------------------------------------------------------------------------

@Composable
private fun rememberCountUp(target: Int): Int {
    val anim = remember { Animatable(0f) }
    val m = MvTheme.motion
    LaunchedEffect(target) { anim.animateTo(target.toFloat(), tween(m.ms(900), easing = m.hero)) }
    return anim.value.roundToInt()
}

@Composable
private fun rememberGrow(target: Float): Float {
    val anim = remember { Animatable(0f) }
    val m = MvTheme.motion
    LaunchedEffect(target) { anim.animateTo(target.coerceIn(0f, 1f), tween(m.ms(700), easing = m.standard)) }
    return anim.value
}

// ---------------------------------------------------------------------------------------------------------------
// Kepala dan pilihan rentang
// ---------------------------------------------------------------------------------------------------------------

@Composable
private fun RecapHeader(
    rangeLabel: String,
    modifier: Modifier,
) {
    val c = MvTheme.colors
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        BasicText(
            stringResource(R.string.recap_title),
            style = MvTheme.type.pageTitle.copy(color = c.ink),
            modifier = Modifier.semantics { heading() },
        )
        BasicText(
            stringResource(R.string.recap_sub) + " · " + rangeLabel.lowercase(),
            style = MvTheme.type.body.copy(color = c.inkMuted),
        )
    }
}

@Composable
private fun PeriodChips(
    selected: RecapPeriod,
    gutter: Dp,
    onSelect: (RecapPeriod) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = gutter),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        RecapPeriod.entries.forEach { p ->
            MvChip(stringResource(p.chipRes()), selected = p == selected, onClick = { onSelect(p) })
        }
    }
}

// ---------------------------------------------------------------------------------------------------------------
// Kartu utama
// ---------------------------------------------------------------------------------------------------------------

@Composable
private fun RecapHero(
    stats: RecapStats,
    rangeLabel: String,
    modifier: Modifier,
) {
    val c = MvTheme.colors
    val ink = c.onAccent
    val shape = MvTheme.shapes.card
    val brush = Brush.linearGradient(listOf(c.accent, lerp(c.accent, c.accentDeep, 0.5f)))
    val shown = rememberCountUp(stats.plays)

    val prev = stats.previousPlays
    val delta: String? =
        when {
            prev == null -> null
            prev == 0 && stats.plays > 0 -> stringResource(R.string.recap_delta_first)
            prev == 0 -> null
            else -> {
                val pct = ((stats.plays - prev) * 100f / prev).roundToInt()
                when {
                    pct > 0 -> stringResource(R.string.recap_delta_up, pct)
                    pct < 0 -> stringResource(R.string.recap_delta_down, -pct)
                    else -> stringResource(R.string.recap_delta_same)
                }
            }
        }

    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(brush, shape)
            .drawBehind {
                val r = size.minDimension
                val corner = Offset(size.width * 0.95f, size.height * 0.08f)
                drawCircle(ink.copy(alpha = 0.07f), radius = r * 0.9f, center = corner)
                drawCircle(ink.copy(alpha = 0.08f), radius = r * 0.55f, center = corner)
                drawCircle(ink.copy(alpha = 0.06f), radius = r * 0.3f, center = Offset(size.width * 0.04f, size.height))
            }.padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            BasicText(
                stringResource(R.string.recap_hero_label) + " · " + rangeLabel,
                style = MvTheme.type.bodyMedium.copy(color = ink.copy(alpha = 0.82f)),
            )
            BasicText(
                shown.toString(),
                style = MvTheme.type.pageTitle.copy(color = ink, fontSize = 64.sp, lineHeight = 68.sp),
                modifier = Modifier.semantics { contentDescription = stats.plays.toString() },
            )
        }
        if (delta != null) {
            BasicText(
                delta,
                style = MvTheme.type.caption.copy(color = ink),
                modifier =
                    Modifier
                        .clip(MvTheme.shapes.control)
                        .background(ink.copy(alpha = 0.16f))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(ink.copy(alpha = 0.2f)))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            HeroMini(durationText(stats.listeningMs), stringResource(R.string.recap_time_label), ink, Modifier.weight(1f))
            HeroMini(
                stringResource(R.string.recap_active_days, stats.activeDays, stats.spanDays),
                stringResource(R.string.recap_days_label),
                ink,
                Modifier.weight(1f),
            )
            HeroMini(
                stringResource(R.string.recap_streak_value, stats.currentStreak),
                stringResource(R.string.recap_streak_label),
                ink,
                Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun HeroMini(
    value: String,
    label: String,
    ink: Color,
    modifier: Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        BasicText(value, style = MvTheme.type.sectionTitle.copy(color = ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
        BasicText(label, style = MvTheme.type.caption.copy(color = ink.copy(alpha = 0.8f)), maxLines = 1)
    }
}

@Composable
private fun durationText(ms: Long): String {
    val totalMinutes = (ms / 60_000L).toInt()
    val h = totalMinutes / 60
    val m = totalMinutes % 60
    return if (h > 0) stringResource(R.string.recap_duration_hm, h, m) else stringResource(R.string.recap_duration_m, m)
}

// ---------------------------------------------------------------------------------------------------------------
// Tipe pendengar dan angka ringkas
// ---------------------------------------------------------------------------------------------------------------

@Composable
internal fun RecapCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(MvTheme.shapes.card)
            .mvSurface(MvSurfaceRole.Card, MvTheme.shapes.card)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

private fun RecapPersona.glyph(): String =
    when (this) {
        RecapPersona.Newcomer -> "🌱"
        RecapPersona.Loyalist -> "💛"
        RecapPersona.NightOwl -> "🌙"
        RecapPersona.EarlyBird -> "☀️"
        RecapPersona.Repeater -> "🔁"
        RecapPersona.Explorer -> "🧭"
        RecapPersona.Balanced -> "⚖️"
    }

private fun RecapPersona.titleRes(): Int =
    when (this) {
        RecapPersona.Newcomer -> R.string.recap_persona_newcomer
        RecapPersona.Loyalist -> R.string.recap_persona_loyalist
        RecapPersona.NightOwl -> R.string.recap_persona_nightowl
        RecapPersona.EarlyBird -> R.string.recap_persona_earlybird
        RecapPersona.Repeater -> R.string.recap_persona_repeater
        RecapPersona.Explorer -> R.string.recap_persona_explorer
        RecapPersona.Balanced -> R.string.recap_persona_balanced
    }

private fun RecapPersona.descRes(): Int =
    when (this) {
        RecapPersona.Newcomer -> R.string.recap_persona_newcomer_desc
        RecapPersona.Loyalist -> R.string.recap_persona_loyalist_desc
        RecapPersona.NightOwl -> R.string.recap_persona_nightowl_desc
        RecapPersona.EarlyBird -> R.string.recap_persona_earlybird_desc
        RecapPersona.Repeater -> R.string.recap_persona_repeater_desc
        RecapPersona.Explorer -> R.string.recap_persona_explorer_desc
        RecapPersona.Balanced -> R.string.recap_persona_balanced_desc
    }

@Composable
private fun PersonaCard(
    persona: RecapPersona,
    modifier: Modifier,
) {
    val c = MvTheme.colors
    RecapCard(modifier) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(56.dp).clip(MvTheme.shapes.control).background(c.accentSoft),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(persona.glyph(), style = TextStyle(fontSize = 28.sp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                BasicText(stringResource(R.string.recap_persona_label), style = MvTheme.type.caption.copy(color = c.inkMuted))
                BasicText(
                    stringResource(persona.titleRes()),
                    style = MvTheme.type.sectionTitle.copy(color = c.ink),
                    modifier = Modifier.semantics { heading() },
                )
                BasicText(stringResource(persona.descRes()), style = MvTheme.type.body.copy(color = c.inkMuted))
            }
        }
    }
}

@Composable
private fun StatTiles(
    stats: RecapStats,
    busiestText: String?,
    modifier: Modifier,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatTile(stats.uniqueTracks.toString(), stringResource(R.string.recap_stat_tracks), null, Modifier.weight(1f))
            StatTile(stats.uniqueArtists.toString(), stringResource(R.string.recap_stat_artists), null, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatTile(stats.newTracks.toString(), stringResource(R.string.recap_stat_new), null, Modifier.weight(1f))
            StatTile(
                busiestText ?: "–",
                stringResource(R.string.recap_stat_busiest),
                stats.busiestDay?.let { stringResource(R.string.recap_stat_plays_note, it.plays) },
                Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun StatTile(
    value: String,
    label: String,
    note: String?,
    modifier: Modifier,
) {
    val c = MvTheme.colors
    Column(
        modifier
            .clip(MvTheme.shapes.card)
            .mvSurface(MvSurfaceRole.Card, MvTheme.shapes.card)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        BasicText(value, style = MvTheme.type.homeSection.copy(color = c.ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
        BasicText(label, style = MvTheme.type.caption.copy(color = c.inkMuted))
        if (note != null) BasicText(note, style = MvTheme.type.caption.copy(color = c.accent))
    }
}

// ---------------------------------------------------------------------------------------------------------------
// Artis dan lagu teratas
// ---------------------------------------------------------------------------------------------------------------

@Composable
private fun BarTrack(
    fraction: Float,
    highlight: Boolean,
    modifier: Modifier = Modifier,
) {
    val c = MvTheme.colors
    val grow = rememberGrow(fraction)
    Box(modifier.fillMaxWidth().height(6.dp).clip(MvTheme.shapes.control).background(c.veil(0.08f))) {
        Box(
            Modifier
                .fillMaxWidth(grow.coerceIn(0f, 1f))
                .fillMaxHeight()
                .clip(MvTheme.shapes.control)
                .background(mvAnimatedColor(if (highlight) c.accent else c.accent.copy(alpha = 0.55f)).value),
        )
    }
}

@Composable
private fun ArtistsSection(
    stats: RecapStats,
    modifier: Modifier,
) {
    val c = MvTheme.colors
    val top = stats.topArtists
    val max = top.first().count.coerceAtLeast(1)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        MvSectionHeader(stringResource(R.string.recap_artists_title))
        RecapCard {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                BasicText(
                    top.first().name,
                    style = MvTheme.type.homeSection.copy(color = c.ink),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                BasicText(
                    stringResource(R.string.recap_artist_share, (stats.topArtistShare * 100f).roundToInt()),
                    style = MvTheme.type.body.copy(color = c.accent),
                )
            }
            top.forEachIndexed { i, artist ->
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        BasicText(
                            "${i + 1}",
                            style = MvTheme.type.caption.copy(color = c.inkFaint),
                            modifier = Modifier.defaultMinSize(minWidth = 16.dp),
                        )
                        BasicText(
                            artist.name,
                            style = MvTheme.type.body.copy(color = c.ink),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        BasicText(
                            stringResource(R.string.history_times, artist.count),
                            style = MvTheme.type.caption.copy(color = c.inkMuted),
                        )
                    }
                    BarTrack(artist.count.toFloat() / max, highlight = i == 0)
                }
            }
        }
    }
}

@Composable
private fun TracksHeader(
    stats: RecapStats,
    actions: RecapActions,
    modifier: Modifier,
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        MvSectionHeader(stringResource(R.string.recap_tracks_title), Modifier.weight(1f))
        MvButton(
            text = stringResource(R.string.recap_play_all),
            onClick = { actions.playTracks(stats.topTracks.map { it.track }, 0) },
            variant = MvButtonVariant.Secondary,
            leadingIcon = MvIcons.Play,
            minHeight = 36.dp,
            horizontalPadding = 16.dp,
        )
    }
}

@Composable
private fun TopTrackRow(
    index: Int,
    track: Track,
    count: Int,
    max: Int,
    actions: RecapActions,
    modifier: Modifier,
) {
    val c = MvTheme.colors
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        MvTrackRow(
            title = track.title,
            artist = track.artistText,
            rank = index + 1,
            onClick = { actions.playTracks(listOf(track), 0) },
            onLongClick = com.musicverse.app.ui.rememberTrackLongPress(track),
            savedIn = com.musicverse.app.ui.rememberTrackPlaylistLabel(track),
            cover = { MvCoverArt(size = MvTheme.dims.coverRow) { CoverImage(track.coverUrl, track.id.value, title = track.title, artist = track.artistText) } },
            trailing = {
                BasicText(stringResource(R.string.history_times, count), style = MvTheme.type.caption.copy(color = c.inkMuted))
            },
        )
        BarTrack(count.toFloat() / max.coerceAtLeast(1), highlight = index == 0, modifier = Modifier.padding(horizontal = 8.dp))
    }
}

// ---------------------------------------------------------------------------------------------------------------
// Kapan mendengar: jam, hari, dan peta panas
// ---------------------------------------------------------------------------------------------------------------

@Composable
private fun WhenSection(
    stats: RecapStats,
    weekdayShort: List<String>,
    weekdayLong: List<String>,
    modifier: Modifier,
) {
    val c = MvTheme.colors
    val peakHour = stats.peakHour
    val peakDay = stats.peakWeekday
    val maxHour = (stats.hourly.maxOrNull() ?: 0).coerceAtLeast(1)
    val maxDay = (stats.weekly.maxOrNull() ?: 0).coerceAtLeast(1)
    val hourGrow = rememberGrow(1f)
    val accent = c.accent
    val dim = c.veil(0.10f)
    val peakText = peakHour?.let { stringResource(R.string.recap_when_peak_hour, stringResource(R.string.recap_hour_label, it)) }.orEmpty()

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        MvSectionHeader(stringResource(R.string.recap_when_title))
        RecapCard {
            Canvas(
                Modifier
                    .fillMaxWidth()
                    .height(112.dp)
                    .semantics { contentDescription = peakText },
            ) {
                val n = stats.hourly.size
                val gap = 3.dp.toPx()
                val barW = (size.width - gap * (n - 1)) / n
                stats.hourly.forEachIndexed { i, v ->
                    val minH = if (v > 0) 4.dp.toPx() else 2.dp.toPx()
                    val h = maxOf(size.height * (v.toFloat() / maxHour) * hourGrow, minH)
                    drawRoundRect(
                        color = if (v == 0) dim else if (i == peakHour) accent else accent.copy(alpha = 0.4f),
                        topLeft = Offset(i * (barW + gap), size.height - h),
                        size = Size(barW, h),
                        cornerRadius = CornerRadius(barW / 2f),
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                listOf("00", "06", "12", "18", "23").forEach { label ->
                    BasicText(label, style = MvTheme.type.micro.copy(color = c.inkFaint))
                }
            }
            if (peakText.isNotEmpty()) BasicText(peakText, style = MvTheme.type.bodyMedium.copy(color = c.ink))

            Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))

            Row(Modifier.fillMaxWidth().height(96.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                stats.weekly.forEachIndexed { i, v ->
                    val grow = rememberGrow(v.toFloat() / maxDay)
                    Column(
                        Modifier.weight(1f).fillMaxHeight(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Bottom,
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth(0.6f)
                                .height((60.dp * grow).coerceAtLeast(if (v > 0) 4.dp else 2.dp))
                                .clip(RoundedCornerShape(6.dp))
                                .background(mvAnimatedColor(if (v == 0) dim else if (i == peakDay) accent else accent.copy(alpha = 0.4f)).value),
                        )
                        Spacer(Modifier.height(6.dp))
                        BasicText(
                            weekdayShort[i],
                            style = MvTheme.type.caption.copy(color = mvAnimatedColor(if (i == peakDay) c.ink else c.inkMuted).value),
                        )
                    }
                }
            }
            if (peakDay != null) {
                BasicText(
                    stringResource(R.string.recap_when_peak_day, weekdayLong[peakDay]),
                    style = MvTheme.type.bodyMedium.copy(color = c.ink),
                )
            }
        }
    }
}

@Composable
private fun HeatmapSection(
    stats: RecapStats,
    modifier: Modifier,
) {
    val c = MvTheme.colors
    val max = (stats.heatmap.maxOfOrNull { it.plays } ?: 0).coerceAtLeast(1)
    val levels = listOf(0.3f, 0.5f, 0.75f, 1f)

    fun cellColor(plays: Int): Color =
        when {
            plays < 0 -> Color.Transparent
            plays == 0 -> c.veil(0.06f)
            else -> c.accent.copy(alpha = levels[(ceil(plays.toFloat() / max * 4f).toInt() - 1).coerceIn(0, 3)])
        }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        MvSectionHeader(stringResource(R.string.recap_heat_title), subtitle = stringResource(R.string.recap_heat_sub))
        RecapCard {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(RECAP_HEATMAP_WEEKS) { w ->
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        repeat(7) { d ->
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(cellColor(stats.heatmap[w * 7 + d].plays)),
                            )
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                BasicText(stringResource(R.string.recap_heat_less), style = MvTheme.type.micro.copy(color = c.inkFaint))
                Spacer(Modifier.size(6.dp))
                listOf(0, 1, 2, 3, 4).forEach { level ->
                    Box(
                        Modifier
                            .padding(horizontal = 2.dp)
                            .size(12.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(if (level == 0) c.veil(0.06f) else c.accent.copy(alpha = levels[level - 1])),
                    )
                }
                Spacer(Modifier.size(6.dp))
                BasicText(stringResource(R.string.recap_heat_more), style = MvTheme.type.micro.copy(color = c.inkFaint))
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------------------------
// Sorotan dan bagikan
// ---------------------------------------------------------------------------------------------------------------

@Composable
private fun HighlightsSection(
    stats: RecapStats,
    formatDay: (Long) -> String,
    actions: RecapActions,
    modifier: Modifier,
) {
    val c = MvTheme.colors
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        MvSectionHeader(stringResource(R.string.recap_highlights_title))
        val replay = stats.replay
        if (replay != null) {
            val source = remember { MutableInteractionSource() }
            RecapCard(Modifier.mvClickable(source, onClick = { actions.playTracks(listOf(replay.track), 0) })) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    MvCoverArt(size = 56.dp) { CoverImage(replay.track.coverUrl, replay.track.id.value, title = replay.track.title, artist = replay.track.artistText) }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        BasicText(stringResource(R.string.recap_replay_title), style = MvTheme.type.caption.copy(color = c.accent))
                        BasicText(
                            replay.track.title,
                            style = MvTheme.type.bodyMedium.copy(color = c.ink),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        BasicText(
                            stringResource(R.string.recap_replay_body, replay.count, formatDay(replay.dayIndex)),
                            style = MvTheme.type.caption.copy(color = c.inkMuted),
                        )
                    }
                }
            }
        }
        if (stats.discoveries.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                BasicText(stringResource(R.string.recap_discoveries_title), style = MvTheme.type.bodyMedium.copy(color = c.ink))
                BasicText(stringResource(R.string.recap_discoveries_hint), style = MvTheme.type.caption.copy(color = c.inkMuted))
            }
            stats.discoveries.forEach { d ->
                MvTrackRow(
                    title = d.track.title,
                    artist = d.track.artistText,
                    onClick = { actions.playTracks(listOf(d.track), 0) },
                    onLongClick = com.musicverse.app.ui.rememberTrackLongPress(d.track),
                    savedIn = com.musicverse.app.ui.rememberTrackPlaylistLabel(d.track),
                    cover = { MvCoverArt(size = MvTheme.dims.coverRow) { CoverImage(d.track.coverUrl, d.track.id.value, title = d.track.title, artist = d.track.artistText) } },
                    trailing = {
                        BasicText(stringResource(R.string.history_times, d.count), style = MvTheme.type.caption.copy(color = c.inkMuted))
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FooterActions(
    stats: RecapStats,
    rangeLabel: String,
    actions: RecapActions,
    modifier: Modifier,
) {
    val context = LocalContext.current
    val persona = stringResource(stats.persona.titleRes())
    val duration = durationText(stats.listeningMs)
    val head = stringResource(R.string.recap_share_head, rangeLabel)
    val plays = stringResource(R.string.recap_share_plays, stats.plays, duration)
    val artist = stats.topArtists.firstOrNull()?.let { stringResource(R.string.recap_share_artist, it.name) }
    val track = stats.topTracks.firstOrNull()?.let { stringResource(R.string.recap_share_track, it.track.title) }
    val personaLine = if (stats.persona == RecapPersona.Newcomer) null else stringResource(R.string.recap_share_persona, persona)
    val message = listOfNotNull(head, plays, artist, track, personaLine).joinToString("\n")
    val chooserTitle = stringResource(R.string.recap_share_chooser)
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var busy by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }

    // Kartu gambar (9:16): semua teks diterjemahkan di sini, Canvas hanya menggambar.
    val prev = stats.previousPlays
    val deltaPct = if (prev != null && prev > 0) ((stats.plays - prev) * 100f / prev).roundToInt() else null
    val deltaText = deltaPct?.let { stringResource(R.string.recap_card_vs, kotlin.math.abs(it)) }
    val personaDesc = stringResource(stats.persona.descRes())
    val topArtist = stats.topArtists.firstOrNull()
    val cardInput =
        com.musicverse.app.ui.recap.RecapCardInput(
            persona = stats.persona,
            title = stringResource(R.string.recap_card_title),
            rangeLabel = rangeLabel,
            plays = stats.plays,
            playsLabel = stringResource(R.string.recap_card_plays),
            durationText = duration,
            deltaText = deltaText,
            deltaUp = (deltaPct ?: 0) >= 0,
            personaGlyph = stats.persona.glyph(),
            personaLabel = stringResource(R.string.recap_card_persona_label),
            personaTitle = persona,
            personaDesc = personaDesc,
            statsLine =
                listOfNotNull(
                    stringResource(R.string.recap_card_tracks_stat, stats.uniqueTracks),
                    stringResource(R.string.recap_card_artists_stat, stats.uniqueArtists),
                    if (stats.currentStreak >= 2) stringResource(R.string.recap_card_streak_stat, stats.currentStreak) else null,
                ),
            tracksLabel = stringResource(R.string.recap_card_tracks),
            tracks = stats.topTracks.take(3).map { com.musicverse.app.ui.recap.RecapCardTrack(it.track, stringResource(R.string.recap_card_track_sub, it.track.artistText, it.count)) },
            artistLabel = stringResource(R.string.recap_card_artist),
            artistName = topArtist?.name,
            artistShareText = topArtist?.let { stringResource(R.string.recap_card_artist_share, (stats.topArtistShare * 100f).roundToInt()) },
            weekly = stats.weekly,
            peakWeekday = stats.peakWeekday,
            weekdayLabels = stringResource(R.string.recap_card_weekdays).split(","),
            brand = stringResource(R.string.app_name),
        )

    // FlowRow (bukan Row): tombol tidak saling menjepit. Dulu label "Menyiapkan gambar rekap…" melebar dan menghabiskan
    // lebar baris, sehingga tombol "Lihat riwayat" tertekan ke lebar minimum dan hurufnya tersusun menurun satu-satu.
    // Bila tidak muat sebaris, tombol kedua turun ke baris baru dengan lebar utuh.
    FlowRow(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        MvButton(
            text = stringResource(if (busy) R.string.recap_share_busy else R.string.recap_share),
            onClick = {
                if (!busy) {
                    busy = true
                    scope.launch {
                        val ok = com.musicverse.app.ui.recap.shareRecapCard(context, cardInput, chooserTitle)
                        busy = false
                        if (!ok) {
                            // Gambar gagal dibuat: jatuh ke teks biasa supaya tombol tetap berguna.
                            val send =
                                Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, message)
                                }
                            runCatching { context.startActivity(Intent.createChooser(send, chooserTitle).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        }
                    }
                }
            },
            leadingIcon = PlayerIcons.Share,
            loading = busy,
        )
        MvButton(
            text = stringResource(R.string.recap_open_history),
            onClick = actions.up,
            variant = MvButtonVariant.Secondary,
        )
    }
}
